package page.nostos.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network

/**
 * Turns the network coming back into one sync trigger. The first available
 * callback is the network already present at registration, not a return.
 */
internal class NetworkReturnDetector(
    private val onReturned: () -> Unit,
) {
    private var lost = false

    fun onLost() {
        lost = true
    }

    fun onAvailable() {
        if (!lost) return
        lost = false
        onReturned()
    }
}

/** Registers the default network callback while the app process is alive. */
class NetworkWatcher(
    context: Context,
    onReturned: () -> Unit,
) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val detector = NetworkReturnDetector(onReturned)
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        if (callback != null) return
        val networkCallback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    detector.onAvailable()
                }

                override fun onLost(network: Network) {
                    detector.onLost()
                }
            }
        runCatching {
            connectivity?.registerDefaultNetworkCallback(networkCallback)
            callback = networkCallback
        }
    }

    fun stop() {
        val current = callback ?: return
        callback = null
        runCatching { connectivity?.unregisterNetworkCallback(current) }
    }
}
