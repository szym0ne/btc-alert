package pl.btcalert

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Whether phones trust the app's servers. Version 1.2 got no rates from the ECB on Android 8–14: Android knows the
 * root of its certificate only since version 15. No test noticed, because computers know that root too. Since 1.2.1
 * the app brings it along – for the ECB only.
 */
class CertificatesTest {

    /** Both roots from which Sectigo issues server certificates: the ECB has one from E46, its next one may be from R46. */
    private val ecbRoots = mapOf(
        "ecb_root_e46" to "C90F26F0FB1B4018B22227519B5CA2B53E2CA5B3BE5CF18EFE1BEF47380C5383",
        "ecb_root_r46" to "7BB647A62AEEAC88BF257AA522D01FFEA395E0AB45C73F93F65654EC38F25A06",
    )

    private val servers = setOf(
        "api.binance.com", "data-api.binance.vision", "stream.binance.com", "data-stream.binance.vision",
        "api.coingecko.com", "www.ecb.europa.eu",
    )

    private fun pem(root: String): String = File("src/main/res/raw/$root.pem").readText()

    private fun certificate(root: String): X509Certificate =
        CertificateFactory.getInstance("X.509").generateCertificate(pem(root).byteInputStream()) as X509Certificate

    private fun sha256(certificate: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02X".format(it) }

    private fun xml(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    private fun children(parent: Element): List<Element> =
        (0 until parent.childNodes.length).map { parent.childNodes.item(it) }.filterIsInstance<Element>()

    @Test
    fun filesHoldExactlyTheseRoots() {
        for ((root, fingerprint) in ecbRoots) {
            // Android reads nothing but certificates: any other text in the file closes the app at its first request.
            assertTrue(root, Regex("-----BEGIN CERTIFICATE-----\n[A-Za-z0-9+/=\n]+-----END CERTIFICATE-----\n").matches(pem(root)))
            assertEquals(root, fingerprint, sha256(certificate(root)))
        }
    }

    @Test
    fun onlyTheEcbUsesThem() {
        val application = children(xml("src/main/AndroidManifest.xml")).single { it.tagName == "application" }
        assertEquals("@xml/network_security_config", application.getAttribute("android:networkSecurityConfig"))
        // One exception for one server. Everything else stays as Android has it: its own roots, only encrypted connections.
        val exception = children(xml("src/main/res/xml/network_security_config.xml")).single()
        assertEquals("domain-config", exception.tagName)
        assertEquals(0, exception.attributes.length)
        val (domain, anchors) = children(exception).also { assertEquals(listOf("domain", "trust-anchors"), it.map { e -> e.tagName }) }
        assertEquals("ecb.europa.eu", domain.textContent)
        assertEquals("true", domain.getAttribute("includeSubdomains"))
        assertEquals(listOf("system") + ecbRoots.keys.map { "@raw/$it" }, children(anchors).map { it.getAttribute("src") })
    }

    @Test
    fun everyServerOfTheAppIsChecked() {
        val inCode = File("src/main/java").walk().filter { it.extension == "kt" }
            .flatMap { Regex("""(?:https?|wss?)://([a-z0-9.-]+)""").findAll(it.readText()) }.map { it.groupValues[1] }.toSet()
        assertEquals(servers, inCode - "dontkillmyapp.com") // opened in the browser
    }

    // --- With the real servers, only on request like EcbLiveTest ---

    private fun onlyOnRequest() = assumeTrue("Set BTC_ALERT_LIVE=1 to ask the real servers", System.getenv("BTC_ALERT_LIVE") == "1")

    /** Trusts only [roots]; null – those of this computer. */
    private fun trust(roots: List<X509Certificate>?): X509TrustManager {
        val store = roots?.let {
            KeyStore.getInstance("PKCS12").apply {
                load(null)
                it.forEachIndexed { i, root -> setCertificateEntry("$i", root) }
            }
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        return factory.trustManagers.filterIsInstance<X509TrustManager>().single()
    }

    private fun sockets(trust: X509TrustManager) = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory

    /** Connects like a phone with those roots. Android 8 and 9 know only TLS 1.2. */
    private fun connect(host: String, roots: List<X509Certificate>, protocols: Array<String>?) {
        val plain = Socket().apply {
            soTimeout = 15_000
            connect(InetSocketAddress(host, 443), 10_000)
        }
        (sockets(trust(roots)).createSocket(plain, host, 443, true) as SSLSocket).use { socket ->
            socket.sslParameters = socket.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            if (protocols != null) socket.enabledProtocols = protocols
            socket.startHandshake()
        }
    }

    @Test
    fun theOldestPhonesTrustEveryServer() {
        onlyOnRequest()
        // Roots of Android 8.0 (AOSP, platform/system/ca-certificates, android-8.0.0_r1) – from this computer's own ones.
        val known = CertificatesTest::class.java.getResourceAsStream("/certs/android-8.0.0_r1.txt")!!.use { it.reader().readLines() }.toSet()
        val android8 = trust(null).acceptedIssuers.filter { sha256(it) in known }
        for (host in servers) {
            val roots = if (host.endsWith(".ecb.europa.eu")) android8 + ecbRoots.keys.map(::certificate) else android8
            for (protocols in listOf(arrayOf("TLSv1.2"), null)) {
                runCatching { connect(host, roots, protocols) }.onFailure { throw AssertionError("$host: $it", it) }
            }
        }
    }

    @Test
    fun ratesComeWithTheseRootsAlone() {
        onlyOnRequest()
        val trust = trust(ecbRoots.keys.map(::certificate))
        val client = OkHttpClient.Builder().sslSocketFactory(sockets(trust), trust).build()
        val rates = runBlocking {
            FxRates.fetchLatest(get = { url, accept ->
                client.newCall(Request.Builder().url(url).header("Accept", accept).build()).execute().use { it.body!!.string() }
            })
        }
        assertEquals(RatesFixtures.ECB_PER_EUR.keys, rates.perEur.keys)
    }
}
