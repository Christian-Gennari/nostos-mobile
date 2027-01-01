package page.nostos.app.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import page.nostos.app.R
import page.nostos.app.data.ImageDecode
import page.nostos.app.ui.assistant.formatVoiceElapsed
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.PageWord

/** What the reader can do while a photographed page becomes a quote. */
@Immutable
class PageCaptureActions(
    val onWordsChange: (String) -> Unit = {},
    val onStartVoice: () -> Unit = {},
    val onStopVoice: () -> Unit = {},
    val onCancelVoice: () -> Unit = {},
    val onVoiceDenied: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onSelectByHand: () -> Unit = {},
    val onSayInstead: () -> Unit = {},
    val onAllowPhotos: () -> Unit = {},
    val onQuoteChange: (String) -> Unit = {},
    val onChecked: () -> Unit = {},
)

/** What the page itself and marking on it need. */
@Immutable
internal class PhotoCaptureActions(
    val onClose: () -> Unit,
    val onPhoto: (Bitmap) -> Unit,
    val onPhotoFailed: () -> Unit,
    val onNextPhoto: () -> Unit,
    val onTapWord: (Int) -> Unit,
    val onMarkWords: (Int, Int) -> Unit,
    val onQuoteChange: (String) -> Unit,
    val onNoteChange: (String) -> Unit,
    val onPageChange: (String) -> Unit,
    val onChooseBook: () -> Unit,
    val onSaveMarked: () -> Unit,
    val page: PageCaptureActions,
)

/** Where a capture is. The photo stays in view through all of it. */
private enum class PhotoStep { Aim, Say, Find, Mark, Kept }

private fun CaptureUiState.step(): PhotoStep =
    when {
        kept != null -> PhotoStep.Kept
        photo == null -> PhotoStep.Aim
        pageCapture?.working == true -> PhotoStep.Find
        pageCapture?.shown == true -> PhotoStep.Say
        else -> PhotoStep.Mark
    }

/**
 * One page, from the camera to a saved quote. The page is always on top, and
 * the shutter, the microphone and Save are one round button in one place, so a
 * thumb that stays where it is can do the whole of it.
 */
@Composable
internal fun PhotoCapture(
    state: CaptureUiState,
    actions: PhotoCaptureActions,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val step = state.step()
    val camera = rememberPageCamera()
    var sourceOpen by rememberSaveable { mutableStateOf(false) }
    var writing by rememberSaveable(state.photo == null) { mutableStateOf(false) }
    val chooseSource = { if (state.photoBookId == null) actions.onChooseBook() else sourceOpen = true }
    LaunchedEffect(state.pageCapture?.bookMissing) {
        if (state.pageCapture?.bookMissing == true) actions.onChooseBook()
    }

    val page: @Composable (Modifier) -> Unit = { pageModifier ->
        Box(pageModifier.background(colors.surfaceAlt)) {
            val photo = state.photo
            if (photo == null) {
                PageCameraView(camera, Modifier.fillMaxSize())
            } else {
                PagePhoto(
                    photo = photo,
                    words = state.pageWords,
                    marked = state.marked,
                    modifier = Modifier.fillMaxSize(),
                    drawMark = step == PhotoStep.Kept,
                    onTapWord = actions.onTapWord.takeIf { step == PhotoStep.Mark && state.pageWords.any(PageWord::placed) },
                    onMarkWords = actions.onMarkWords,
                )
            }
        }
    }
    val panel: @Composable () -> Unit = {
        when (step) {
            PhotoStep.Aim -> AimPanel(state, camera, actions)
            PhotoStep.Say -> SayPanel(state.pageCapture ?: PageCaptureState(), writing, { writing = it }, actions)
            PhotoStep.Find -> FindPanel(state.pageCapture?.words.orEmpty())
            PhotoStep.Mark -> MarkPanel(state, actions)
            PhotoStep.Kept -> KeptPanel(state, actions)
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(colors.background).imePadding()) {
        val beside = maxWidth > maxHeight && maxWidth >= NostosSizes.pagePanelWidth * 1.5f
        if (beside) {
            Row(Modifier.fillMaxSize()) {
                page(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.width(NostosSizes.pagePanelWidth).fillMaxHeight()) {
                    PhotoTopBar(state, actions.onClose, chooseSource)
                    Panel(Modifier.weight(1f), panel)
                }
            }
        } else {
            val panelMax = maxHeight * NostosSizes.PAGE_PANEL_MAX_PART
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                PhotoTopBar(state, actions.onClose, chooseSource)
                page(Modifier.weight(1f).fillMaxWidth())
                Panel(Modifier.widthIn(max = NostosSizes.contentMaxWidth).heightIn(max = panelMax), panel)
            }
        }
    }
    if (sourceOpen) {
        SourceSheet(
            state = state,
            onPageChange = actions.onPageChange,
            onChooseBook = {
                sourceOpen = false
                actions.onChooseBook()
            },
            onDismiss = { sourceOpen = false },
        )
    }
}

