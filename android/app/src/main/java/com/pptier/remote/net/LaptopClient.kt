package com.pptier.remote.net

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Talks to one laptop: live updates in, button presses out. */
class LaptopClient(val laptop: Laptop, val pin: String) {
    private val base = "http://${laptop.host}:${laptop.port}"
    private val pinParam = URLEncoder.encode(pin, "UTF-8")
    private val json = "application/json".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // The laptop sends a heartbeat every 15 s, so 40 s of silence means the Wi-Fi link is gone.
    private val stream = http.newBuilder()
        .readTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val thumbCache = LruCache<String, ImageBitmap>(160)

    /** HTTP status of a ping: 200 ok, 401 wrong PIN, -1 unreachable. */
    suspend fun ping(): Int = withContext(Dispatchers.IO) {
        try {
            http.newCall(command("ping", emptyMap())).execute().use { it.code }
        } catch (_: Exception) {
            -1
        }
    }

    /** Sends a command. Returns null on success, or a message to show the presenter. */
    suspend fun send(cmd: String, extra: Map<String, Any?>): String? = withContext(Dispatchers.IO) {
        try {
            http.newCall(command(cmd, extra)).execute().use { r ->
                if (r.code == 401) return@withContext "Wrong PIN"
                val o = JSONObject(r.body.string())
                if (o.optBoolean("ok")) null else o.optString("error", "Something went wrong")
            }
        } catch (_: Exception) {
            "Can't reach the laptop"
        }
    }

    private fun command(cmd: String, extra: Map<String, Any?>): Request {
        val body = JSONObject().apply {
            put("cmd", cmd)
            put("pin", pin)
            extra.forEach { (k, v) -> put(k, v) }
        }
        return Request.Builder().url("$base/api/cmd").post(body.toString().toRequestBody(json)).build()
    }

    fun listen(onView: (RemoteView) -> Unit, onConnected: () -> Unit, onFail: (code: Int) -> Unit): EventSource {
        val request = Request.Builder()
            .url("$base/api/events?role=app&k=$pinParam")
            .header("Accept", "text/event-stream")
            .build()
        return EventSources.createFactory(stream).newEventSource(request, object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) = onConnected()

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (type == "view") runCatching { RemoteView.parse(data) }.onSuccess(onView)
            }

            override fun onClosed(eventSource: EventSource) = onFail(-1)

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                onFail(response?.code ?: -1)
            }
        })
    }

    /** Picture of a PowerPoint slide (0-based index), cached in memory. */
    suspend fun thumb(index: Int, key: String): ImageBitmap? {
        val cacheKey = "$key/$index"
        thumbCache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val url = "$base/api/thumb/${index + 1}.png?k=$pinParam&v=${key.hashCode()}"
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) return@withContext null
                    BitmapFactory.decodeStream(r.body.byteStream())?.asImageBitmap()?.also { thumbCache.put(cacheKey, it) }
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
