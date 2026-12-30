package page.nostos.app.player

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import page.nostos.app.R
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosSegmented
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.reader.ReaderSheetHeader
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.AudioDefaults
import page.nostos.shared.repository.AudioPlaybackMath
import java.text.DecimalFormatSymbols

/** Formats a playback speed with the reader's decimal separator, for example `1,25` in Swedish. */
@Composable
internal fun localizedSpeed(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    return AudioPlaybackMath.formatSpeed(speed).replace('.', separator)
}

/**
 * The audiobook's speed, shared by the full player and the read-along bar: the
 * speed now between a slower and a faster button, and the common speeds in one
 * row. It stays open, so the listener hears each step before settling.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSpeedSheet(
    speed: Float,
    onSpeedSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val current = AudioPlaybackMath.clampSpeed(speed)
    val choose: (Float) -> Unit = { next ->
        haptics.tapSelection()
        onSpeedSelect(next)
    }
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge)
                    .testTag("playback-speed-sheet"),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.player_speed_title),
                onClose = onDismiss,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.large, bottom = NostosSpacing.xLarge),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpeedStepButton(
                    painter = painterResource(R.drawable.ic_minus),
                    contentDescription = stringResource(R.string.player_speed_slower),
                    enabled = current > AudioDefaults.MIN_SPEED,
                    onClick = { choose(AudioPlaybackMath.nudgeSpeed(current, -1)) },
                    tag = "playback-speed-slower",
                )
                Text(
                    text = stringResource(R.string.player_speed_option, localizedSpeed(current)),
                    modifier =
                        Modifier
                            .widthIn(min = NostosSizes.speedReadoutWidth)
                            .testTag("playback-speed-readout")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    style = NostosType.speedReadout,
                    color = colors.text,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                SpeedStepButton(
                    painter = painterResource(R.drawable.ic_plus),
                    contentDescription = stringResource(R.string.player_speed_faster),
                    enabled = current < AudioDefaults.MAX_SPEED,
                    onClick = { choose(AudioPlaybackMath.nudgeSpeed(current, 1)) },
                    tag = "playback-speed-faster",
                )
            }
            SpeedPresets(current = current, onSelect = choose)
        }
    }
}

/** The common speeds in one row; on a very narrow screen or with very large text they take two. */
@Composable
private fun SpeedPresets(
    current: Float,
    onSelect: (Float) -> Unit,
) {
    val presets = AudioDefaults.SPEED_PRESETS
    val windowWidth =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width
                .toDp()
        }
    val narrow = windowWidth < NostosSizes.minThreeColumnWidth
    val perRow =
        if (narrow || LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE) {
            NostosSizes.SPEED_PRESETS_PER_LARGE_ROW
        } else {
            presets.size
        }
    Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
        presets.chunked(perRow).forEach { row ->
            NostosSegmented(
                options = row.map { it to stringResource(R.string.player_speed_option, localizedSpeed(it)) },
                selected = current,
                onSelect = onSelect,
            )
        }
    }
}

@Composable
private fun SpeedStepButton(
    painter: Painter,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    NostosIconButton(
        painter = painter,
        contentDescription = contentDescription,
        onClick = onClick,
        enabled = enabled,
        modifier =
            Modifier
                .clip(CircleShape)
                .border(NostosSpacing.hairline, NostosTheme.colors.border, CircleShape)
                .testTag(tag),
    )
}
