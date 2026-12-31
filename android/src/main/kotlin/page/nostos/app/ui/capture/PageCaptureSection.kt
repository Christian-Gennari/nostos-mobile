package page.nostos.app.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.ContextCompat
import page.nostos.app.R
import page.nostos.app.ui.assistant.formatVoiceElapsed
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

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
    val onAllowPhotos: () -> Unit = {},
    val onQuoteChange: (String) -> Unit = {},
    val onChecked: () -> Unit = {},
)

/** Say what to keep; Nostos finds it on the page. Asks first, reads meanwhile. */
@Composable
internal fun PageCaptureSection(
    state: CaptureUiState,
    capture: PageCaptureState,
    actions: PageCaptureActions,
    onChooseBook: () -> Unit,
    onPageChange: (String) -> Unit,
    onClearPhoto: () -> Unit,
) {
    Spacer(Modifier.height(NostosSpacing.large))
    when {
        capture.check != null -> CheckQuote(capture.check, actions)
        capture.working -> Working(capture.words)
        else -> AskWhatToKeep(state, capture, actions, onChooseBook, onPageChange, onClearPhoto)
    }
}

@Composable
private fun Working(words: String) {
    val colors = NostosTheme.colors
    Text(
        text = stringResource(R.string.page_capture_working),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleMedium,
        color = colors.text,
    )
    Text(
        text = stringResource(R.string.page_capture_working_hint),
        modifier = Modifier.padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.large),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.muted,
    )
    NostosProgressBar()
    Text(
        text = words,
        modifier = Modifier.padding(top = NostosSpacing.large),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.text,
    )
}

