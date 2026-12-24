package page.nostos.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import page.nostos.app.data.NostosDeepLink
import page.nostos.app.data.wrapWithAppLanguage
import page.nostos.app.ui.NostosApp

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.wrapWithAppLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as NostosApplication).container
        handleLaunchPairingIntent(intent, savedInstanceState, container.pairingReturns)
        if (savedInstanceState == null) container.handleLaunchIntent(intent)
        setContent {
            NostosApp(container)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val container = (application as NostosApplication).container
        handlePairingIntent(intent, container)
        container.handleLaunchIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as NostosApplication).container.onAppOpened()
    }

    private fun handlePairingIntent(
        intent: Intent?,
        container: AppContainer,
    ) {
        val denied = NostosDeepLink.denied(intent?.data) ?: return
        container.pairingReturns.onAppReturned(denied)
    }
}

/**
 * Handles the launch intent only on a fresh start. Rotation or process death
 * restores with a saved state and must not replay an old `nostos://paired` link.
 */
internal fun handleLaunchPairingIntent(
    intent: Intent?,
    savedInstanceState: Bundle?,
    pairingReturns: page.nostos.app.data.PairingReturnBus,
) {
    if (savedInstanceState != null) return
    val denied = NostosDeepLink.denied(intent?.data) ?: return
    pairingReturns.onAppReturned(denied)
}
