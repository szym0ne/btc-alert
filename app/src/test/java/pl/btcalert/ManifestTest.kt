package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** What the code needs from AndroidManifest.xml and neither the compiler nor lint checks. */
class ManifestTest {

    @Test
    fun checksMayKeepThePhoneAwake() {
        // Without this permission the wake lock of AlarmReceiver would close the app at its first check.
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val permissions = manifest.getElementsByTagName("uses-permission")
        val wakeLock = (0 until permissions.length).map { permissions.item(it) as Element }
            .filter { it.getAttribute("android:name") == "android.permission.WAKE_LOCK" }
        assertEquals(1, wakeLock.size)
        assertEquals("on every version of Android", 1, wakeLock.single().attributes.length)
    }
}
