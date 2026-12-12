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

    /** Tile names already in a routes file, and where its end marker starts. */
    fun existing(tar: File): Pair<Set<String>, Long> {
        if (!tar.exists()) return emptySet<String>() to 0L
        val names = HashSet<String>()
        java.io.RandomAccessFile(tar, "r").use { f ->
            val h = ByteArray(512)
            var pos = 0L
            while (pos + 512 <= f.length()) {
                f.seek(pos); f.readFully(h)
                if (h.all { it.toInt() == 0 }) break
                val name = String(h, 0, 100, Charsets.US_ASCII).substringBefore('\u0000')
                val size = String(h, 124, 12, Charsets.US_ASCII).trim('\u0000', ' ').toLongOrNull(8) ?: break
                names += name
                pos += 512 + (size + 511) / 512 * 512
            }
            return names to pos
        }
    }

    /** The tiles of a plan that aren't in [tar] yet (areas in the same region share tiles). */
    fun missing(p: Plan, tar: File): Plan { val have = existing(tar).first; return p.copy(tiles = p.tiles.filter { it.name !in have }) }

    /**
     * Add the planned tiles to [out] (a tar Valhalla can read), skipping tiles it already has, so
     * areas in the same region share one routes file. Each tile is streamed straight into the file,
     * never held in memory (city tiles can be over 100 MB). If it fails, the file is put back as it was.
     */
    fun download(p: Plan, out: File, onProgress: (Long, Long) -> Unit) {
        val (have, end) = existing(out)
        val todo = p.tiles.filter { it.name !in have }
        if (todo.isEmpty()) return
        val total = todo.sumOf { it.size }
        var done = 0L
        val urls = HashMap<String, String>()
        // Drop the old end marker; new tiles go after the last one
        if (out.exists()) java.io.RandomAccessFile(out, "rw").use { it.setLength(end) }
        try {
            java.io.FileOutputStream(out, true).buffered(1 shl 16).use { os ->
                for (t in todo) {
                    writeHeader(os, t.name, t.size)
                    val before = done
                    // A tile can run across two pieces of a split pack
                    val pieces = if (p.chunks.isEmpty()) listOf(Triple(p.region.parts.first { it.part == "routing" }.file, t.offset, t.size))
                        else buildList {
                            var off = t.offset; var left = t.size
                            while (left > 0) {
                                val inChunk = off % p.chunkSize
                                val n = minOf(left, p.chunkSize - inChunk)
                                add(Triple(p.chunks[(off / p.chunkSize).toInt()], inChunk, n))
                                off += n; left -= n
                            }
                        }
                    for ((file, off, n) in pieces) {
                        rangeTo(file, off, n, urls, os) { got -> onProgress(before + got, total) }
                    }
                    done = before + t.size
                    val pad = ((512 - t.size % 512) % 512).toInt()
                    if (pad > 0) os.write(ByteArray(pad))
                    onProgress(done, total)
                }
                os.write(ByteArray(1024)) // end of tar: two empty blocks
            }
        } catch (e: Throwable) {
            // Put the file back as it was (old tiles + end marker), or remove a new one
            runCatching {
                if (end == 0L) out.delete()
                else java.io.RandomAccessFile(out, "rw").use { f -> f.setLength(end); f.seek(end); f.write(ByteArray(1024)) }
            }
            throw e
        }
    }

    /** Copy bytes [offset, offset+size) of a release file into [os]. Retries a broken connection where it stopped. */
    private fun rangeTo(file: String, offset: Long, size: Long, urls: HashMap<String, String>, os: OutputStream, progress: (Long) -> Unit) {
        var got = 0L
        var attempt = 0
        val buf = ByteArray(1 shl 16)
        var lastReport = 0L
        while (got < size) {
            if (Net.offline) throw java.io.IOException("Fully offline is on")
            val url = urls[file] ?: resolve(OfflinePacks.BASE + file).also { urls[file] = it }
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 20000; c.readTimeout = 60000
                c.setRequestProperty("User-Agent", Net.UA)
                c.setRequestProperty("Accept-Encoding", "identity")
                c.setRequestProperty("Range", "bytes=${offset + got}-${offset + size - 1}")
                val code = c.responseCode
                if (code != 206) {
                    if (++attempt >= 4) throw java.io.IOException("Routes server answered $code")
                    urls.remove(file); continue // the link may have expired
                }
                c.inputStream.use { inp ->
                    while (got < size) {
                        val n = inp.read(buf, 0, minOf(buf.size.toLong(), size - got).toInt())
                        if (n < 0) break
                        os.write(buf, 0, n); got += n
                        if (got - lastReport > 512_000) { lastReport = got; progress(got) }
                    }
                }
            } catch (e: java.io.IOException) {
                if (++attempt >= 4) throw e
                urls.remove(file)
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

    /** Tar header for a file of [size] bytes (the data and padding follow). */
    private fun writeHeader(os: OutputStream, name: String, size: Long) {
        val h = ByteArray(512)
        fun put(str: String, at: Int) { val b = str.toByteArray(Charsets.US_ASCII); System.arraycopy(b, 0, h, at, b.size) }
        put(name, 0)
        put("0000644\u0000", 100); put("0000000\u0000", 108); put("0000000\u0000", 116)
        put(String.format("%011o", size) + "\u0000", 124)
        put(String.format("%011o", System.currentTimeMillis() / 1000) + "\u0000", 136)
        put("        ", 148)          // checksum field counts as spaces while summing
        h[156] = '0'.code.toByte()   // regular file
        put("ustar\u0000", 257); put("00", 263)
        val sum = h.sumOf { it.toInt() and 0xff }
        put(String.format("%06o", sum) + "\u0000 ", 148)
        os.write(h)
    }
}
