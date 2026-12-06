package com.rosestudios.derech.data

import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/**
 * "Download any area": fetches the map tiles for a box straight from OpenFreeMap (the same tiles the
 * online map shows), writes them into a PMTiles file the offline map can read, and builds a small
 * search index from the place names inside those tiles. Routes still come from the area packs.
 */
object AreaDownloader {
    const val MAX_ZOOM = 14
    /** Keeps a download polite to the free tile server and small on the phone (about a 90 km square). */
    const val MAX_TILES = 9000
    private const val TILEJSON = "https://tiles.openfreemap.org/planet"

    data class Progress(val done: Int, val total: Int, val bytes: Long)

    // ---------- tile maths ----------

    fun lonToX(lon: Double, z: Int) = floor((lon + 180.0) / 360.0 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    fun latToY(lat: Double, z: Int): Int {
        val r = Math.toRadians(lat.coerceIn(-85.05, 85.05))
        return floor((1.0 - ln(tan(r) + 1.0 / kotlin.math.cos(r)) / PI) / 2.0 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    }

    /** bbox = [west, south, east, north] */
    fun tilesFor(bbox: DoubleArray): List<Triple<Int, Int, Int>> {
        val out = ArrayList<Triple<Int, Int, Int>>()
        for (z in 0..MAX_ZOOM) {
            val x0 = lonToX(bbox[0], z); val x1 = lonToX(bbox[2], z)
            val y0 = latToY(bbox[3], z); val y1 = latToY(bbox[1], z)
            for (x in x0..x1) for (y in y0..y1) out += Triple(z, x, y)
        }
        return out
    }

    fun tileCount(bbox: DoubleArray): Int {
        var n = 0
        for (z in 0..MAX_ZOOM) n += (lonToX(bbox[2], z) - lonToX(bbox[0], z) + 1) * (latToY(bbox[1], z) - latToY(bbox[3], z) + 1)
        return n
    }

    /** Rough size on the phone (map + search), for the confirm sheet. */
    fun estimateBytes(bbox: DoubleArray): Long = tileCount(bbox) * 28_000L

    // ---------- download ----------

    /**
     * Downloads the box into [mapFile] and [searchFile]. Calls [onProgress] as tiles arrive.
     * Cancel the coroutine to stop; partial files are removed.
     */
    suspend fun download(bbox: DoubleArray, name: String, mapFile: File, searchFile: File, onProgress: (Progress) -> Unit) = withContext(Dispatchers.IO) {
        val tmp = File(mapFile.path + ".tiles")
        try {
            val tj = JSONObject(Net.get(TILEJSON))
            val template = tj.getJSONArray("tiles").getString(0)
            val tiles = tilesFor(bbox)
            require(tiles.size <= MAX_TILES) { "Area too big" }
            // Tile data goes to a temp file as it arrives; identical tiles (sea, empty land) are stored once
            val entries = java.util.concurrent.ConcurrentHashMap<Long, LongArray>() // tileId -> [offset, length]
            val seen = HashMap<String, LongArray>()
            val search = SearchBuilder()
            var done = 0; var bytes = 0L
            val gate = Semaphore(6)
            RandomAccessFile(tmp, "rw").use { raf ->
                raf.setLength(0)
                coroutineScope {
                    tiles.map { (z, x, y) ->
                        async {
                            gate.withPermit {
                                ensureActive()
                                val data = fetchTile(template, z, x, y)
                                synchronized(raf) {
                                    if (data != null && data.isNotEmpty()) {
                                        val key = java.security.MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }
                                        val at = seen.getOrPut(key) {
                                            val off = raf.length(); raf.seek(off); raf.write(data); bytes += data.size
                                            longArrayOf(off, data.size.toLong())
                                        }
                                        entries[Pmtiles.tileId(z, x, y)] = at
                                        if (z == MAX_ZOOM) runCatching { search.addTile(gunzip(data), z, x, y) }
                                    }
                                    done++
                                    onProgress(Progress(done, tiles.size, bytes))
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
            val mapNew = File(mapFile.path + ".new"); val searchNew = File(searchFile.path + ".new")
            Pmtiles.write(mapNew, tmp, entries, seen.size, bbox, MAX_ZOOM,
                JSONObject().put("name", name).put("attribution", "© OpenMapTiles © OpenStreetMap contributors")
                    .put("vector_layers", tj.optJSONArray("vector_layers")).toString())
            search.write(searchNew, bbox)
            // Only appear as installed once both files are complete
            searchFile.delete(); searchNew.renameTo(searchFile)
            mapFile.delete(); mapNew.renameTo(mapFile)
        } catch (e: Throwable) {
            mapFile.delete(); searchFile.delete(); File(mapFile.path + ".new").delete(); File(searchFile.path + ".new").delete()
            throw e
        } finally {
            tmp.delete()
        }
    }

    /** Returns gzip-compressed tile bytes, or null for an empty tile. */
    private fun fetchTile(template: String, z: Int, x: Int, y: Int): ByteArray? {
        Net.check()
        val url = template.replace("{z}", "$z").replace("{x}", "$x").replace("{y}", "$y")
        var last: Exception? = null
        repeat(3) { attempt ->
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 15000; c.readTimeout = 20000
                    c.setRequestProperty("User-Agent", Net.UA)
                    // Asking for gzip ourselves keeps the bytes compressed, which is how they're stored
                    c.setRequestProperty("Accept-Encoding", "gzip")
                    val code = c.responseCode
                    if (code == 204 || code == 404) return null
                    if (code !in 200..299) throw java.io.IOException("HTTP $code")
                    val raw = c.inputStream.use { it.readBytes() }
                    if (raw.isEmpty()) return null
                    return if (raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) raw else gzip(raw)
                } finally { c.disconnect() }
            } catch (e: Exception) { last = e; Thread.sleep(500L * (attempt + 1)) }
        }
        throw last ?: java.io.IOException("tile $z/$x/$y")
    }

    fun gzip(b: ByteArray): ByteArray = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
    fun gunzip(b: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }

    // ---------- search index from the tiles ----------

    /** Builds the same `places` table as the pack search index, from the named features in z14 tiles. */
    private class SearchBuilder {
        data class Row(val name: String, val key: String, val value: String, val lat: Double, val lon: Double, val rank: Double)
        val rows = HashMap<String, Row>()

        fun addTile(mvt: ByteArray, z: Int, x: Int, y: Int) {
            for (layer in Mvt.decode(mvt)) {
                val kind = layer.name
                if (kind !in setOf("poi", "place", "transportation_name", "aerodrome_label", "mountain_peak", "water_name", "park")) continue
                for (f in layer.features) {
                    val name = (f.tags["name:latin"] ?: f.tags["name"] ?: f.tags["name_en"])?.toString()?.trim().orEmpty()
                    if (name.isBlank()) continue
                    val px = f.firstPoint ?: continue
                    val n = (1 shl z).toDouble()
                    val wx = (x + px.first / layer.extent) / n
                    val wy = (y + px.second / layer.extent) / n
                    val lon = wx * 360.0 - 180.0
                    val lat = Math.toDegrees(atan(sinh(PI * (1 - 2 * wy))))
                    val cls = f.tags["class"]?.toString().orEmpty()
                    val sub = f.tags["subclass"]?.toString().orEmpty()
                    val (key, value, rank) = when (kind) {
                        "place" -> Triple("place", cls, when (cls) { "city" -> 30.0; "town" -> 22.0; "village" -> 15.0; "suburb", "quarter" -> 12.0; else -> 9.0 })
                        "transportation_name" -> Triple("highway", cls.ifBlank { "street" }, 5.0)
                        "aerodrome_label" -> Triple("aeroway", "aerodrome", 14.0)
                        "mountain_peak" -> Triple("natural", "peak", 8.0)
                        "water_name" -> Triple("natural", "water", 7.0)
                        "park" -> Triple("leisure", "park", 7.0)
                        else -> Triple(cls, sub.ifBlank { cls }, 10.0 - ((f.tags["rank"] as? Number)?.toDouble() ?: 5.0).coerceAtMost(9.0) * 0.3)
                    }
                    // The same street or place shows up in several tiles: keep one per ~300 m
                    val id = "$name|$value|${"%.3f".format(lat)}|${"%.3f".format(lon)}".let { if (kind == "transportation_name") "$name|${(lat * 300).toInt()}|${(lon * 200).toInt()}" else it }
                    if (id !in rows) rows[id] = Row(name, key, value, lat, lon, rank)
                }
            }
        }

        fun write(file: File, bbox: DoubleArray) {
            file.delete()
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                db.execSQL("CREATE VIRTUAL TABLE places USING fts4(name, osm_key, osm_value, address, hours, phone, website, lat, lon, rank, " +
                    "notindexed=osm_key, notindexed=osm_value, notindexed=hours, notindexed=phone, notindexed=website, notindexed=lat, notindexed=lon, notindexed=rank)")
                db.beginTransaction()
                try {
                    val st = db.compileStatement("INSERT INTO places VALUES (?,?,?,?,?,?,?,?,?,?)")
                    for (r in rows.values) {
                        if (r.lon < bbox[0] - 0.02 || r.lon > bbox[2] + 0.02 || r.lat < bbox[1] - 0.02 || r.lat > bbox[3] + 0.02) continue
                        st.clearBindings()
                        st.bindString(1, r.name); st.bindString(2, r.key); st.bindString(3, r.value); st.bindString(4, "")
                        st.bindString(5, ""); st.bindString(6, ""); st.bindString(7, "")
                        st.bindDouble(8, r.lat); st.bindDouble(9, r.lon); st.bindDouble(10, r.rank)
                        st.executeInsert()
                    }
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            }
        }
    }
}

/** Minimal Mapbox Vector Tile reader: layer names, tags and each feature's first point. */
object Mvt {
    class Feature(val tags: Map<String, Any>, val firstPoint: Pair<Double, Double>?)
    class Layer(val name: String, val extent: Double, val features: List<Feature>)

    private class Reader(val b: ByteArray, var pos: Int = 0, val end: Int = b.size) {
        fun more() = pos < end
        fun varint(): Long { var r = 0L; var s = 0; while (true) { val x = b[pos++].toInt() and 0xff; r = r or ((x and 0x7f).toLong() shl s); if (x < 0x80) return r; s += 7 } }
        fun bytes(): Reader { val len = varint().toInt(); val r = Reader(b, pos, pos + len); pos += len; return r }
        fun string(): String { val len = varint().toInt(); val s = String(b, pos, len, Charsets.UTF_8); pos += len; return s }
        fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> pos += 8; 2 -> pos += varint().toInt(); 5 -> pos += 4; else -> throw IllegalStateException("wire $wire") } }
        fun fixed64(): Long { val v = ByteBuffer.wrap(b, pos, 8).order(ByteOrder.LITTLE_ENDIAN).long; pos += 8; return v }
        fun fixed32(): Int { val v = ByteBuffer.wrap(b, pos, 4).order(ByteOrder.LITTLE_ENDIAN).int; pos += 4; return v }
        fun packed(): List<Long> { val r = bytes(); val out = ArrayList<Long>(); while (r.more()) out += r.varint(); return out }
    }

    fun decode(tile: ByteArray): List<Layer> {
        val out = ArrayList<Layer>()
        val r = Reader(tile)
        while (r.more()) {
            val key = r.varint(); val field = (key shr 3).toInt(); val wire = (key and 7).toInt()
            if (field == 3 && wire == 2) out += layer(r.bytes()) else r.skip(wire)
        }
        return out
    }

    private fun layer(r: Reader): Layer {
        var name = ""; var extent = 4096.0
        val keys = ArrayList<String>(); val values = ArrayList<Any>()
        val raw = ArrayList<Reader>()
        while (r.more()) {
            val key = r.varint(); val field = (key shr 3).toInt(); val wire = (key and 7).toInt()
            when {
                field == 1 && wire == 2 -> name = r.string()
                field == 2 && wire == 2 -> raw += r.bytes()
                field == 3 && wire == 2 -> keys += r.string()
                field == 4 && wire == 2 -> values += value(r.bytes())
                field == 5 && wire == 0 -> extent = r.varint().toDouble()
                else -> r.skip(wire)
            }
        }
        return Layer(name, extent, raw.map { feature(it, keys, values) })
    }

    private fun value(r: Reader): Any {
        var v: Any = ""
        while (r.more()) {
            val key = r.varint(); val field = (key shr 3).toInt(); val wire = (key and 7).toInt()
            v = when (field) {
                1 -> r.string()
                2 -> java.lang.Float.intBitsToFloat(r.fixed32()).toDouble()
                3 -> java.lang.Double.longBitsToDouble(r.fixed64())
                4, 5 -> r.varint()
                6 -> r.varint().let { (it ushr 1) xor -(it and 1) }
                7 -> r.varint() != 0L
                else -> { r.skip(wire); v }
            }
        }
        return v
    }

    private fun feature(r: Reader, keys: List<String>, values: List<Any>): Feature {
        val tags = HashMap<String, Any>()
        var point: Pair<Double, Double>? = null
        while (r.more()) {
            val key = r.varint(); val field = (key shr 3).toInt(); val wire = (key and 7).toInt()
            when {
                field == 2 && wire == 2 -> r.packed().chunked(2).forEach { kv ->
                    if (kv.size == 2) keys.getOrNull(kv[0].toInt())?.let { k -> values.getOrNull(kv[1].toInt())?.let { tags[k] = it } }
                }
                field == 4 && wire == 2 -> {
                    val g = r.packed()
                    // First command is a MoveTo; its first pair is the feature's first point
                    if (g.size >= 3 && (g[0] and 7L) == 1L) {
                        fun zz(v: Long) = ((v ushr 1) xor -(v and 1)).toDouble()
                        point = zz(g[1]) to zz(g[2])
                    }
                }
                else -> r.skip(wire)
            }
        }
        return Feature(tags, point)
    }
}

/** Writes PMTiles v3 files (the format the offline map reads). */
object Pmtiles {
    fun tileId(z: Int, x: Int, y: Int): Long {
        var acc = 0L
        for (t in 0 until z) acc += (1L shl t) * (1L shl t)
        val n = 1L shl z
        var tx = x.toLong(); var ty = y.toLong()
        var d = 0L
        var s = n / 2
        while (s > 0) {
            val rx = if ((tx and s) > 0) 1L else 0L
            val ry = if ((ty and s) > 0) 1L else 0L
            d += s * s * ((3 * rx) xor ry)
            if (ry == 0L) {
                if (rx == 1L) { tx = s - 1 - tx; ty = s - 1 - ty }
                val t = tx; tx = ty; ty = t
            }
            s /= 2
        }
        return acc + d
    }

    private class Entry(val tileId: Long, val offset: Long, val length: Long, val runLength: Long)

    private fun ByteArrayOutputStream.varint(v0: Long) { var v = v0; while (v >= 0x80) { write(((v and 0x7f) or 0x80).toInt()); v = v ushr 7 }; write(v.toInt()) }

    private fun serialize(entries: List<Entry>): ByteArray {
        val o = ByteArrayOutputStream()
        o.varint(entries.size.toLong())
        var last = 0L
        for (e in entries) { o.varint(e.tileId - last); last = e.tileId }
        for (e in entries) o.varint(e.runLength)
        for (e in entries) o.varint(e.length)
        for (e in entries) o.varint(e.offset + 1)
        return AreaDownloader.gzip(o.toByteArray())
    }

    fun write(out: File, tileData: File, tiles: Map<Long, LongArray>, contents: Int, bbox: DoubleArray, maxZoom: Int, metadata: String) {
        val all = tiles.entries.sortedBy { it.key }.map { Entry(it.key, it.value[0], it.value[1], 1) }
        var root = serialize(all)
        var leaves = ByteArray(0)
        if (127 + root.size > 16384) {
            // Too many tiles for the first 16 KB: point the root at leaf directories
            val leafOut = ByteArrayOutputStream()
            val rootEntries = ArrayList<Entry>()
            var size = 4096
            while (true) {
                leafOut.reset(); rootEntries.clear()
                for (chunk in all.chunked(size)) {
                    val bytes = serialize(chunk)
                    rootEntries += Entry(chunk.first().tileId, leafOut.size().toLong(), bytes.size.toLong(), 0)
                    leafOut.write(bytes)
                }
                root = serialize(rootEntries)
                if (127 + root.size <= 16384) break
                size *= 2
            }
            leaves = leafOut.toByteArray()
        }
        val meta = AreaDownloader.gzip(metadata.toByteArray())
        val rootOff = 127L; val metaOff = rootOff + root.size; val leafOff = metaOff + meta.size; val dataOff = leafOff + leaves.size
        val h = ByteBuffer.allocate(127).order(ByteOrder.LITTLE_ENDIAN)
        h.put("PMTiles".toByteArray()); h.put(3)
        h.putLong(rootOff); h.putLong(root.size.toLong())
        h.putLong(metaOff); h.putLong(meta.size.toLong())
        h.putLong(leafOff); h.putLong(leaves.size.toLong())
        h.putLong(dataOff); h.putLong(tileData.length())
        h.putLong(all.size.toLong()); h.putLong(all.size.toLong()); h.putLong(contents.toLong())
        h.put(0) // not clustered
        h.put(2) // directories: gzip
        h.put(2) // tiles: gzip
        h.put(1) // vector tiles
        h.put(0); h.put(maxZoom.toByte())
        h.putInt((bbox[0] * 1e7).toInt()); h.putInt((bbox[1] * 1e7).toInt()); h.putInt((bbox[2] * 1e7).toInt()); h.putInt((bbox[3] * 1e7).toInt())
        h.put(12); h.putInt(((bbox[0] + bbox[2]) / 2 * 1e7).toInt()); h.putInt(((bbox[1] + bbox[3]) / 2 * 1e7).toInt())
        java.io.FileOutputStream(out).use { o ->
            o.write(h.array()); o.write(root); o.write(meta); o.write(leaves)
            java.io.FileInputStream(tileData).use { it.copyTo(o, 1 shl 16) }
        }
    }
}
