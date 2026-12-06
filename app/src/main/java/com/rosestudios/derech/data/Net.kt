package com.rosestudios.derech.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Tiny HTTP helper. The free services (Photon, Overpass, Valhalla) ask for an identifying User-Agent. */
object Net {
    private const val UA = "Derech/0.2 (Android map app by RoseStudios; https://github.com/mbrose138-rgb/Derech-Maps)"

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** "Fully offline" switch: no internet requests at all. */
    @Volatile var offline = false

    private fun check() { if (offline) throw java.io.IOException("Fully offline mode is on") }

    suspend fun get(url: String, timeoutMs: Int = 15000): String = withContext(Dispatchers.IO) {
        check()
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw java.io.IOException("HTTP $code: ${body.take(200)}")
            body
        } finally { c.disconnect() }
    }

    suspend fun post(url: String, body: String, contentType: String, timeoutMs: Int = 20000): String = withContext(Dispatchers.IO) {
        check()
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Content-Type", contentType)
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw java.io.IOException("HTTP $code: ${text.take(200)}")
            text
        } finally { c.disconnect() }
    }
}
