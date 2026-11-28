package com.opendictate.app.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.opendictate.app.model.McpRegistry
import com.opendictate.app.model.McpRegistryEntry
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Searches the official MCP Registry so a server can be added by its name. Only the search words
 * leave the phone; icons come from the addresses their publishers listed and stay in memory.
 */
internal object McpRegistryClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        // An icon host must not move a request off HTTPS.
        .followSslRedirects(false)
        .build()

    private val icons = object : LruCache<String, Bitmap>(ICON_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Servers this app can add, best match first; null when the registry could not be read. */
    suspend fun search(query: String): List<McpRegistryEntry>? = withContext(Dispatchers.IO) {
        val url = McpRegistry.SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("search", query)
            .addQueryParameter("version", "latest")
            .addQueryParameter("limit", McpRegistry.SEARCH_LIMIT.toString())
            .build()
        try {
            client.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                McpRegistry.results(response.body.string(), query)
            }
        } catch (_: IOException) {
            null
        }
    }

    fun cachedIcon(url: String): Bitmap? = icons.get(url)

    /** The icon at [url] scaled near [McpRegistry.ICON_PIXELS], or null when it cannot be shown. */
    suspend fun icon(url: String): Bitmap? = icons.get(url) ?: withContext(Dispatchers.IO) {
        val bytes = try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body.contentLength() > MAX_ICON_BYTES) return@withContext null
                body.source().apply { request(MAX_ICON_BYTES + 1) }.buffer.let { buffer ->
                    if (buffer.size > MAX_ICON_BYTES) return@withContext null
                    buffer.readByteArray()
                }
            }
        } catch (_: IOException) {
            return@withContext null
        } catch (_: IllegalArgumentException) {
            return@withContext null
        }
        decode(bytes)?.also { icons.put(url, it) }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= McpRegistry.ICON_PIXELS) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private const val MAX_ICON_BYTES = 1L shl 20
    private const val ICON_CACHE_BYTES = 4 shl 20
}
