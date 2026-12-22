package page.nostos.app.data

import android.net.Uri
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Carries `nostos://paired` return links and app resumes to the pairing
 * screen. A return link only asks for an immediate poll, never a pairing by
 * itself. Extra query parameters are ignored; only `denied=1` is read.
 */
class PairingReturnBus {
    private val mutableEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val events: SharedFlow<Boolean> = mutableEvents.asSharedFlow()

    fun onAppReturned(denied: Boolean) {
        mutableEvents.tryEmit(denied)
    }
}

/** Parses a return link: null means not ours, false is refresh, true is denied. */
object NostosDeepLink {
    const val SCHEME = "nostos"
    const val HOST = "paired"

    fun denied(uri: Uri?): Boolean? {
        if (uri == null) return null
        if (uri.scheme != SCHEME || uri.host != HOST) return null
        return uri.getQueryParameter("denied") == "1"
    }
}
