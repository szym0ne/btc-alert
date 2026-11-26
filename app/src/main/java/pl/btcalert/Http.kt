package pl.btcalert

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Wspólni klienci HTTP/WebSocket (OkHttp). */
object Http {

    /** Krótkie limity czasu – zapytania REST muszą się zmieścić w czasie życia BroadcastReceivera. */
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Klient WebSocket: bez limitu odczytu (połączenie jest stałe).
     * Martwe połączenie wykrywa nasz własny strażnik w [BinanceLiveFeed].
     */
    val wsClient: OkHttpClient = client.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    /** GET zwracający treść odpowiedzi. Anulowanie korutyny przerywa zapytanie. */
    suspend fun get(url: String): String = suspendCancellableCoroutine { cont ->
        val call = client.newCall(
            Request.Builder().url(url).header("Accept", "application/json").build()
        )
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        cont.resumeWithException(IOException("HTTP ${it.code}"))
                    } else {
                        cont.resume(it.body?.string().orEmpty())
                    }
                }
            }
        })
    }
}