@Composable
private fun Panel(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = NostosSpacing.screen)
                .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.large),
    ) { content() }
}

/** Close, and the book and page this comes from, which a tap changes. */
@Composable
private fun PhotoTopBar(
    state: CaptureUiState,
    onClose: () -> Unit,
    onChooseSource: () -> Unit,
) {
    val colors = NostosTheme.colors
    val title = selectedBookTitle(state.books, state.photoBookId)
    val kept = state.kept != null
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.topBarHeight).padding(horizontal = NostosSpacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.share_close),
            onClick = onClose,
            modifier = Modifier.testTag("photo-close"),
        )
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = NostosSizes.touchTarget)
                    .clip(RoundedCornerShape(NostosSizes.corner))
                    .clickable(enabled = !kept, role = Role.Button, onClick = onChooseSource)
                    .padding(horizontal = NostosSpacing.small)
                    .testTag("photo-source"),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    when {
                        title == null -> stringResource(R.string.page_capture_choose_book)
                        state.photoPage.isBlank() -> title
                        else -> stringResource(R.string.page_capture_source_page, title, state.photoPage)
                    },
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!kept) {
                Icon(
                    painter = painterResource(R.drawable.ic_caret_down),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconTiny),
                    tint = colors.muted,
                )
            }
        }
        // As wide as the close button, so the title stands in the middle.
        Spacer(Modifier.width(NostosSizes.touchTarget))
    }
}

@Composable
private fun PanelTitle(
    text: String,
    hint: String? = null,
) {
    Text(
        text = text,
        modifier =
            Modifier.fillMaxWidth().semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        style = MaterialTheme.typography.headlineSmall,
        color = NostosTheme.colors.text,
        textAlign = TextAlign.Center,
    )
    if (hint != null) PanelHint(hint)
}

@Composable
private fun PanelHint(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
        style = MaterialTheme.typography.bodyLarge,
        color = NostosTheme.colors.muted,
        textAlign = TextAlign.Center,
    )
}

/** The round button, and at most one quiet choice on each side of it. */
@Composable
private fun ThumbRow(
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
    button: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { start() }
        button()
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { end() }
    }
}

@Composable
private fun ThumbButton(
    icon: Painter?,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ringed: Boolean = false,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    Box(
        modifier =
            modifier
                .size(NostosSizes.pageThumbButton)
                .alpha(if (enabled) 1f else 0.5f)
                .then(
                    if (ringed) {
                        Modifier
                            .border(NostosSizes.pageThumbRing, colors.primary, CircleShape)
                            .padding(NostosSizes.pageThumbRing + NostosSizes.pageThumbRingGap)
                    } else {
                        Modifier
                    },
                ).clip(CircleShape)
                .background(colors.primary)
                .clickable(enabled = enabled, role = Role.Button) {
                    haptics.confirmAction()
                    onClick()
                }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(NostosSizes.pageThumbIcon), tint = colors.onPrimary)
        }
    }
}

