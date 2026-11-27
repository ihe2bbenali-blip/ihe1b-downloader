package com.ihe1b.downloader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.net.HttpURLConnection
import java.net.URL

/** Tiny HTTP helpers for previews (no yt-dlp, so they answer in well under a second). */
object Net {
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"

    private fun open(url: String, timeoutMs: Int): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
        }

    fun text(url: String, timeoutMs: Int = 6000): String? = try {
        val c = open(url, timeoutMs)
        try { if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null }
        finally { c.disconnect() }
    } catch (t: Throwable) { null }

    /** Downloads and decodes an image, scaled down so its longest side is about [maxPx]. */
    fun bitmap(url: String, maxPx: Int = 480, timeoutMs: Int = 8000): Bitmap? = try {
        val c = open(url, timeoutMs)
        try {
            val bytes = if (c.responseCode in 200..299) c.inputStream.use { it.readBytes() } else ByteArray(0)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } finally { c.disconnect() }
    } catch (t: Throwable) { null } // includes OutOfMemoryError: a missing thumbnail must never crash the app
}
