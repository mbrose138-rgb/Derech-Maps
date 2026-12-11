package com.rosestudios.derech.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * The offline directions engine (Valhalla, about 130 MB unpacked) is not part of the app.
 * It is downloaded (about 33 MB) when you turn on offline directions, unpacked into the app's
 * private folder and loaded from there. The app itself carries only a tiny placeholder with
 * the same name, so the routing library loads without it.
 */
class RoutingEngine(private val ctx: Context) {
    companion object {
        /** Must match the valhalla-mobile version in gradle/libs.versions.toml. */
        const val VERSION = "0.6.6"
        const val BASE = "https://github.com/mbrose138-rgb/Derech-Maps/releases/download/engine/"
        @Volatile private var loaded = false
    }

    private val sp = ctx.getSharedPreferences("derech-engine", Context.MODE_PRIVATE)
    private val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /** 64-bit phones get the arm64 engine, older 32-bit ones the arm one. */
    private val abi: String get() = if (android.os.Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
    private val fileName: String get() = "valhalla-$VERSION-$abi.so.gz"

    /** Unpacked engine, in the app's private folder (Android only runs code from there, not from shared storage). */
    private val libFile: File get() = File(File(ctx.filesDir, "engine").also { it.mkdirs() }, "libvalhalla-$VERSION-$abi.so")
    private val gzFile: File get() = File(File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "engine").also { it.mkdirs() }, fileName)

    val installed: Boolean get() = libFile.exists() && libFile.length() > 1_000_000
    val sizeBytes: Long get() = if (installed) libFile.length() else 0L

    /** Download size, shown before downloading. */
    val downloadMb = 33

    fun startDownload() {
        if (installed || downloading()) return
        gzFile.delete()
        val req = DownloadManager.Request(Uri.parse(BASE + fileName))
            .setTitle("Derech offline directions").setDescription("Engine for directions without signal")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(gzFile))
            .setAllowedOverMetered(sp.getBoolean("mobileData", true))
            .addRequestHeader("User-Agent", Net.UA)
        sp.edit().putLong("id", dm.enqueue(req)).apply()
    }

    fun downloading(): Boolean = state()?.let { it in 0f..0.998f } ?: false

    /**
     * Download progress 0..1, 1 = installed, null = nothing happening, -1 = failed.
     * When the download has finished, unpacks it (call off the main thread).
     */
    fun state(): Float? {
        if (installed) return 1f
        val id = sp.getLong("id", -1L).takeIf { it >= 0 } ?: return null
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) { sp.edit().remove("id").apply(); return null }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> 0.999f
                DownloadManager.STATUS_FAILED -> { sp.edit().remove("id").apply(); -1f }
                else -> if (total > 0) (got.toFloat() / total).coerceIn(0f, 0.98f) else 0f
            }
        }
        return null
    }

    /** Unpack a finished download. Returns true when the engine is ready. */
    fun finishIfDownloaded(): Boolean {
        if (installed) return true
        if (state() != 0.999f || !gzFile.exists()) return false
        val tmp = File(libFile.path + ".part")
        runCatching {
            GZIPInputStream(gzFile.inputStream().buffered()).use { inp -> tmp.outputStream().use { inp.copyTo(it, 1 shl 16) } }
            tmp.setReadOnly()
            if (!tmp.renameTo(libFile)) throw java.io.IOException("Couldn't save the engine")
        }.onFailure { tmp.delete(); return false }
        gzFile.delete(); sp.edit().remove("id").apply()
        return true
    }

    fun cancel() {
        sp.getLong("id", -1L).takeIf { it >= 0 }?.let { runCatching { dm.remove(it) } }
        sp.edit().remove("id").apply(); gzFile.delete()
    }

    /** Remove the engine (takes effect fully after the app restarts if it was in use). */
    fun remove() { cancel(); libFile.setWritable(true); libFile.delete() }

    /** Load the engine into the app. Must happen before the routing library is first used. */
    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        if (!installed) throw java.io.IOException("Offline directions aren't downloaded. Turn them on in Offline areas")
        System.load(libFile.absolutePath)
        loaded = true
    }
}
