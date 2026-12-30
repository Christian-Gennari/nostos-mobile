package page.nostos.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** The compact player bar above the bottom navigation while a book is loaded. */
@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bookId = state.bookId
    if (bookId == null || !state.loaded) return
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.player_mini_open)
    val progress =
        if (state.durationSeconds > 0.0) {
            (state.positionSeconds / state.durationSeconds).coerceIn(0.0, 1.0).toFloat()
        } else {
            0f
        }
    val chapter =
        state.chapters
            .getOrNull(state.currentChapterIndex)
            ?.title
            ?.takeIf { it.isNotBlank() }
            ?: state.author
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface),
    ) {
        LineDivider()
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = NostosSpacing.medium, end = NostosSpacing.small)
                    .padding(vertical = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .clickable(
                            onClickLabel = openLabel,
                            role = Role.Button,
                            onClick = onOpen,
                        ).semantics(mergeDescendants = true) {
                            role = Role.Button
                        },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCover(
                    bookId = bookId,
                    coverVersion = state.coverVersion,
                    title = state.title,
                    author = state.author,
                    modifier = Modifier.width(NostosSizes.rowCoverWidth),
                    contentDescription = null,
                )
                Spacer(Modifier.width(NostosSpacing.medium))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!chapter.isNullOrBlank()) {
                        Text(
                            text = chapter,
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            NostosIconButton(
                painter = painterResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                onClick = onTogglePlay,
                stateDescription =
                    stringResource(
                        if (state.isPlaying) R.string.player_state_playing else R.string.player_state_paused,
                    ),
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.player_mini_close),
                onClick = onClose,
            )
        }
        NostosProgressBar(progress = progress)
    }
}
