package pl.btcalert

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/** Shared HTTP/WebSocket clients (OkHttp). */
object Http {

    /** Short timeouts – REST requests must fit in the lifetime of a BroadcastReceiver. */
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * WebSocket client: no read timeout (the connection is permanent).
     * A dead connection is detected by our own watchdog in [BinanceLiveFeed].
     */
    val wsClient: OkHttpClient = client.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    /**
     * GET returning the response body. Cancelling the coroutine aborts the request.
     * [accept] – the format to ask for: the ECB rates are XML, everything else is JSON.
     */
    suspend fun get(url: String, accept: String = "application/json"): String = suspendCancellableCoroutine { cont ->
        val call = client.newCall(
            Request.Builder().url(url).header("Accept", accept).build()
        )
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                // The connection can also break or go silent while the body is being read. OkHttp only logs an
                // exception thrown from here, so until 1.1.14 such a request never ended: a check was lost after
                // its 25 s, and in real time the exchange rates could stop refreshing until the app's restart.
                cont.resumeWith(
                    runCatching {
                        response.use {
                            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                            it.body?.string().orEmpty()
                        }
                    },
                )
            }
        })
    }
}
