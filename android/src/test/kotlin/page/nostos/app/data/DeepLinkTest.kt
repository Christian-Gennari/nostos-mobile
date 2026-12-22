package page.nostos.app.data

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DeepLinkTest {
    @Test
    fun pairedLinkOnlyLooksAtThePairedHostAndDeniedFlag() {
        assertEquals(false, NostosDeepLink.denied(Uri.parse("nostos://paired")))
        assertEquals(true, NostosDeepLink.denied(Uri.parse("nostos://paired?denied=1")))
        assertEquals(false, NostosDeepLink.denied(Uri.parse("nostos://paired?denied=0")))
        // Extra parameters never pair anything and are ignored.
        assertEquals(
            false,
            NostosDeepLink.denied(Uri.parse("nostos://paired?code=ABC123&token=secret&pair_id=1")),
        )
        assertEquals(
            true,
            NostosDeepLink.denied(Uri.parse("nostos://paired?code=ABC123&denied=1&token=secret")),
        )
        assertNull(NostosDeepLink.denied(Uri.parse("https://paired")))
        assertNull(NostosDeepLink.denied(Uri.parse("nostos://other")))
        assertNull(NostosDeepLink.denied(null))
    }

    @Test
    fun returnBusDeliversDeniedAndRefreshSignals() {
        val bus = PairingReturnBus()
        val events = mutableListOf<Boolean>()
        val job =
            CoroutineScope(Dispatchers.Unconfined).launch {
                bus.events.collect { events += it }
            }
        bus.onAppReturned(false)
        bus.onAppReturned(true)
        assertEquals(listOf(false, true), events)
        job.cancel()
    }
}