@Composable
private fun SideAction(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    on: Boolean = false,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(NostosSizes.corner))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .heightIn(min = NostosSizes.touchTarget)
                .widthIn(min = NostosSizes.touchTarget)
                .alpha(if (enabled) 1f else 0.5f)
                .padding(NostosSpacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconMedium),
            tint = if (on) colors.accent else colors.text,
        )
        Text(
            label,
            style = NostosType.detailMuted,
            color = if (on) colors.accent else colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

// Aim

@Composable
private fun AimPanel(
    state: CaptureUiState,
    camera: PageCamera,
    actions: PhotoCaptureActions,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val photo = withContext(Dispatchers.IO) { runCatching { ImageDecode.decode(context, uri) }.getOrNull() }
                if (photo == null) actions.onPhotoFailed() else actions.onPhoto(photo)
            }
        }
    PanelTitle(
        stringResource(R.string.page_capture_aim),
        if (state.photoError) stringResource(R.string.page_capture_photo_failed) else null,
    )
    ThumbRow(
        start = {
            SideAction(
                icon = painterResource(R.drawable.ic_image),
                label = stringResource(R.string.page_capture_gallery),
                onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.testTag("photo-gallery"),
            )
        },
        end = {
            if (camera.hasLight) {
                SideAction(
                    icon = painterResource(R.drawable.ic_flashlight),
                    label = stringResource(R.string.page_capture_light),
                    onClick = camera::toggleLight,
                    on = camera.lightOn,
                )
            }
        },
    ) {
        ThumbButton(
            icon = null,
            label = stringResource(R.string.page_capture_shutter),
            onClick = { camera.take(actions.onPhoto, actions.onPhotoFailed) },
            modifier = Modifier.testTag("photo-shutter"),
            enabled = camera.ready && !camera.taking,
            ringed = true,
        )
    }
}

// Say what to keep

