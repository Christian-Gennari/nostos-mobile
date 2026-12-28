package page.nostos.app.data

import android.app.Application
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LookupResumeOfferStoreTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun offerIsRecordedOnceShownOnceAndConsumedLocally() {
        val store = SharedPrefsLookupResumeOfferStore(context)
        val bookId = "019b6f3e-4444-7000-8000-000000000901"
        assertFalse(store.hasOffer(bookId))
        store.markOffer(bookId)
        assertTrue(store.hasOffer(bookId))
        store.clearOffer(bookId)
        assertFalse(store.hasOffer(bookId))
        // Once-only: a later sustained lookup does not offer again for this book.
        store.markOffer(bookId)
        assertFalse(store.hasOffer(bookId))
    }

    @Test
    fun noneStoreNeverOffers() {
        assertFalse(LookupResumeOfferStore.None.hasOffer("any"))
        LookupResumeOfferStore.None.markOffer("any")
        assertFalse(LookupResumeOfferStore.None.hasOffer("any"))
        LookupResumeOfferStore.None.clearOffer("any")
    }
}
