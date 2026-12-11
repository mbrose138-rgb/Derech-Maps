package com.rosestudios.derech.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File

/** A newer Derech build on GitHub. */
data class AppUpdate(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

/**
 * In-app updates from GitHub: every signed build of the main branch is put on the repo's "app"
 * release, with its version in the release notes. The app compares that with its own build number,
 * downloads the APK and hands it to Android's installer.
 */
class Updater(private val ctx: Context) {
    companion object {
        const val RELEASE_API = "https://api.github.com/repos/mbrose138-rgb/Derech-Maps/releases/tags/app"
    }

    private val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val sp = ctx.getSharedPreferences("derech-update", Context.MODE_PRIVATE)
    private val dir: File get() = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "updates").also { it.mkdirs() }

    val currentCode: Int get() = runCatching {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else @Suppress("DEPRECATION") pi.versionCode
    }.getOrDefault(0)

    var lastCheck: Long
        get() = sp.getLong("lastCheck", 0L)
        set(v) = sp.edit().putLong("lastCheck", v).apply()

    /** The newest build if it's newer than this one, else null. */
    suspend fun check(): AppUpdate? {
        val o = JSONObject(Net.get(RELEASE_API, timeoutMs = 15000))
        lastCheck = System.currentTimeMillis()
        val info = JSONObject(o.optString("body").trim().ifBlank { "{}" })
        val code = info.optInt("versionCode", 0)
        val apk = info.optString("apk").ifBlank {
            val assets = o.optJSONArray("assets")
            (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url").orEmpty()
        }
        if (code <= currentCode || apk.isBlank()) return null
        return AppUpdate(code, info.optString("versionName"), apk, info.optString("notes"))
    }

    private fun apkFile(u: AppUpdate) = File(dir, "derech-${u.versionCode}.apk")

    /** Start downloading; returns the download id. */
    fun download(u: AppUpdate): Long {
        dir.listFiles()?.forEach { it.delete() }
        val req = DownloadManager.Request(Uri.parse(u.apkUrl))
            .setTitle("Derech ${u.versionName} update").setDescription("Downloading the new version")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(apkFile(u)))
            .addRequestHeader("User-Agent", Net.UA)
        return dm.enqueue(req)
    }

    /** 0..1 while downloading, 1 when done, -1 on failure. */
    fun progress(id: Long): Float {
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return -1f
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> 1f
                DownloadManager.STATUS_FAILED -> -1f
                else -> if (total > 0) (got.toFloat() / total).coerceIn(0f, 0.99f) else 0f
            }
        }
        return -1f
    }

    /** True if the downloaded APK is signed with the same key as the installed app (so it can update it). */
    fun sameSignature(u: AppUpdate): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < 28) return true
        val pm = ctx.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val mine = pm.getPackageInfo(ctx.packageName, flags).signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val theirs = pm.getPackageArchiveInfo(apkFile(u).absolutePath, flags)?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        mine == null || theirs == null || mine == theirs
    }.getOrDefault(true)

    /** Android must allow Derech to install apps (asked once, in the phone's settings). */
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() {
        runCatching {
            ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Hand the downloaded APK to Android's installer (it asks you to confirm). */
    fun install(u: AppUpdate) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apkFile(u))
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
