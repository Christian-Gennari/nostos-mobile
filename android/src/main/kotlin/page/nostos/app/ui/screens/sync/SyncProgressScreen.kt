package page.nostos.app.ui.screens.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import page.nostos.app.R
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.errorHelp
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

@Composable
fun SyncProgressScreen(
    state: SyncProgressUiState,
    onGoHome: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    LaunchedEffect(state.autoHome) {
        if (state.autoHome) onGoHome()
    }
    if (!state.showContent) {
        // Keep the background calm until the sync has taken 300 ms or failed,
        // so a quick first sync never flashes a half-drawn screen.
        Box(modifier = modifier.fillMaxSize().background(colors.background))
        return
    }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
            val viewportHeight = maxHeight
            val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = viewportHeight)
                        .padding(horizontal = NostosSpacing.screen)
                        .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.xScreen),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_nostos_arch),
                    contentDescription = null,
                    modifier =
                        Modifier
                            .offset(x = -NostosSizes.emptyMarkInset)
                            .size(NostosSizes.emptyMarkSize),
                    tint = colors.lightText,
                )
                Spacer(Modifier.height(NostosSpacing.medium))
                ScreenTitle(
                    text =
                        stringResource(
                            if (state.done) R.string.sync_progress_done_title else R.string.sync_progress_title,
                        ),
                )
                Spacer(Modifier.height(NostosSpacing.xLarge))

                val error = state.error
                if (error != null) {
                    HelpTextNotice(help = errorHelp(error), danger = true) {
                        NostosButton(
                            text = stringResource(R.string.action_try_again),
                            onClick = onRetry,
                            style = NostosButtonStyle.Primary,
                        )
                    }
                } else if (state.done) {
                    val count = state.totalBooks ?: state.fetchedBooks
                    Text(
                        text =
                            if (count > 0) {
                                pluralStringResource(R.plurals.sync_progress_done_books, count, count)
                            } else {
                                stringResource(R.string.sync_progress_done_body)
                            },
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                } else {
                    val message =
                        when {
                            state.fetchedBooks > 0 && state.totalBooks != null -> {
                                val total = state.totalBooks
                                pluralStringResource(
                                    R.plurals.sync_progress_books_known,
                                    total,
                                    state.fetchedBooks,
                                    total,
                                )
                            }

                            state.fetchedBooks > 0 -> {
                                pluralStringResource(
                                    R.plurals.sync_progress_books_count,
                                    state.fetchedBooks,
                                    state.fetchedBooks,
                                )
                            }

                            else -> {
                                stringResource(R.string.sync_progress_starting)
                            }
                        }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(NostosSpacing.medium))
                    val total = state.totalBooks
                    val progressDescription = stringResource(R.string.sync_progress_progress_description)
                    val progressModifier =
                        Modifier.clearAndSetSemantics { contentDescription = progressDescription }
                    if (total != null && total > 0) {
                        val fraction = (state.fetchedBooks.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        NostosProgressBar(progress = fraction, modifier = progressModifier)
                    } else {
                        NostosProgressBar(modifier = progressModifier)
                    }
                }

                if (largeText) {
                    Spacer(Modifier.height(NostosSpacing.xScreen))
                } else {
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.height(NostosSpacing.xLarge))
                }
                NostosButton(
                    text = stringResource(R.string.action_go_home),
                    onClick = onGoHome,
                    style = if (state.done) NostosButtonStyle.Primary else NostosButtonStyle.Outline,
                )
            }
        }
    }
}
