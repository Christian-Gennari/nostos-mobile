package page.nostos.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import page.nostos.app.R
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.shared.repository.AudioPlaybackMath

/** Compact clip bar shown on any screen while a clip plays on its own. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun ClipPlayerBar(
    controller: ClipPlayerController,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    if (!state.active) return
    val colors = NostosTheme.colors
    val span = (state.clipEndSeconds - state.clipStartSeconds).coerceAtLeast(0.001)
    val progress =
        ((state.positionSeconds - state.clipStartSeconds) / span).coerceIn(0.0, 1.0).toFloat()
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surfaceAlt),
    ) {
        LineDivider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = NostosSpacing.small, vertical = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text =
                        stringResource(
                            R.string.player_clip_range,
                            AudioPlaybackMath.formatTime(state.clipStartSeconds),
                            AudioPlaybackMath.formatTime(state.clipEndSeconds),
                        ),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Text(
                    text = AudioPlaybackMath.formatTime(state.positionSeconds),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
            NostosIconButton(
                painter = painterResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = stringResource(if (state.isPlaying) R.string.player_clip_stop else R.string.player_clip_play),
                onClick = controller::toggle,
                stateDescription =
                    stringResource(
                        if (state.isPlaying) R.string.player_state_playing else R.string.player_state_paused,
                    ),
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.player_clip_sheet_close),
                onClick = controller::stop,
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(NostosSizes.progressTrack),
            color = colors.primary,
            trackColor = colors.border,
        )
    }
}
