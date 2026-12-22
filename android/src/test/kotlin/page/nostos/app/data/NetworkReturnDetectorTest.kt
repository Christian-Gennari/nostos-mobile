package page.nostos.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkReturnDetectorTest {
    @Test
    fun triggersOnlyWhenNetworkComesBackAfterLoss() {
        var calls = 0
        val detector = NetworkReturnDetector { calls += 1 }
        // First available is the network present at registration, not a return.
        detector.onAvailable()
        assertEquals(0, calls)
        detector.onAvailable()
        assertEquals(0, calls)
        detector.onLost()
        detector.onAvailable()
        assertEquals(1, calls)
        // Another available without a loss does not trigger again.
        detector.onAvailable()
        assertEquals(1, calls)
        detector.onLost()
        detector.onLost()
        detector.onAvailable()
        assertEquals(2, calls)
    }
}
