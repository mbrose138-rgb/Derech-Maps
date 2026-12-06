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
data class PackPart(val part: String, val file: String, val size: Long)

data class PackRegion(val id: String, val name: String, val bbox: DoubleArray, val parts: List<PackPart>) {
    fun contains(g: Geo) = g.lon >= bbox[0] && g.lat >= bbox[1] && g.lon <= bbox[2] && g.lat <= bbox[3]
    val totalSize get() = parts.sumOf { it.size }
}

data class PackManifest(val updated: String, val styleFile: String, val styleSize: Long, val regions: List<PackRegion>)

/** Download state of one file. */
data class FileState(val installed: Boolean, val downloading: Boolean, val bytes: Long, val total: Long, val failed: Boolean)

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
                parts = parts.keys().asSequence().map { k -> parts.getJSONObject(k).let { PackPart(k, it.getString("file"), it.optLong("size")) } }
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

    fun download(file: String, title: String) {
        val target = File(dir, file)
        if (target.exists()) target.delete()
        val req = DownloadManager.Request(Uri.parse(BASE + file))
            .setTitle(title).setDescription("Derech offline map")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(target))
            .setAllowedOverMetered(sp.getBoolean("mobileData", false))
            .addRequestHeader("User-Agent", "Derech (Android)")
        val id = dm.enqueue(req)
        savePending(pending().also { it[file] = id })
    }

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

    fun installed(region: PackRegion, part: String): Boolean = region.parts.firstOrNull { it.part == part }?.let { state(it.file).installed } ?: false

    fun usedBytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // ---------- offline map ----------

    /** Downloaded region whose map covers this point (smallest first, so a city pack beats a country pack). */
    fun mapRegionAt(g: Geo): PackRegion? {
        val m = cachedManifest() ?: return null
        if (!styleInstalled()) return null
        return m.regions.filter { it.contains(g) && installed(it, "map") }.minByOrNull { (it.bbox[2] - it.bbox[0]) * (it.bbox[3] - it.bbox[1]) }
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
        val m = cachedManifest() ?: return emptyList()
        return m.regions.sortedBy { r -> if (near != null && r.contains(near)) 0 else 1 }
            .mapNotNull { r -> r.parts.firstOrNull { it.part == "search" }?.let { File(dir, it.file) } }
            .filter { it.exists() && state(it.name).installed }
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
