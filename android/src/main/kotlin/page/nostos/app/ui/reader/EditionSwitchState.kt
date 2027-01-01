package page.nostos.app.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import page.nostos.app.R

/**
 * One running switch between the ebook and its audiobook. The server may have
 * to listen to the audio to find the sentence, so the sheet stays open and
 * says what happens; closing the sheet gives up the switch.
 */
class EditionSwitchState(
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    var running by mutableStateOf(false)
        private set
    var slow by mutableStateOf(false)
        private set

    fun start(switch: suspend () -> Unit) {
        if (running) return
        running = true
        job =
            scope.launch {
                val slowTimer =
                    launch {
                        delay(SwitchEditionController.SLOW_AFTER_MILLIS)
                        slow = true
                    }
                try {
                    switch()
                } finally {
                    slowTimer.cancel()
                    running = false
                    slow = false
                }
            }
    }

    fun cancel() {
        job?.cancel()
    }
}

@Composable
fun rememberEditionSwitchState(): EditionSwitchState {
    val scope = rememberCoroutineScope()
    return remember(scope) { EditionSwitchState(scope) }
}

/** What the chosen row says while the place is looked up; null when nothing runs. */
@Composable
fun EditionSwitchState.statusText(): String? =
    when {
        !running -> null
        slow -> stringResource(R.string.switch_edition_slow)
        else -> stringResource(R.string.switch_edition_finding_place)
    }
