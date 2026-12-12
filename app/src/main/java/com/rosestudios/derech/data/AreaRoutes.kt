package com.rosestudios.derech.data

import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Offline directions for an area you pick yourself. A region's routing pack is a tar of Valhalla
 * tiles on a fixed grid (level 0: 4°, level 1: 1°, level 2: ¼° squares). The weekly build lists
 * where each tile sits in the pack (<id>-routing-index.json), so the phone downloads only the
 * tiles that touch your area, with HTTP range requests, and writes them into its own small tar.
 */
object AreaRoutes {
    private val SIZES = doubleArrayOf(4.0, 1.0, 0.25)

    data class Tile(val name: String, val offset: Long, val size: Long)
    data class Plan(val region: PackRegion, val tiles: List<Tile>, val chunks: List<String>, val chunkSize: Long) {
        val bytes: Long get() = tiles.sumOf { it.size }
    }

    /** The square a tile covers: [west, south, east, north]. Names look like "2/000/768/224.gph". */
    fun tileBox(name: String): DoubleArray? {
        val parts = name.removeSuffix(".gph").split('/')
        val level = parts.firstOrNull()?.toIntOrNull() ?: return null
        if (level !in 0..2) return null
        val id = parts.drop(1).joinToString("").toLongOrNull() ?: return null
        val s = SIZES[level]
        val cols = (360.0 / s).toLong()
        val row = id / cols; val col = id % cols
        val w = -180.0 + col * s; val so = -90.0 + row * s
        return doubleArrayOf(w, so, w + s, so + s)
    }

    private fun overlaps(a: DoubleArray, b: DoubleArray) = a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]

    /** Which tiles of [region]'s pack an area needs. Throws if the pack has no index yet. */
    suspend fun plan(region: PackRegion, box: DoubleArray): Plan {
        val o = JSONObject(Net.get(OfflinePacks.BASE + "${region.id}-routing-index.json", timeoutMs = 30000))
        val arr = o.getJSONArray("tiles")
        val tiles = ArrayList<Tile>()
        for (i in 0 until arr.length()) {
            val t = arr.getJSONArray(i)
            val name = t.getString(0)
            val tb = tileBox(name) ?: continue
            if (overlaps(tb, box)) tiles += Tile(name, t.getLong(1), t.getLong(2))
        }
        val ch = o.optJSONArray("chunks")
        val chunks = (0 until (ch?.length() ?: 0)).map { ch!!.getString(it) }
        return Plan(region, tiles, chunks, o.optLong("chunkSize", 1900L * 1024 * 1024))
    }

    /** Download the planned tiles into [out] (a tar Valhalla can read). Runs on the calling thread. */
    fun download(p: Plan, out: File, onProgress: (Long, Long) -> Unit) {
        val part = File(out.path + ".part")
        val total = p.bytes
        var done = 0L
        val urls = HashMap<String, String>()
        part.outputStream().buffered(1 shl 16).use { os ->
            for (t in p.tiles) {
                val data = fetch(p, t, urls)
                writeEntry(os, t.name, data)
                done += t.size
                onProgress(done, total)
            }
            os.write(ByteArray(1024)) // end of tar: two empty blocks
        }
        if (!part.renameTo(out)) throw java.io.IOException("Couldn't save the routes")
    }

    /** One tile's bytes, which may run across two pieces of a split pack. */
    private fun fetch(p: Plan, t: Tile, urls: HashMap<String, String>): ByteArray {
        if (p.chunks.isEmpty()) return range(p.region.parts.first { it.part == "routing" }.file, t.offset, t.size, urls)
        val buf = java.io.ByteArrayOutputStream(t.size.toInt())
        var off = t.offset; var left = t.size
        while (left > 0) {
            val idx = (off / p.chunkSize).toInt()
            val inChunk = off % p.chunkSize
            val n = minOf(left, p.chunkSize - inChunk)
            buf.write(range(p.chunks[idx], inChunk, n, urls))
            off += n; left -= n
        }
        return buf.toByteArray()
    }

    private fun range(file: String, offset: Long, size: Long, urls: HashMap<String, String>): ByteArray {
        if (Net.offline) throw java.io.IOException("Fully offline is on")
        var attempt = 0
        while (true) {
            // GitHub sends release files from a storage server through a short-lived link: find it once per file
            val url = urls[file] ?: resolve(OfflinePacks.BASE + file).also { urls[file] = it }
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 20000; c.readTimeout = 60000
                c.setRequestProperty("User-Agent", Net.UA)
                c.setRequestProperty("Range", "bytes=$offset-${offset + size - 1}")
                val code = c.responseCode
                if (code == 206) {
                    val b = c.inputStream.use { it.readBytes() }
                    if (b.size.toLong() == size) return b
                }
                if (++attempt >= 3) throw java.io.IOException("Routes server answered $code")
                urls.remove(file) // the link may have expired
            } finally { c.disconnect() }
        }
    }

    private fun resolve(url: String): String {
        var u = url
        repeat(5) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", Net.UA)
            c.setRequestProperty("Range", "bytes=0-0")
            c.connectTimeout = 20000; c.readTimeout = 20000
            val code = c.responseCode
            val loc = c.getHeaderField("Location")
            c.disconnect()
            if (code in 300..399 && loc != null) u = URL(URL(u), loc).toString() else return u
        }
        return u
    }

    /** A plain tar entry: 512-byte header, the data, padding to a 512-byte boundary. */
    private fun writeEntry(os: OutputStream, name: String, data: ByteArray) {
        val h = ByteArray(512)
        fun put(s: String, at: Int) { val b = s.toByteArray(Charsets.US_ASCII); System.arraycopy(b, 0, h, at, b.size) }
        put(name, 0)
        put("0000644\u0000", 100); put("0000000\u0000", 108); put("0000000\u0000", 116)
        put(String.format("%011o", data.size.toLong()) + "\u0000", 124)
        put(String.format("%011o", System.currentTimeMillis() / 1000) + "\u0000", 136)
        put("        ", 148)          // checksum field counts as spaces while summing
        h[156] = '0'.code.toByte()   // regular file
        put("ustar\u0000", 257); put("00", 263)
        val sum = h.sumOf { it.toInt() and 0xff }
        put(String.format("%06o", sum) + "\u0000 ", 148)
        os.write(h); os.write(data)
        val pad = (512 - data.size % 512) % 512
        if (pad > 0) os.write(ByteArray(pad))
    }
}
