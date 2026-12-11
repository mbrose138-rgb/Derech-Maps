package com.rosestudios.derech.data

import android.content.Context
import com.valhalla.valhalla.Valhalla
import com.valhalla.valhalla.config.ValhallaConfigFactory
import com.valhalla.valhalla.config.ValhallaConfigManager
import com.valhalla.valhalla.files.ValhallaFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Route planning on the phone with Valhalla, reading the downloaded `<area>-routing.tar` pack.
 * Same engine and request format as the online server, so the rest of the app doesn't change.
 * One engine is kept open (opening a big pack takes a moment), and swapped when the area changes.
 */
object OfflineRouter {
    private lateinit var app: Context
    private val lock = Mutex()
    private var engine: Valhalla? = null
    private var enginePath: String? = null

    private lateinit var engineFiles: RoutingEngine

    fun init(ctx: Context) { app = ctx.applicationContext; engineFiles = RoutingEngine(app) }

    suspend fun route(tar: File, requestJson: String): String = withContext(Dispatchers.IO) {
        lock.withLock {
            val v = engineFor(tar)
            v.routeRaw(requestJson)
        }
    }

    private fun engineFor(tar: File): Valhalla {
        val path = tar.absolutePath
        engine?.let { if (enginePath == path) return it }
        runCatching { engine?.close() }
        engine = null; enginePath = null
        // The engine is downloaded separately (it isn't in the app): load it first
        engineFiles.ensureLoaded()
        val config = ValhallaConfigFactory.usingTileExtract(path)
        // Own config file, so it never clashes with anything else using the library
        val manager = ValhallaConfigManager(app, ValhallaFile(app, "valhalla-derech.json"))
        return Valhalla(app, config, manager).also { engine = it; enginePath = path }
    }

    /** Release the open pack, e.g. before it is deleted or replaced. */
    suspend fun close() = lock.withLock {
        runCatching { engine?.close() }
        engine = null; enginePath = null
    }
}
