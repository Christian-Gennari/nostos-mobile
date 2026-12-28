package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit

/** Local, never-synced once-only resume offer after a sustained lookup. */
interface LookupResumeOfferStore {
    fun hasOffer(bookId: String): Boolean

    /** Records the offer only when this book has never been offered before. */
    fun markOffer(bookId: String)

    /** Consumes the offer so it is not shown again. */
    fun clearOffer(bookId: String)

    object None : LookupResumeOfferStore {
        override fun hasOffer(bookId: String): Boolean = false

        override fun markOffer(bookId: String) = Unit

        override fun clearOffer(bookId: String) = Unit
    }
}

/**
 * Stores one offer state per book in private preferences, never in the
 * database outbox and never sent to the server.
 */
class SharedPrefsLookupResumeOfferStore(
    context: Context,
) : LookupResumeOfferStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun hasOffer(bookId: String): Boolean = prefs.getString(key(bookId), null) == STATE_PENDING

    override fun markOffer(bookId: String) {
        if (prefs.contains(key(bookId))) return
        prefs.edit { putString(key(bookId), STATE_PENDING) }
    }

    override fun clearOffer(bookId: String) {
        prefs.edit { putString(key(bookId), STATE_SHOWN) }
    }

    private fun key(bookId: String): String = "$PREFIX$bookId"

    private companion object {
        const val PREFS_NAME = "nostos_lookup_resume_offers"
        const val PREFIX = "offer_"
        const val STATE_PENDING = "pending"
        const val STATE_SHOWN = "shown"
    }
}