@Composable
private fun SayPanel(
    capture: PageCaptureState,
    writing: Boolean,
    onWritingChange: (Boolean) -> Unit,
    actions: PhotoCaptureActions,
) {
    val page = actions.page
    val speak = rememberSpeak(page)
    when {
        capture.voice == PageCaptureVoice.Transcribing -> {
            PanelTitle(stringResource(R.string.ask_voice_transcribing))
            NostosProgressBar(modifier = Modifier.padding(vertical = NostosSpacing.screen))
            return
        }

        capture.voice == PageCaptureVoice.Recording -> {
            PanelTitle(
                stringResource(R.string.page_capture_listening, formatVoiceElapsed(capture.voiceSeconds)),
                stringResource(R.string.page_capture_ask_hint),
            )
            PrivacyNote(capture)
            ThumbRow(
                start = {
                    SideAction(
                        painterResource(R.drawable.ic_trash),
                        stringResource(R.string.page_capture_discard),
                        page.onCancelVoice,
                    )
                },
                end = {
                    SideAction(
                        painterResource(R.drawable.ic_pencil_simple),
                        stringResource(R.string.page_capture_edit),
                        page.onStopVoice,
                    )
                },
            ) {
                ThumbButton(
                    icon = painterResource(R.drawable.ic_check),
                    label = stringResource(R.string.page_capture_save),
                    onClick = page.onSave,
                    modifier = Modifier.testTag("page-capture-save"),
                    ringed = true,
                )
            }
            return
        }

        capture.photoCouldHelp && capture.problem != null -> {
            PanelTitle(stringResource(problemText(capture.problem)), stringResource(R.string.page_capture_photo_offer))
            NostosButton(
                text = stringResource(R.string.page_capture_allow_photo),
                onClick = page.onAllowPhotos,
                modifier = Modifier.padding(top = NostosSpacing.large),
            )
            NostosButton(
                text = stringResource(R.string.page_capture_mark_instead),
                onClick = page.onSelectByHand,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosButtonStyle.Quiet,
            )
            return
        }
    }

    val typing = writing || capture.words.isNotBlank() || !capture.voiceAvailable
    PanelTitle(
        stringResource(capture.problem?.let(::problemText) ?: R.string.page_capture_words_label),
        stringResource(if (typing) R.string.page_capture_ask_hint_typing else R.string.page_capture_ask_hint)
            .takeIf { capture.problem == null },
    )
    capture.voiceError?.let { PanelError(voiceErrorText(it)) }
    if (capture.bookMissing) PanelError(R.string.page_capture_book_required)
    if (typing) {
        NostosMultilineField(
            value = capture.words,
            onValueChange = page.onWordsChange,
            modifier = Modifier.padding(top = NostosSpacing.large).testTag("page-capture-words"),
            label = null,
            placeholder = stringResource(R.string.page_capture_words_hint),
            maxLines = 5,
        )
        PrivacyNote(capture)
        ThumbRow(
            start = {
                if (capture.voiceAvailable) {
                    SideAction(painterResource(R.drawable.ic_microphone), stringResource(R.string.page_capture_speak), speak)
                }
            },
            end = { MarkAction(page) },
        ) {
            ThumbButton(
                icon = painterResource(R.drawable.ic_check),
                label = stringResource(R.string.page_capture_save),
                onClick = page.onSave,
                enabled = capture.canSave,
                modifier = Modifier.testTag("page-capture-save"),
            )
        }
    } else {
        PrivacyNote(capture)
        ThumbRow(
            start = {
                SideAction(
                    painterResource(R.drawable.ic_pencil_simple),
                    stringResource(R.string.page_capture_write),
                    { onWritingChange(true) },
                    Modifier.testTag("page-capture-write"),
                )
            },
            end = { MarkAction(page) },
        ) {
            ThumbButton(
                icon = painterResource(R.drawable.ic_microphone),
                label = stringResource(R.string.page_capture_speak),
                onClick = speak,
                modifier = Modifier.testTag("page-capture-speak"),
            )
        }
    }
}

/** Where the words and the photo go. It stands over the round button, which so keeps its place. */
@Composable
private fun PrivacyNote(capture: PageCaptureState) {
    Text(
        text =
            stringResource(
                if (capture.photosAllowed) R.string.page_capture_privacy_photo else R.string.page_capture_privacy,
            ),
        modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small),
        style = MaterialTheme.typography.bodyMedium,
        color = NostosTheme.colors.lightText,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun MarkAction(page: PageCaptureActions) =
    SideAction(
        painterResource(R.drawable.ic_highlighter),
        stringResource(R.string.page_capture_by_hand),
        page.onSelectByHand,
        Modifier.testTag("page-capture-mark"),
    )

/** Starts listening, and asks for the microphone the first time. */
@Composable
private fun rememberSpeak(page: PageCaptureActions): () -> Unit {
    val context = LocalContext.current
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) page.onStartVoice() else page.onVoiceDenied()
        }
    return {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) page.onStartVoice() else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
}

@Composable
private fun FindPanel(words: String) {
    PanelTitle(stringResource(R.string.page_capture_working), stringResource(R.string.page_capture_working_hint))
    NostosProgressBar(modifier = Modifier.padding(vertical = NostosSpacing.screen))
    Text(
        text = words,
        modifier = Modifier.fillMaxWidth().padding(bottom = NostosSpacing.small),
        style = MaterialTheme.typography.bodyLarge,
        color = NostosTheme.colors.muted,
        textAlign = TextAlign.Center,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
    )
}

// Mark it on the page

