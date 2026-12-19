package pl.btcalert

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * A server on this computer, for testing the app's real HTTP code: reads the request, sends [answer] exactly as
 * written here and closes the connection, or keeps it [open]. [block] has 10 s – a request that never ends fails.
 */
fun withServer(answer: String, open: Boolean = false, block: suspend (url: String, request: () -> String) -> Unit) {
    val server = ServerSocket(0)
    val request = StringBuffer()
    thread(isDaemon = true) {
        runCatching {
            while (true) {
                server.accept().use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine()
                        if (line.isNullOrEmpty()) break
                        request.append(line).append('\n')
                    }
                    s.getOutputStream().apply { write(answer.toByteArray()); flush() }
                    if (open) reader.read() // until the client hangs up
                }
            }
        }
    }
    server.use { runBlocking { withTimeout(10_000) { block("http://127.0.0.1:${it.localPort}/", request::toString) } } }
}
