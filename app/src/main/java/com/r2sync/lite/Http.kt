package com.r2sync.lite

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** HTTP client ringan tanpa dependency eksternal. */
object Http {
    private fun conn(url: String, method: String, auth: String?): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 20000
        c.readTimeout = 120000
        c.instanceFollowRedirects = true
        c.setRequestProperty("Accept", "*/*")
        if (!auth.isNullOrEmpty()) c.setRequestProperty("Authorization", auth)
        return c
    }
    private fun response(c: HttpURLConnection): Pair<Int, ByteArray> {
        return try {
            val code = c.responseCode
            val stream = if (code < 400) c.inputStream else c.errorStream
            code to (stream?.use { it.readBytes() } ?: ByteArray(0))
        } finally { c.disconnect() }
    }
    fun get(url: String, auth: String?): Pair<Int, ByteArray> = response(conn(url, "GET", auth).apply { connect() })
    fun postJson(url: String, json: String): Pair<Int, ByteArray> {
        val c = conn(url, "POST", null)
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        return response(c)
    }
    fun putStream(url: String, auth: String, ins: InputStream): Pair<Int, ByteArray> {
        val c = conn(url, "PUT", auth)
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/octet-stream")
        c.outputStream.use { out -> ins.copyTo(out, 64 * 1024) }
        return response(c)
    }
    fun putEmpty(url: String, auth: String): Pair<Int, ByteArray> {
        val c = conn(url, "PUT", auth)
        c.doOutput = true
        c.outputStream.use { }
        return response(c)
    }
    fun delete(url: String, auth: String): Int {
        val c = conn(url, "DELETE", auth)
        return try { c.responseCode } finally { c.disconnect() }
    }
}