@Composable
private fun MarkPanel(
    state: CaptureUiState,
    actions: PhotoCaptureActions,
) {
    if (state.photoBusy) {
        PanelTitle(stringResource(R.string.capture_photo_reading))
        NostosProgressBar(modifier = Modifier.padding(vertical = NostosSpacing.screen))
        return
    }
    val canTap = state.pageWords.any(PageWord::placed)
    val sayInstead = actions.page.onSayInstead.takeIf { state.pageCapture?.byHand == true }
    if (canTap && state.marked == null && state.ocrQuoteText.isBlank()) {
        PanelTitle(stringResource(R.string.page_capture_mark_title), stringResource(R.string.page_capture_mark_hint))
        Row(Modifier.fillMaxWidth().padding(top = NostosSpacing.medium), horizontalArrangement = Arrangement.Center) {
            if (sayInstead != null) NostosTextAction(stringResource(R.string.page_capture_say_instead), sayInstead)
            NostosTextAction(stringResource(R.string.page_capture_retake), actions.onNextPhoto)
        }
        return
    }
    if (!canTap) {
        PanelTitle(
            stringResource(R.string.page_capture_mark_unread),
            stringResource(R.string.capture_photo_error).takeIf { state.photoError },
        )
        NostosMultilineField(
            value = state.ocrQuoteText,
            onValueChange = actions.onQuoteChange,
            modifier = Modifier.padding(top = NostosSpacing.medium).testTag("photo-quote"),
            label = stringResource(R.string.capture_quote_label),
            isError = state.photoQuoteMissing,
            maxLines = 8,
        )
    } else {
        QuoteText(
            quote = state.ocrQuoteText,
            onQuoteChange = actions.onQuoteChange,
            modifier = Modifier.testTag("photo-quote"),
        )
    }
    if (state.photoQuoteMissing) PanelError(R.string.capture_quote_required)
    NostosMultilineField(
        value = state.photoNote,
        onValueChange = actions.onNoteChange,
        modifier = Modifier.padding(top = NostosSpacing.large).testTag("photo-note"),
        label = null,
        placeholder = stringResource(R.string.page_capture_thought_hint),
        maxLines = 4,
        minHeight = NostosSizes.fieldHeight,
    )
    TopicAutocompleteChips(text = state.photoNote, topics = state.topics, onTextChange = actions.onNoteChange)
    if (state.photoPageError) PanelError(R.string.capture_page_error)
    if (state.photoSaveError) PanelError(R.string.capture_save_failed)
    NostosButton(
        text = stringResource(R.string.capture_save_quote),
        onClick = actions.onSaveMarked,
        enabled = !state.photoSaving,
        modifier = Modifier.padding(top = NostosSpacing.medium).testTag("photo-save"),
    )
    if (!canTap) {
        NostosButton(
            text = stringResource(R.string.page_capture_retake),
            onClick = actions.onNextPhoto,
            style = NostosButtonStyle.Quiet,
        )
    }
}

// Kept

