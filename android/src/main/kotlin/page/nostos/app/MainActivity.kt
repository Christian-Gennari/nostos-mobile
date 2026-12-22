package page.nostos.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import page.nostos.app.data.NostosDeepLink
import page.nostos.app.ui.NostosApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as NostosApplication).container
        handlePairingIntent(intent, container)
        setContent {
            NostosApp(container)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePairingIntent(intent, (application as NostosApplication).container)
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
