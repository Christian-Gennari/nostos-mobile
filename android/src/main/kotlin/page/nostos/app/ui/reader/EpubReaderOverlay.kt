package page.nostos.app.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.reader.epub.EpubCfiBridge
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.ReaderSheet
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import kotlin.math.roundToInt

/**
 * All Compose chrome for the EPUB reader. The WebView lives underneath in the
 * host Activity; this overlay only draws the quiet top bar, footer, selection
 * bar, sheets and popovers.
 */
@Composable
fun EpubReaderOverlay(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
    modifier: Modifier = Modifier,
) {
    val modal =
        state.sheet != ReaderSheet.None ||
            state.selection != null ||
            state.noteDraft != null ||
            state.annotationEditor != null ||
            state.footnoteText != null ||
            state.imageInspect != null ||
            state.passageDraft != null
    BackHandler(enabled = modal) { actions.onBack() }
    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.error -> {
                ReaderErrorOverlay(onBack = actions.onBack)
            }

            state.loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().background(NostosTheme.colors.background),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.book_loading),
                        style = MaterialTheme.typography.bodyLarge,
                        color = NostosTheme.colors.muted,
                    )
                }
            }

            state.imageInspect != null -> {
                ImageInspectorOverlay(
                    image = state.imageInspect,
                    actions = actions,
                )
            }

            state.footnoteText != null -> {
                FootnoteOverlay(
                    text = state.footnoteText,
                    actions = actions,
                )
            }

            state.annotationEditor != null -> {
                AnnotationEditorSheet(state = state, actions = actions)
            }

            state.noteDraft != null -> {
                NoteDraftSheet(state = state, actions = actions)
            }

            state.passageDraft != null -> {
                PassageDraftSheet(
                    draft = state.passageDraft,
                    topics = state.topics,
                    penColour = state.selectionPen.wireName,
                    onTitleChange = actions.onPassageTitleChange,
                    onNoteChange = actions.onPassageNoteChange,
                    onToggleTopic = actions.onPassageToggleTopic,
                    onSave = actions.onPassageSave,
                    onDismiss = actions.onPassageDismiss,
                )
            }

            state.selection != null -> {
                SelectionBarOverlay(state = state, actions = actions)
            }

            state.sheet != ReaderSheet.None -> {
                when (state.sheet) {
                    ReaderSheet.Toc -> TocSheet(state, actions)
                    ReaderSheet.Search -> SearchSheet(state, actions)
                    ReaderSheet.Notes -> NotesSheet(state, actions)
                    ReaderSheet.Text -> TextSettingsSheet(state, actions)
                    ReaderSheet.None -> Unit
                }
            }

            else -> {
                val showChrome = state.chromeVisible
                if (showChrome || state.remotePercent != null) {
                    Column(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth(),
                    ) {
                        if (showChrome) {
                            ReaderTopBar(
                                title = state.bookTitle,
                                onBack = actions.onBack,
                                onSearch = { actions.onOpenSheet(ReaderSheet.Search) },
                            )
                        }
                        if (state.remotePercent != null) {
                            RemoteOfferBanner(
                                percent = state.remotePercent,
                                applyStatusBarPadding = !showChrome,
                                onJump = actions.onRemoteJump,
                                onDismiss = actions.onRemoteDismiss,
                            )
                        }
                    }
                }
                if (showChrome) {
                    ReaderFooter(
                        state = state,
                        actions = actions,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        state.passageMark?.let { mark ->
            val showPill =
                state.repin == null &&
                    state.passageDraft == null &&
                    state.selection == null &&
                    state.noteDraft == null &&
                    state.annotationEditor == null &&
                    state.imageInspect == null &&
                    state.footnoteText == null &&
                    state.sheet == ReaderSheet.None &&
                    !state.error &&
                    !state.loading
            if (showPill) {
                PassageMarkPill(
                    mark = mark,
                    onGoToMark = actions.onPassageGoToMark,
                    onCancel = actions.onPassageCancel,
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(
                                top = if (state.chromeVisible) NostosSizes.topBarHeight else NostosSpacing.small,
                                start = NostosSpacing.medium,
                                end = NostosSpacing.medium,
                            ),
                )
            }
        }
        state.repin?.let { repin ->
            val showRepin =
                state.passageDraft == null &&
                    state.selection == null &&
                    state.noteDraft == null &&
                    state.annotationEditor == null &&
                    state.imageInspect == null &&
                    state.footnoteText == null &&
                    state.sheet == ReaderSheet.None &&
                    !state.error &&
                    !state.loading
            if (showRepin) {
                RepinPill(
                    repin = repin,
                    hint = stringResource(R.string.reader_repin_hint_epub),
                    onCancel = actions.onRepinCancel,
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(
                                top = if (state.chromeVisible) NostosSizes.topBarHeight else NostosSpacing.small,
                                start = NostosSpacing.medium,
                                end = NostosSpacing.medium,
                            ),
                )
            }
        }
    }
}

@Composable
private fun ReaderErrorOverlay(onBack: () -> Unit) {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().background(colors.background).statusBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = NostosSpacing.medium)) {
            BackButton(onClick = onBack)
            HelpNotice(
                title = stringResource(R.string.reader_open_failed_title),
                body = stringResource(R.string.reader_open_failed_body),
                modifier = Modifier.padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.screen),
                danger = true,
            )
        }
    }
}

