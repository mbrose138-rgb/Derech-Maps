package com.rosestudios.derech.data

import android.app.DownloadManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

/** One downloadable part of a region: map, search or routing. */
data class PackPart(val part: String, val file: String, val size: Long, val chunks: List<String> = emptyList())

data class PackRegion(val id: String, val name: String, val bbox: DoubleArray, val parts: List<PackPart>) {
    fun contains(g: Geo) = g.lon >= bbox[0] && g.lat >= bbox[1] && g.lon <= bbox[2] && g.lat <= bbox[3]
    val totalSize get() = parts.sumOf { it.size }
}

data class PackManifest(val updated: String, val styleFile: String, val styleSize: Long, val regions: List<PackRegion>)

/** Download state of one file. */
data class FileState(val installed: Boolean, val downloading: Boolean, val bytes: Long, val total: Long, val failed: Boolean, val needsJoin: Boolean = false)

/**
 * Offline packs built every week by the "Build offline packs" GitHub workflow and attached to the
 * repo's "packs" release: a map (PMTiles), a search index (SQLite) and routing data per region,
 * plus one style pack (map icons and fonts). Downloads use Android's DownloadManager, so they
 * keep going in the background and survive the app closing.
 */
class OfflinePacks(private val ctx: Context) {
    companion object {
        const val BASE = "https://github.com/mbrose138-rgb/Derech-Maps/releases/download/packs/"
    }

