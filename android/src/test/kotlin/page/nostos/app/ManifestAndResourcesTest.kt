package page.nostos.app

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ManifestAndResourcesTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun mainManifestDeclaresOnlyNeededPermissions() {
        val manifest = File("src/main/AndroidManifest.xml")
        assertTrue("manifest at ${manifest.absolutePath}", manifest.isFile)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
        val permissions = document.getElementsByTagName("uses-permission")
        val names = mutableListOf<String>()
        for (index in 0 until permissions.length) {
            val element = permissions.item(index) as Element
            names += element.getAttribute("android:name")
        }
        assertEquals(
            listOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
                "android.permission.WAKE_LOCK",
                "android.permission.CAMERA",
                "android.permission.RECORD_AUDIO",
                // Direct-distribution APK updates from signed GitHub Releases (stripped for Play builds; see docs/release.md).
                "android.permission.REQUEST_INSTALL_PACKAGES",
            ).sorted(),
            names.sorted(),
        )
        assertEquals("no Play Services library", 0, document.getElementsByTagName("uses-library").length)
    }

    @Test
    fun manifestDeclaresMediaPlaybackServiceForAndroidAuto() {
        val manifest = File("src/main/AndroidManifest.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
        val services = document.getElementsByTagName("service")
        var found = false
        for (index in 0 until services.length) {
            val service = services.item(index) as Element
            if (service.getAttribute("android:name") == ".player.NostosAudioService") {
                found = true
                assertEquals("true", service.getAttribute("android:exported"))
                assertEquals("mediaPlayback", service.getAttribute("android:foregroundServiceType"))
                val actions = service.getElementsByTagName("action")
                val actionNames = (0 until actions.length).map { (actions.item(it) as Element).getAttribute("android:name") }
                assertTrue(actionNames.contains("androidx.media3.session.MediaLibraryService"))
                val metadata = service.getElementsByTagName("meta-data")
                var carMeta = false
                for (metaIndex in 0 until metadata.length) {
                    val meta = metadata.item(metaIndex) as Element
                    if (meta.getAttribute("android:name") == "com.google.android.gms.car.application") {
                        carMeta = true
                        assertEquals("@xml/automotive_app_desc", meta.getAttribute("android:resource"))
                    }
                }
                assertTrue("Android Auto meta-data must be declared", carMeta)
            }
        }
        assertTrue("NostosAudioService must be declared", found)
        val automotive = File("src/main/res/xml/automotive_app_desc.xml")
        assertTrue(automotive.isFile)
        assertTrue(automotive.readText().contains("<uses name=\"media\""))
    }

    @Test
    fun nostosPairedLinkResolvesToMainActivityInSingleTask() {
        val intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("nostos://paired?denied=1&extra=ignored")).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                setPackage(context.packageName)
            }
        val resolved = context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        assertNotNull("nostos://paired must resolve", resolved)
        val activityInfo = resolved!!.activityInfo
        assertTrue(activityInfo.name.endsWith("MainActivity"))
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, activityInfo.launchMode)
    }

    @Test
    fun networkSecurityConfigResourceIsPresent() {
        val parser = context.resources.getXml(R.xml.network_security_config)
        try {
            var sawBaseConfig = false
            var inTrustAnchors = false
            val trusted = mutableSetOf<String>()
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                val eventType = parser.eventType
                if (eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "base-config") {
                    sawBaseConfig = true
                    assertEquals("true", parser.getAttributeValue(null, "cleartextTrafficPermitted"))
                }
                if (eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "trust-anchors") {
                    inTrustAnchors = true
                }
                if (eventType == org.xmlpull.v1.XmlPullParser.END_TAG && parser.name == "trust-anchors") {
                    inTrustAnchors = false
                }
                if (inTrustAnchors && eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "certificates") {
                    parser.getAttributeValue(null, "src")?.let { trusted += it }
                }
            }
            assertTrue("base-config must exist", sawBaseConfig)
            assertEquals("system and user CAs", setOf("system", "user"), trusted)
        } finally {
            parser.close()
        }
    }
}