@Composable
private fun ReaderTopBar(
    title: String,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.background)
                .statusBarsPadding(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = ReaderSizes.topBarHeight)
                    .padding(horizontal = NostosSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClick = onBack)
            Text(
                text = title,
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = NostosSpacing.small)
                        .semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = stringResource(R.string.reader_search),
                onClick = onSearch,
                tint = colors.text,
            )
        }
        LineDivider()
    }
}

@Composable
private fun RemoteOfferBanner(
    percent: Double,
    applyStatusBarPadding: Boolean,
    onJump: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .padding(start = NostosSpacing.screen, end = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.reader_remote_ahead, percent.roundToInt().coerceIn(0, 100)),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            NostosTextAction(
                text = stringResource(R.string.reader_remote_jump),
                onClick = onJump,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.reader_remote_dismiss),
                onClick = onDismiss,
                tint = colors.muted,
            )
        }
        LineDivider()
    }
}

@Composable
private fun ReaderFooter(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val percent = state.percent.coerceIn(0.0, 100.0)
    val progressDesc = stringResource(R.string.reader_progress_description)
    val currentHref = EpubCfiBridge.normalizeHref(state.currentHref)
    val chapter =
        state.toc
            .firstOrNull { entry ->
                currentHref.isNotEmpty() && EpubCfiBridge.normalizeHref(entry.href) == currentHref
            }?.title
            ?.takeIf { it.isNotBlank() && it != state.bookTitle }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .navigationBarsPadding(),
    ) {
        LineDivider()
        Column(modifier = Modifier.padding(horizontal = NostosSpacing.screen)) {
            NostosProgressBar(
                progress = (percent / 100.0).toFloat().coerceIn(0f, 1f),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = NostosSpacing.medium, bottom = NostosSpacing.small)
                        .semantics { contentDescription = progressDesc },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (chapter != null) {
                    Text(
                        text = chapter,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Text(
                    text = stringResource(R.string.reader_percent, percent.roundToInt().coerceIn(0, 100)),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_list),
                    label = stringResource(R.string.reader_chrome_contents),
                    onClick = { actions.onOpenSheet(ReaderSheet.Toc) },
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_notebook),
                    label = stringResource(R.string.reader_chrome_notes),
                    onClick = { actions.onOpenSheet(ReaderSheet.Notes) },
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_sparkle_filled),
                    label = stringResource(R.string.reader_chrome_ask),
                    onClick = actions.onAskNostos,
                    accent = true,
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_text_aa),
                    label = stringResource(R.string.reader_chrome_text),
                    onClick = { actions.onOpenSheet(ReaderSheet.Text) },
                    modifier = Modifier.weight(1f),
                )
                state.audioEditionId?.let { audioId ->
                    ReaderIconAction(
                        painter = painterResource(R.drawable.ic_headphones),
                        label = stringResource(R.string.reader_chrome_listen),
                        onClick = { actions.onSwitchToAudio(audioId) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
