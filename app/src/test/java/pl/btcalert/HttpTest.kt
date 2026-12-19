package pl.btcalert

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * The HTTP code of the price checks and ECB rates, against a server on this computer. The most important thing:
 * a request must end whatever happens, because the check waits for it.
 */
class HttpTest {

    @Test
    fun answerComesAsItIs() {
        withServer("HTTP/1.1 200 OK\r\nContent-Length: 15\r\n\r\n{\"price\": \"1\"}\n") { url, request ->
            assertEquals("{\"price\": \"1\"}\n", Http.get(url))
            assertTrue(request(), "Accept: application/json" in request())
        }
        withServer("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n") { url, request ->
            assertEquals("", Http.get(url, "text/xml"))
            assertTrue(request(), "Accept: text/xml" in request())
        }
    }

    @Test
    fun anErrorCodeIsAnError() {
        // The screen shows this text: "Couldn't fetch the price: HTTP 451".
        withServer("HTTP/1.1 451 Unavailable For Legal Reasons\r\nContent-Length: 5\r\n\r\nsorry") { url, _ ->
            val e = runCatching { Http.get(url) }.exceptionOrNull()
            assertTrue("$e", e is IOException && e.message == "HTTP 451")
        }
    }

    @Test
    fun connectionCutInTheMiddleIsAnError() {
        // Headers and a part of the body, then nothing. Until 1.1.14 such a request never ended.
        withServer("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n[{\"symbol\":\"BTCUSDT\",\"pri") { url, _ ->
            val e = runCatching { Http.get(url) }.exceptionOrNull()
            assertTrue("$e", e is IOException)
        }
    }

    @Test
    fun cancellingStopsTheDownload() {
        // The server never sends the rest. A check that ran out of time must not leave the connection open.
        withServer("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n[{", open = true) { url, request ->
            coroutineScope {
                val job = async(Dispatchers.IO) { Http.get(url) }
                while (request().isEmpty()) delay(5)
                delay(200) // now it is waiting for the rest of the body
                job.cancelAndJoin()
                withTimeout(2_000) { while (Http.client.dispatcher.runningCallsCount() > 0) delay(5) }
            }
        }
    }

    @Test
    fun noRequestIsWithoutALimit() {
        // When the signal is lost halfway, the connection does not break – it goes silent, and only these limits end it.
        // The whole check has 25 s, so a request that takes longer than 10 s would leave no time for another server.
        assertTrue(Http.client.callTimeoutMillis in 1..10_000)
        assertTrue(Http.client.readTimeoutMillis in 1..10_000)
        assertTrue(Http.client.connectTimeoutMillis in 1..10_000)
    }
}