@Composable
private fun KeptPanel(
    state: CaptureUiState,
    actions: PhotoCaptureActions,
) {
    val kept = state.kept ?: return
    val check = state.pageCapture?.check
    PanelTitle(
        stringResource(R.string.page_capture_kept),
        stringResource(R.string.page_capture_check_hint).takeIf { check != null },
    )
    Spacer(Modifier.height(NostosSpacing.large))
    QuoteText(
        quote = check?.quote ?: kept.quote,
        onQuoteChange = actions.page.onQuoteChange.takeIf { check != null },
        modifier = Modifier.testTag("page-capture-quote"),
    )
    if (check?.failed == true) PanelError(R.string.page_capture_correction_failed)
    if (kept.note.isNotBlank()) {
        Text(
            text = kept.note,
            modifier = Modifier.padding(top = NostosSpacing.medium),
            style = MaterialTheme.typography.bodyLarge,
            color = NostosTheme.colors.muted,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val changed = check != null && check.quote.trim() != check.savedQuote.trim()
    NostosButton(
        text =
            stringResource(
                when {
                    check == null -> R.string.page_capture_done
                    changed -> R.string.page_capture_save_changes
                    else -> R.string.page_capture_looks_right
                },
            ),
        onClick = {
            if (check != null) actions.page.onChecked()
            if (!changed) actions.onClose()
        },
        enabled = check == null || check.quote.isNotBlank(),
        modifier = Modifier.padding(top = NostosSpacing.xLarge).testTag("page-capture-done"),
    )
    NostosButton(
        text = stringResource(R.string.page_capture_next),
        onClick = actions.onNextPhoto,
        style = NostosButtonStyle.Quiet,
        modifier = Modifier.testTag("page-capture-next"),
    )
}

/** A quote beside its pen rail, as the notes show it. Editable where a misread word can be put right. */
@Composable
private fun QuoteText(
    quote: String,
    onQuoteChange: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val pen = colors.pens.sage
    val label = stringResource(R.string.capture_quote_label)
    val style = MaterialTheme.typography.titleLarge.copy(color = colors.text)
    val frame =
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(pen, size = Size(NostosSizes.quoteRailWidth.toPx(), size.height)) }
            .padding(
                start = NostosSizes.quoteRailPaddingStart,
                top = NostosSizes.quoteRailPaddingVertical,
                bottom = NostosSizes.quoteRailPaddingVertical,
            ).heightIn(max = NostosSizes.pageQuoteMaxHeight * LocalDensity.current.fontScale.coerceAtLeast(1f))
    if (onQuoteChange == null) {
        Text(quote, frame.verticalScroll(rememberScrollState()), style = style)
    } else {
        BasicTextField(
            value = quote,
            onValueChange = onQuoteChange,
            modifier = frame.heightIn(min = NostosSizes.touchTarget).semantics { contentDescription = label },
            textStyle = style,
            cursorBrush = SolidColor(colors.primary),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceSheet(
    state: CaptureUiState,
    onPageChange: (String) -> Unit,
    onChooseBook: () -> Unit,
    onDismiss: () -> Unit,
) {
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = NostosSpacing.screen)
                .padding(bottom = NostosSpacing.xLarge),
        ) {
            Text(
                text = stringResource(R.string.page_capture_source),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = NostosTheme.colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            BookSelectionRow(
                label = stringResource(R.string.capture_book_label),
                selectedTitle = selectedBookTitle(state.books, state.photoBookId),
                onChooseBook = onChooseBook,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosTextField(
                value = state.photoPage,
                onValueChange = { value -> onPageChange(value.filter { it.isDigit() }) },
                label = stringResource(R.string.capture_page_label),
                isError = state.photoPageError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.testTag("photo-page"),
            )
            NostosButton(
                text = stringResource(R.string.page_capture_done),
                onClick = onDismiss,
                modifier = Modifier.padding(top = NostosSpacing.large),
            )
        }
    }
}

@Composable
private fun PanelError(text: Int) {
    Text(
        text = stringResource(text),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = NostosSpacing.small)
                .semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = NostosTheme.colors.error,
        textAlign = TextAlign.Center,
    )
}

private fun voiceErrorText(error: PageCaptureVoiceError): Int =
    when (error) {
        PageCaptureVoiceError.Permission -> R.string.ask_voice_permission_denied
        PageCaptureVoiceError.Recorder -> R.string.ask_voice_recorder_failed
        PageCaptureVoiceError.Failed -> R.string.ask_voice_failed
    }

private fun problemText(problem: PageCaptureProblem): Int =
    when (problem) {
        PageCaptureProblem.NoText -> R.string.page_capture_no_text
        PageCaptureProblem.OtherTranslation -> R.string.page_capture_other_translation
        PageCaptureProblem.NoEbook -> R.string.page_capture_no_ebook
        PageCaptureProblem.EbookNotReady -> R.string.page_capture_ebook_not_ready
        PageCaptureProblem.Unclear -> R.string.page_capture_unclear
        PageCaptureProblem.PhotoUnreadable -> R.string.page_capture_photo_unreadable
        PageCaptureProblem.Failed -> R.string.page_capture_failed
    }