    private val sp = ctx.getSharedPreferences("derech-offline", Context.MODE_PRIVATE)
    private val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    val dir: File get() = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "packs").also { it.mkdirs() }
    private val styleDir: File get() = File(dir, "style")

    // ---------- manifest ----------

    suspend fun fetchManifest(): PackManifest {
        val text = Net.get(BASE + "manifest.json", timeoutMs = 20000)
        sp.edit().putString("manifest", text).apply()
        return parse(text)
    }

    fun cachedManifest(): PackManifest? = sp.getString("manifest", null)?.let { runCatching { parse(it) }.getOrNull() }

    private fun parse(text: String): PackManifest {
        val o = JSONObject(text)
        val regs = o.optJSONArray("regions") ?: JSONArray()
        val list = (0 until regs.length()).map { regs.getJSONObject(it) }.map { r ->
            val b = r.getJSONArray("bbox")
            val parts = r.getJSONObject("parts")
            PackRegion(
                id = r.getString("id"), name = r.optString("name", r.getString("id")),
                bbox = doubleArrayOf(b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3)),
                parts = parts.keys().asSequence().map { k -> parts.getJSONObject(k).let { po ->
                    val ch = po.optJSONArray("chunks")
                    PackPart(k, po.getString("file"), po.optLong("size"), if (ch == null) emptyList() else (0 until ch.length()).map { ch.getString(it) })
                } }
                    .sortedBy { listOf("map", "search", "routing", "transit").indexOf(it.part).let { i -> if (i < 0) 9 else i } }.toList(),
            )
        }
        val style = o.optJSONObject("style")
        return PackManifest(o.optString("updated"), style?.optString("file") ?: "style-pack.zip", style?.optLong("size") ?: 0, list)
    }

    // ---------- downloads ----------

    private fun pending(): MutableMap<String, Long> {
        val o = JSONObject(sp.getString("pending", "{}") ?: "{}")
        return o.keys().asSequence().associateWith { o.getLong(it) }.toMutableMap()
    }

    private fun savePending(m: Map<String, Long>) {
        val o = JSONObject(); m.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("pending", o.toString()).apply()
    }

    fun download(file: String, title: String, base: String = BASE) {
        val target = File(dir, file)
        if (target.exists()) target.delete()
        val req = DownloadManager.Request(Uri.parse(base + file))
            .setTitle(title).setDescription("Derech offline map")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(target))
            .setAllowedOverMetered(sp.getBoolean("mobileData", false))
            .addRequestHeader("User-Agent", "Derech (Android)")
        val id = dm.enqueue(req)
        savePending(pending().also { it[file] = id })
    }

    /** Download a part; big parts come as several pieces that are joined on the phone afterwards. */
    fun download(p: PackPart, title: String) {
        if (p.chunks.isEmpty()) { download(p.file, title); return }
        File(dir, p.file).delete()
        p.chunks.forEachIndexed { i, c -> if (!state(c).installed) download(c, "$title (${i + 1} of ${p.chunks.size})") }
    }

    fun cancel(p: PackPart) { cancel(p.file); p.chunks.forEach { cancel(it) }; File(dir, p.file + ".joining").delete() }

    fun delete(p: PackPart) { cancel(p); File(dir, p.file).delete() }

    /** State of a whole part, adding up its pieces when it was split. */
    fun partState(p: PackPart): FileState {
        if (p.chunks.isEmpty()) return state(p.file)
        val final = File(dir, p.file)
        val joining = File(dir, p.file + ".joining")
        if (final.exists() && !joining.exists()) return FileState(true, false, final.length(), final.length(), false)
        if (joining.exists()) return FileState(false, true, p.size, p.size, false, needsJoin = true)
        val sts = p.chunks.map { state(it) }
        if (sts.any { it.failed }) return FileState(false, false, 0, 0, true)
        val bytes = p.chunks.zip(sts).sumOf { (c, st) -> if (st.installed) File(dir, c).length() else st.bytes }
        if (sts.any { it.downloading }) return FileState(false, true, bytes, p.size, false)
        if (sts.all { it.installed }) return FileState(false, true, p.size, p.size, false, needsJoin = true)
        return FileState(false, false, 0, 0, false)
    }

    /** Join downloaded pieces into the final file (run off the main thread; takes a while for big files). */
    fun join(p: PackPart) {
        val final = File(dir, p.file)
        val marker = File(dir, p.file + ".joining")
        marker.writeText("1")
        java.io.FileOutputStream(final).channel.use { out ->
            for (c in p.chunks) {
                val f = File(dir, c)
                java.io.FileInputStream(f).channel.use { inp ->
                    var pos = 0L; val size = inp.size()
                    while (pos < size) pos += inp.transferTo(pos, size - pos, out)
                }
                f.delete()
            }
        }
        marker.delete()
    }

    /** Free space where packs are stored. */
    fun freeBytes(): Long = runCatching { android.os.StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)

    fun setAllowMobileData(v: Boolean) = sp.edit().putBoolean("mobileData", v).apply()
    fun allowMobileData() = sp.getBoolean("mobileData", false)

    fun cancel(file: String) {
        val p = pending()
        p.remove(file)?.let { runCatching { dm.remove(it) } }
        savePending(p)
        File(dir, file).delete()
    }

    fun delete(file: String) { cancel(file); File(dir, file).delete() }

    /** Check on downloads; finished ones are moved out of "pending" and the style pack is unpacked. */
    fun state(file: String): FileState {
        val p = pending()
        val id = p[file]
        if (id != null) {
            dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                if (c.moveToFirst()) {
                    val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val bytes = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            p.remove(file); savePending(p)
                            if (file.endsWith(".zip")) unpackStyle(File(dir, file))
                        }
                        DownloadManager.STATUS_FAILED -> { p.remove(file); savePending(p); return FileState(false, false, 0, 0, true) }
                        else -> return FileState(false, true, bytes, total, false)
                    }
                } else { p.remove(file); savePending(p) }
            }
        }
        val f = File(dir, file)
        if (file.endsWith(".zip")) return FileState(File(styleDir, "style.json").exists(), false, 0, 0, false)
        return FileState(f.exists() && f.length() > 0, false, f.length(), f.length(), false)
    }

    private fun unpackStyle(zip: File) {
        runCatching {
            ZipInputStream(zip.inputStream().buffered()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val out = File(dir, e.name)
                    // keep everything inside the packs folder
                    if (out.canonicalPath.startsWith(dir.canonicalPath)) {
                        if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
                    }
                    e = z.nextEntry
                }
            }
            zip.delete()
        }
    }

    fun styleInstalled() = File(styleDir, "style.json").exists()

    fun installed(region: PackRegion, part: String): Boolean = region.parts.firstOrNull { it.part == part }?.let { partState(it).installed } ?: false

    fun usedBytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // ---------- world base map ----------

    /** The whole world to zoom 6 (about 40 MB), built weekly on GitHub. */
    val worldFile = "world-base.pmtiles"
    private val WORLD_BASE = "https://github.com/mbrose138-rgb/Derech-Maps/releases/download/base/"

    fun worldState(): FileState = state(worldFile)
    fun worldInstalled(): Boolean = worldState().installed && styleInstalled()

    /** Download the world map (and the map style pack it needs). */
    fun downloadWorld(m: PackManifest?) {
        if (!worldState().installed && !worldState().downloading) download(worldFile, "Derech world map", WORLD_BASE)
        if (!styleInstalled() && m != null && !state(m.styleFile).downloading) download(m.styleFile, "Derech map style")
    }

    fun deleteWorld() { cancel(worldFile); File(dir, worldFile).delete() }

    /** Pretend region for the world map, so it uses the same offline style as the area packs. */
    val worldRegion: PackRegion get() = PackRegion("world", "World", doubleArrayOf(-180.0, -85.0, 180.0, 85.0), listOf(PackPart("map", worldFile, 0)))

    // ---------- areas chosen on the phone ("Download any area") ----------

    private val areasFile: File get() = File(dir, "areas.json")

    /** Areas the user boxed on the map: a map and a search index each (no routing). */
    fun customAreas(): List<PackRegion> = runCatching {
        val a = JSONArray(areasFile.readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val b = o.getJSONArray("bbox")
            val id = o.getString("id")
            PackRegion(id, o.getString("name"), doubleArrayOf(b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3)),
                // Directions: the shared routes file of the region the area belongs to (older areas: their own file)
                listOf("map" to "$id-map.pmtiles", "search" to "$id-search.db",
                    "routing" to (areaRoutes()[id]?.let { "routes-$it.tar" } ?: "$id-routing.tar"))
                    .filter { (k, f) -> k != "routing" || File(dir, f).exists() }
                    .map { (k, f) -> PackPart(k, f, File(dir, f).length()) })
        }
    }.getOrDefault(emptyList())

    fun addCustomArea(id: String, name: String, bbox: DoubleArray) {
        val list = customAreas().filter { it.id != id }
        val a = JSONArray()
        (list.map { Triple(it.id, it.name, it.bbox) } + Triple(id, name, bbox)).forEach { (i, n, b) ->
            a.put(JSONObject().put("id", i).put("name", n).put("bbox", JSONArray().put(b[0]).put(b[1]).put(b[2]).put(b[3])))
        }
        areasFile.writeText(a.toString())
    }

    private val routesMapFile: File get() = File(dir, "area-routes.json")

    /** Which region's shared routes file each custom area uses: area id -> region id. */
    fun areaRoutes(): Map<String, String> = runCatching {
        val o = JSONObject(routesMapFile.readText()); o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    fun setAreaRoutes(areaId: String, regionId: String) {
        val m = areaRoutes().toMutableMap(); m[areaId] = regionId
        routesMapFile.writeText(JSONObject(m as Map<*, *>).toString())
    }

    /** Shared routes file for a region (all custom areas in that region add their tiles to it). */
    fun sharedRoutesFile(regionId: String) = File(dir, "routes-$regionId.tar")

    fun removeCustomArea(id: String) {
        // The shared routes file goes only when no other area still uses it
        val routes = areaRoutes().toMutableMap()
        routes.remove(id)?.let { region -> if (region !in routes.values) sharedRoutesFile(region).delete() }
        routesMapFile.writeText(JSONObject(routes as Map<*, *>).toString())
        val keep = customAreas().filter { it.id != id }
        val a = JSONArray()
        keep.forEach { r -> a.put(JSONObject().put("id", r.id).put("name", r.name).put("bbox", JSONArray().put(r.bbox[0]).put(r.bbox[1]).put(r.bbox[2]).put(r.bbox[3]))) }
        areasFile.writeText(a.toString())
        File(dir, "$id-map.pmtiles").delete(); File(dir, "$id-search.db").delete(); File(dir, "$id-routing.tar").delete(); File(dir, "$id-search.db-journal").delete()
    }

    /** Packs from GitHub plus areas chosen on the phone. */
    fun allRegions(): List<PackRegion> = (cachedManifest()?.regions ?: emptyList()) + customAreas()

    // ---------- offline routes ----------

    /** Downloaded routing pack covering both ends of a trip (smallest area first). */
    fun routingTarFor(a: Geo, b: Geo): File? {
        allRegions().filter { it.contains(a) && it.contains(b) }
            .sortedBy { (it.bbox[2] - it.bbox[0]) * (it.bbox[3] - it.bbox[1]) }
            .firstNotNullOfOrNull { r ->
                r.parts.firstOrNull { it.part == "routing" }?.takeIf { partState(it).installed }?.let { File(dir, it.file) }
            }?.let { return it }
        // Start in one of your areas and end in another of the same region: they share one routes file
        val routes = areaRoutes()
        val areas = customAreas()
        val regionsA = areas.filter { it.contains(a) }.mapNotNull { routes[it.id] }.toSet()
        val regionsB = areas.filter { it.contains(b) }.mapNotNull { routes[it.id] }.toSet()
        return (regionsA intersect regionsB).map { sharedRoutesFile(it) }.firstOrNull { it.exists() }
    }

    // ---------- offline map ----------

    /** Downloaded region whose map covers this point (smallest first, so a city pack beats a country pack). */
    fun mapRegionAt(g: Geo): PackRegion? {
        if (!styleInstalled()) return null
        return allRegions().filter { it.contains(g) && installed(it, "map") }.minByOrNull { (it.bbox[2] - it.bbox[0]) * (it.bbox[3] - it.bbox[1]) }
    }

    /**
     * The Liberty style pointed at local files: the region's PMTiles map, and the sprites and fonts from
     * the style pack. Layers that need online-only sources are dropped.
     */
    fun offlineStyleJson(region: PackRegion): String? = runCatching {
        val mapFile = File(dir, region.parts.first { it.part == "map" }.file)
        val style = JSONObject(File(styleDir, "style.json").readText())
        val sources = style.getJSONObject("sources")
        val vectorName = sources.keys().asSequence().firstOrNull { sources.getJSONObject(it).optString("type") == "vector" } ?: "openmaptiles"
        val newSources = JSONObject().put(vectorName, JSONObject().put("type", "vector").put("url", "pmtiles://file://" + mapFile.absolutePath))
        style.put("sources", newSources)
        val layers = style.getJSONArray("layers")
        val kept = JSONArray()
        for (i in 0 until layers.length()) {
            val l = layers.getJSONObject(i)
            if (!l.has("source") || l.optString("source") == vectorName) kept.put(l)
        }
        style.put("layers", kept)
        style.put("sprite", "file://" + File(styleDir, "sprites/ofm").absolutePath)
        style.put("glyphs", "file://" + File(styleDir, "fonts").absolutePath + "/{fontstack}/{range}.pbf")
        style.toString()
    }.getOrNull()

    // ---------- offline search ----------

    private fun searchDbs(near: Geo?): List<File> {
        return allRegions().sortedBy { r -> if (near != null && r.contains(near)) 0 else 1 }
            .mapNotNull { r -> r.parts.firstOrNull { it.part == "search" } }
            .filter { partState(it).installed }.map { File(dir, it.file) }
    }

    fun hasSearch(): Boolean = searchDbs(null).isNotEmpty()

    /** Name / address search in the downloaded indexes, nearest and most important first. */
    fun search(query: String, near: Geo?, limit: Int = 20): List<Place> {
        val tokens = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()
        val match = tokens.joinToString(" ") { "$it*" }
        val out = ArrayList<Pair<Place, Double>>()
        for (f in searchDbs(near)) runCatching {
            SQLiteDatabase.openDatabase(f.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT name, osm_key, osm_value, address, hours, phone, website, lat, lon, rank FROM places WHERE name MATCH ? LIMIT 300", arrayOf(match)).use { c ->
                    while (c.moveToNext()) {
                        val p = Place(
                            name = c.getString(0), geo = Geo(c.getDouble(7), c.getDouble(8)),
                            category = if (c.getString(1) == "address") "Address" else Format.tagLabel(c.getString(2) ?: ""),
                            address = c.getString(3) ?: "", openingHours = c.getString(4) ?: "", phone = c.getString(5) ?: "",
                            website = c.getString(6) ?: "", osmKey = c.getString(1) ?: "", osmValue = c.getString(2) ?: "",
                        )
                        val rank = c.getDouble(9)
                        val exact = if (p.name.equals(query.trim(), ignoreCase = true)) 40.0 else 0.0
                        val dist = near?.let { p.geo.distanceTo(it) / 1000.0 } ?: 0.0
                        out += p to (rank + exact - dist.coerceAtMost(200.0) * 0.6)
                    }
                }
            }
        }
        return out.sortedByDescending { it.second }.map { it.first }.distinctBy { "${it.name}${"%.3f".format(it.geo.lat)}" }.take(limit)
    }

    /** Places of a category near a point, from the downloaded index. */
    fun nearby(cat: Category, around: Geo, radiusM: Int): List<Place> {
        val values = cat.tags.map { it.second }
        val dLat = radiusM / 111000.0; val dLon = dLat / kotlin.math.cos(Math.toRadians(around.lat)).coerceAtLeast(0.1)
        val out = ArrayList<Place>()
        for (f in searchDbs(around)) runCatching {
            SQLiteDatabase.openDatabase(f.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val q = "SELECT name, osm_key, osm_value, address, hours, phone, website, lat, lon FROM places WHERE osm_value IN (${values.joinToString(",") { "?" }}) " +
                    "AND lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? LIMIT 200"
                val args = values + listOf(around.lat - dLat, around.lat + dLat, around.lon - dLon, around.lon + dLon).map { it.toString() }
                db.rawQuery(q, args.toTypedArray()).use { c ->
                    while (c.moveToNext()) out += Place(
                        name = c.getString(0), geo = Geo(c.getDouble(7), c.getDouble(8)), category = Format.tagLabel(c.getString(2) ?: ""),
                        address = c.getString(3) ?: "", openingHours = c.getString(4) ?: "", phone = c.getString(5) ?: "",
                        website = c.getString(6) ?: "", osmKey = c.getString(1) ?: "", osmValue = c.getString(2) ?: "",
                    )
                }
            }
        }
        return out.filter { it.geo.distanceTo(around) <= radiusM }.sortedBy { it.geo.distanceTo(around) }.take(40)
    }

    // ---------- connection ----------

    fun online(): Boolean = runCatching {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
}