@Composable
private fun AskWhatToKeep(
    state: CaptureUiState,
    capture: PageCaptureState,
    actions: PageCaptureActions,
    onChooseBook: () -> Unit,
    onPageChange: (String) -> Unit,
    onClearPhoto: () -> Unit,
) {
    val colors = NostosTheme.colors
    capture.problem?.let { problem ->
        HelpNotice(
            title = stringResource(problemText(problem)),
            body = if (capture.photoCouldHelp) stringResource(R.string.page_capture_photo_offer) else null,
        ) {
            if (capture.photoCouldHelp) {
                NostosButton(
                    text = stringResource(R.string.page_capture_allow_photo),
                    onClick = actions.onAllowPhotos,
                    style = NostosButtonStyle.Outline,
                )
            }
            NostosTextAction(
                text = stringResource(R.string.page_capture_by_hand),
                onClick = actions.onSelectByHand,
            )
        }
        Spacer(Modifier.height(NostosSpacing.large))
    }
    NostosMultilineField(
        value = capture.words,
        onValueChange = actions.onWordsChange,
        label = stringResource(R.string.page_capture_words_label),
        placeholder = stringResource(R.string.page_capture_words_hint),
        modifier = Modifier.testTag("page-capture-words"),
    )
    if (capture.voiceAvailable) {
        Spacer(Modifier.height(NostosSpacing.small))
        Voice(capture, actions)
    }
    capture.voiceError?.let { error ->
        FieldError(
            when (error) {
                PageCaptureVoiceError.Permission -> R.string.ask_voice_permission_denied
                PageCaptureVoiceError.Recorder -> R.string.ask_voice_recorder_failed
                PageCaptureVoiceError.Failed -> R.string.ask_voice_failed
            },
        )
    }
    Spacer(Modifier.height(NostosSpacing.medium))
    BookSelectionRow(
        label = stringResource(R.string.capture_book_label),
        selectedTitle =
            selectedBookTitle(state.books, state.photoBookId)
                ?: stringResource(R.string.page_capture_choose_book),
        onChooseBook = onChooseBook,
    )
    if (capture.bookMissing) FieldError(R.string.page_capture_book_required)
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosTextField(
        value = state.photoPage,
        onValueChange = { value -> onPageChange(value.filter { it.isDigit() }) },
        label = stringResource(R.string.capture_page_label),
        isError = state.photoPageError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    if (state.photoPageError) FieldError(R.string.capture_page_error)
    Spacer(Modifier.height(NostosSpacing.xLarge))
    NostosButton(
        text = stringResource(R.string.capture_save_quote),
        onClick = actions.onSave,
        enabled = capture.canSave,
        modifier = Modifier.testTag("page-capture-save"),
    )
    Text(
        text =
            stringResource(
                if (capture.photosAllowed) R.string.page_capture_privacy_photo else R.string.page_capture_privacy,
            ),
        modifier = Modifier.padding(top = NostosSpacing.medium, bottom = NostosSpacing.small),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.muted,
    )
    if (capture.problem == null) {
        NostosTextAction(
            text = stringResource(R.string.page_capture_by_hand),
            onClick = actions.onSelectByHand,
        )
    }
    NostosTextAction(
        text = stringResource(R.string.capture_clear_photo),
        onClick = onClearPhoto,
    )
}

@Composable
private fun Voice(
    capture: PageCaptureState,
    actions: PageCaptureActions,
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    val askForMicrophone =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) actions.onStartVoice() else actions.onVoiceDenied()
        }
    when (capture.voice) {
        PageCaptureVoice.Idle -> {
            NostosButton(
                text = stringResource(R.string.page_capture_speak),
                onClick = {
                    val granted =
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                    if (granted) actions.onStartVoice() else askForMicrophone.launch(Manifest.permission.RECORD_AUDIO)
                },
                style = NostosButtonStyle.Outline,
                leadingIcon = painterResource(R.drawable.ic_microphone),
                modifier = Modifier.testTag("page-capture-speak"),
            )
        }

        PageCaptureVoice.Recording -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.page_capture_listening, formatVoiceElapsed(capture.voiceSeconds)),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_stop),
                    contentDescription = stringResource(R.string.ask_voice_stop),
                    onClick = actions.onStopVoice,
                    tint = colors.error,
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.ask_voice_cancel),
                    onClick = actions.onCancelVoice,
                    tint = colors.muted,
                )
            }
        }

        PageCaptureVoice.Transcribing -> {
            Text(
                text = stringResource(R.string.ask_voice_transcribing),
                modifier =
                    Modifier
                        .padding(vertical = NostosSpacing.medium)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
    }
}

/** The quote is what a model read in the photo, so it is compared once with the page. */
@Composable
private fun CheckQuote(
    check: PageCaptureCheck,
    actions: PageCaptureActions,
) {
    val colors = NostosTheme.colors
    Text(
        text = stringResource(R.string.page_capture_check_hint),
        modifier = Modifier.padding(bottom = NostosSpacing.medium),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.muted,
    )
    NostosMultilineField(
        value = check.quote,
        onValueChange = actions.onQuoteChange,
        label = stringResource(R.string.capture_quote_label),
        modifier = Modifier.testTag("page-capture-quote"),
    )
    if (check.failed) FieldError(R.string.page_capture_correction_failed)
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosButton(
        text =
            stringResource(
                if (check.quote.trim() == check.savedQuote.trim()) {
                    R.string.page_capture_looks_right
                } else {
                    R.string.page_capture_save_changes
                },
            ),
        onClick = actions.onChecked,
        enabled = check.quote.isNotBlank(),
        modifier = Modifier.testTag("page-capture-checked"),
    )
    Spacer(Modifier.height(NostosSpacing.large))
    Image(
        bitmap = check.photo.asImageBitmap(),
        contentDescription = stringResource(R.string.page_capture_photo_description),
        modifier = Modifier.fillMaxWidth(),
        contentScale = ContentScale.FillWidth,
    )
}

@Composable
private fun FieldError(text: Int) {
    Text(
        text = stringResource(text),
        modifier =
            Modifier
                .padding(top = NostosSpacing.xSmall)
                .semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = NostosTheme.colors.error,
    )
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
