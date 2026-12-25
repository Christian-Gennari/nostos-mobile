package page.nostos.app.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.protocol.AssistantAnchorPromptWire
import page.nostos.shared.protocol.AssistantChangesetWire
import page.nostos.shared.protocol.AssistantEvidenceReferenceWire
import page.nostos.shared.protocol.AssistantSourceReferenceWire
import page.nostos.shared.protocol.AssistantSuggestionWire

/** The full interactive Ask Nostos panel, wired to its ViewModel. */
@Composable
fun AskNostosHost(
    viewModel: AskNostosViewModel,
    context: AskNostosContext,
    onDismiss: () -> Unit,
    onOpenEvidence: (AssistantEvidenceReferenceWire) -> Unit,
    onOpenSource: (AssistantSourceReferenceWire) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(context) { viewModel.updateContext(context) }
    LaunchedEffect(Unit) {
        viewModel.ensureAvailability()
        viewModel.onSheetOpened()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) viewModel.onAppBackgrounded()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onSheetClosed()
        }
    }
    val dismissWithStop = {
        viewModel.onSheetClosed()
        onDismiss()
    }
    AskNostosSheet(
        state = state,
        onDismiss = dismissWithStop,
        onSend = viewModel::sendMessage,
        onAnswerContinuation = viewModel::answerContinuation,
        onStop = viewModel::stopTurn,
        onRetry = viewModel::retry,
        onNewConversation = viewModel::newConversation,
        onRetryAvailability = viewModel::refreshAvailability,
        onApplyChangeset = viewModel::applyChangeset,
        onDiscardChangeset = viewModel::discardChangeset,
        onUndoChangeset = viewModel::undoChangeset,
        onToggleChangesetStep = viewModel::toggleChangesetStep,
        onEvidenceClick = { evidence ->
            dismissWithStop()
            onOpenEvidence(evidence)
        },
        onSourceClick = { source ->
            dismissWithStop()
            onOpenSource(source)
        },
        onDraftChange = viewModel::updateDraft,
        onSubmitDraft = viewModel::submitDraft,
        onStartVoice = viewModel::startVoice,
        onStopVoice = viewModel::stopVoice,
        onCancelVoice = viewModel::cancelVoice,
        onPermissionDenied = viewModel::onVoicePermissionDenied,
        onUndoTranscript = viewModel::undoTranscriptSend,
        onDismissVoiceError = viewModel::dismissVoiceError,
        onApplySuggestion = viewModel::applyTopicSuggestion,
        onDismissSuggestions = viewModel::dismissSuggestions,
    )
}

/**
 * Full-screen opaque Ask Nostos modal matching the web mobile assistant panel.
 */
@Composable
fun AskNostosSheet(
    state: AskNostosUiState,
    onDismiss: () -> Unit,
    onSend: (String) -> Boolean,
    onAnswerContinuation: (String, Boolean) -> Boolean,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onNewConversation: () -> Unit,
    onRetryAvailability: () -> Unit,
    onApplyChangeset: (String) -> Unit,
    onDiscardChangeset: (String) -> Unit,
    onUndoChangeset: (String) -> Unit,
    onEvidenceClick: (AssistantEvidenceReferenceWire) -> Unit,
    onSourceClick: (AssistantSourceReferenceWire) -> Unit,
    modifier: Modifier = Modifier,
    onToggleChangesetStep: (String, Int) -> Unit = { _, _ -> },
    onDraftChange: (String) -> Unit = {},
    onSubmitDraft: (() -> Boolean)? = null,
    onStartVoice: () -> Unit = {},
    onStopVoice: () -> Unit = {},
    onCancelVoice: () -> Unit = {},
    onPermissionDenied: () -> Unit = {},
    onUndoTranscript: () -> Unit = {},
    onDismissVoiceError: () -> Unit = {},
    onApplySuggestion: (String, AssistantSuggestionWire) -> Unit = { _, _ -> },
    onDismissSuggestions: (String) -> Unit = {},
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        val view = LocalView.current
        val isLight = NostosTheme.colors.isLight
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = isLight
            controller.isAppearanceLightNavigationBars = isLight
        }
        AskNostosPanel(
            state = state,
            onDismiss = onDismiss,
            onSend = onSend,
            onAnswerContinuation = onAnswerContinuation,
            onStop = onStop,
            onRetry = onRetry,
            onNewConversation = onNewConversation,
            onRetryAvailability = onRetryAvailability,
            onApplyChangeset = onApplyChangeset,
            onDiscardChangeset = onDiscardChangeset,
            onUndoChangeset = onUndoChangeset,
            onToggleChangesetStep = onToggleChangesetStep,
            onEvidenceClick = onEvidenceClick,
            onSourceClick = onSourceClick,
            modifier = modifier,
            onDraftChange = onDraftChange,
            onSubmitDraft = onSubmitDraft,
            onStartVoice = onStartVoice,
            onStopVoice = onStopVoice,
            onCancelVoice = onCancelVoice,
            onPermissionDenied = onPermissionDenied,
            onUndoTranscript = onUndoTranscript,
            onDismissVoiceError = onDismissVoiceError,
            onApplySuggestion = onApplySuggestion,
            onDismissSuggestions = onDismissSuggestions,
        )
    }
}

/**
 * Full-screen Ask Nostos content surface (also directly renderable in tests/screenshots).
 */
@Composable
fun AskNostosPanel(
    state: AskNostosUiState,
    onDismiss: () -> Unit,
    onSend: (String) -> Boolean,
    onAnswerContinuation: (String, Boolean) -> Boolean,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onNewConversation: () -> Unit,
    onRetryAvailability: () -> Unit,
    onApplyChangeset: (String) -> Unit,
    onDiscardChangeset: (String) -> Unit,
    onUndoChangeset: (String) -> Unit,
    onEvidenceClick: (AssistantEvidenceReferenceWire) -> Unit,
    onSourceClick: (AssistantSourceReferenceWire) -> Unit,
    modifier: Modifier = Modifier,
    onToggleChangesetStep: (String, Int) -> Unit = { _, _ -> },
    onDraftChange: (String) -> Unit = {},
    onSubmitDraft: (() -> Boolean)? = null,
    onStartVoice: () -> Unit = {},
    onStopVoice: () -> Unit = {},
    onCancelVoice: () -> Unit = {},
    onPermissionDenied: () -> Unit = {},
    onUndoTranscript: () -> Unit = {},
    onDismissVoiceError: () -> Unit = {},
    onApplySuggestion: (String, AssistantSuggestionWire) -> Unit = { _, _ -> },
    onDismissSuggestions: (String) -> Unit = {},
) {
    val colors = NostosTheme.colors
    val input = state.draft
    val pendingPrompt = state.pendingAnchorPrompt
    val streaming = state.isStreaming
    val available = state.availability == AskNostosAvailability.Available
    val skipAnswer = stringResource(R.string.ask_anchor_skip_answer)
    val context = LocalContext.current
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) onStartVoice() else onPermissionDenied()
        }
    val micClick: () -> Unit = {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) {
            onStartVoice()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Surface(
        modifier = modifier.fillMaxSize().testTag("ask-nostos-panel"),
        color = colors.background,
        contentColor = colors.text,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
        ) {
            AskSheetHeader(
                context = state.context,
                onNewConversation = onNewConversation,
                onDismiss = onDismiss,
                newConversationEnabled = !streaming && state.items.isNotEmpty(),
            )
            LineDivider()
            when (state.availability) {
                AskNostosAvailability.Checking -> {
                    AvailabilityState(
                        title = stringResource(R.string.ask_checking),
                        body = null,
                        showProgress = true,
                        actionLabel = null,
                        onAction = null,
                        modifier = Modifier.weight(1f).navigationBarsPadding(),
                    )
                }

                AskNostosAvailability.Unavailable -> {
                    AvailabilityState(
                        title = stringResource(R.string.ask_unavailable_title),
                        body = stringResource(R.string.ask_unavailable_body),
                        showProgress = false,
                        actionLabel = stringResource(R.string.action_try_again),
                        onAction = onRetryAvailability,
                        modifier = Modifier.weight(1f).navigationBarsPadding(),
                    )
                }

                AskNostosAvailability.Offline -> {
                    AvailabilityState(
                        title = stringResource(R.string.ask_offline_title),
                        body = stringResource(R.string.ask_offline_body),
                        showProgress = false,
                        actionLabel = stringResource(R.string.action_try_again),
                        onAction = onRetryAvailability,
                        modifier = Modifier.weight(1f).navigationBarsPadding(),
                    )
                }

                AskNostosAvailability.Available -> {
                    state.error?.let { error ->
                        AskErrorBanner(
                            error = error,
                            onRetry = onRetry,
                            modifier = Modifier.padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.small),
                        )
                    }
                    if (state.items.isEmpty()) {
                        EmptyConversation(
                            context = state.context,
                            enabled = available && !streaming,
                            onSend = { prompt ->
                                onSend(prompt)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        ConversationTranscript(
                            state = state,
                            onStop = onStop,
                            onApplyChangeset = onApplyChangeset,
                            onDiscardChangeset = onDiscardChangeset,
                            onUndoChangeset = onUndoChangeset,
                            onToggleChangesetStep = onToggleChangesetStep,
                            onEvidenceClick = onEvidenceClick,
                            onSourceClick = onSourceClick,
                            onApplySuggestion = onApplySuggestion,
                            onDismissSuggestions = onDismissSuggestions,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    pendingPrompt?.let { prompt ->
                        AnchorPromptCard(
                            prompt = prompt,
                            skipEnabled = !streaming,
                            onSkip = {
                                if (onAnswerContinuation(skipAnswer, true)) onDraftChange("")
                            },
                        )
                    }
                    LineDivider()
                    ComposerBar(
                        state = state,
                        onDraftChange = onDraftChange,
                        onSubmitDraft = {
                            if (onSubmitDraft != null) {
                                onSubmitDraft()
                            } else {
                                val started =
                                    if (pendingPrompt != null) {
                                        onAnswerContinuation(input, false)
                                    } else {
                                        onSend(input)
                                    }
                                if (started) onDraftChange("")
                                started
                            }
                        },
                        available = available,
                        onStop = onStop,
                        onMicClick = micClick,
                        onStopVoice = onStopVoice,
                        onCancelVoice = onCancelVoice,
                        onUndoTranscript = onUndoTranscript,
                        onDismissVoiceError = onDismissVoiceError,
                    )
                }
            }
        }
    }
}

@Composable
private fun AskSheetHeader(
    context: AskNostosContext,
    onNewConversation: () -> Unit,
    onDismiss: () -> Unit,
    newConversationEnabled: Boolean,
) {
    val colors = NostosTheme.colors
    val markShape = RoundedCornerShape(NostosSizes.corner)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.askHeaderHeight)
                .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(start = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(NostosSizes.askMarkSize)
                        .background(colors.accent.copy(alpha = NostosSizes.ASK_MARK_FILL_ALPHA), markShape)
                        .border(
                            NostosSpacing.hairline,
                            colors.accent.copy(alpha = NostosSizes.ASK_MARK_BORDER_ALPHA),
                            markShape,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sparkle_filled),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.askIconSmall),
                    tint = colors.accent,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.ask_nostos),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val book = context.bookTitle?.trim()?.takeIf { it.isNotEmpty() }
                if (book != null) {
                    Text(
                        text = book,
                        style = NostosType.detailMuted,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        NostosIconButton(
            painter = painterResource(R.drawable.ic_plus),
            contentDescription = stringResource(R.string.ask_new_chat),
            onClick = onNewConversation,
            enabled = newConversationEnabled,
            tint = if (newConversationEnabled) colors.text else colors.lightText,
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.ask_close),
            onClick = onDismiss,
            tint = colors.muted,
        )
    }
}

@Composable
private fun AvailabilityState(
    title: String,
    body: String?,
    showProgress: Boolean,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.askMessageMaxWidth + NostosSizes.askMessageMaxWidth)
                    .padding(horizontal = NostosSpacing.screen),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
        ) {
            if (showProgress) {
                NostosProgressBar(modifier = Modifier.width(NostosSizes.askProgressWidth))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            if (body != null) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                )
            }
            if (actionLabel != null && onAction != null) {
                NostosButton(
                    text = actionLabel,
                    onClick = onAction,
                    style = NostosButtonStyle.Outline,
                    modifier = Modifier.widthIn(max = NostosSizes.askMessageMaxWidth),
                )
            }
        }
    }
}

@Composable
private fun AskErrorBanner(
    error: AskNostosErrorInfo,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = askErrorCopy(error)
    val retryLabel = stringResource(R.string.action_try_again)
    HelpNotice(
        title = copy.first,
        body = copy.second,
        modifier = modifier,
        danger = error.kind != AskNostosErrorKind.Offline,
        actions =
            if (error.canRetry) {
                {
                    NostosTextAction(
                        text = retryLabel,
                        onClick = onRetry,
                    )
                }
            } else {
                null
            },
    )
}

@Composable
private fun askErrorCopy(error: AskNostosErrorInfo): Pair<String, String> {
    val title =
        when (error.kind) {
            AskNostosErrorKind.Offline -> stringResource(R.string.error_offline_title)
            AskNostosErrorKind.Timeout -> stringResource(R.string.error_timeout_title)
            AskNostosErrorKind.Unavailable -> stringResource(R.string.ask_unavailable_title)
            AskNostosErrorKind.Unauthorised -> stringResource(R.string.error_unauthorised_title)
            AskNostosErrorKind.RateLimited -> stringResource(R.string.error_rate_limited_title)
            AskNostosErrorKind.Server -> stringResource(R.string.error_server_title)
            AskNostosErrorKind.Malformed -> stringResource(R.string.error_malformed_title)
            AskNostosErrorKind.Other -> stringResource(R.string.ask_error_title)
        }
    val body =
        error.serverMessage?.trim()?.takeIf { it.isNotEmpty() }
            ?: when (error.kind) {
                AskNostosErrorKind.Offline -> stringResource(R.string.error_offline_body)
                AskNostosErrorKind.Timeout -> stringResource(R.string.error_timeout_body)
                AskNostosErrorKind.Unavailable -> stringResource(R.string.ask_unavailable_body)
                AskNostosErrorKind.Unauthorised -> stringResource(R.string.error_unauthorised_body)
                AskNostosErrorKind.RateLimited -> stringResource(R.string.error_rate_limited_body_soon)
                AskNostosErrorKind.Server -> stringResource(R.string.error_server_body)
                AskNostosErrorKind.Malformed -> stringResource(R.string.error_malformed_body)
                AskNostosErrorKind.Other -> stringResource(R.string.error_local_body)
            }
    return title to body
}

@Composable
private fun EmptyConversation(
    context: AskNostosContext,
    enabled: Boolean,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val prompts = starterPrompts(context)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.xLarge),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = NostosSizes.askEmptyMaxWidth),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.ask_empty_title),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(NostosSpacing.xLarge))
            Column(modifier = Modifier.fillMaxWidth()) {
                prompts.forEachIndexed { index, prompt ->
                    if (index > 0) {
                        LineDivider(color = colors.border.copy(alpha = NostosSizes.ASK_DIVIDER_ALPHA))
                    }
                    StarterPromptRow(
                        text = prompt,
                        enabled = enabled,
                        onClick = { onSend(prompt) },
                    )
                }
            }
        }
    }
}

@Composable
private fun starterPrompts(context: AskNostosContext): List<String> {
    val book = context.bookTitle?.trim()?.takeIf { it.isNotEmpty() }
    val selected = context.selectedText?.trim()?.takeIf { it.isNotEmpty() }
    return when (context.surface) {
        "reader" -> {
            val first =
                when {
                    selected != null -> stringResource(R.string.ask_starter_explain_selection)
                    book != null -> stringResource(R.string.ask_starter_summarize_book, book)
                    else -> stringResource(R.string.ask_starter_summarize_reading)
                }
            listOf(
                first,
                if (book != null) {
                    stringResource(R.string.ask_starter_reader_notes)
                } else {
                    stringResource(R.string.ask_starter_brain_recent)
                },
                if (book != null) {
                    stringResource(R.string.ask_starter_reader_next)
                } else {
                    stringResource(R.string.ask_starter_library_unfinished)
                },
                stringResource(R.string.ask_starter_library_next),
            )
        }

        "book-detail" -> {
            listOf(
                if (book != null) {
                    stringResource(R.string.ask_starter_book_about, book)
                } else {
                    stringResource(R.string.ask_starter_book_about_this)
                },
                stringResource(R.string.ask_starter_book_notes),
                stringResource(R.string.ask_starter_book_collection),
                stringResource(R.string.ask_starter_library_next),
            )
        }

        "brain" -> {
            listOf(
                stringResource(R.string.ask_starter_brain_connections),
                stringResource(R.string.ask_starter_brain_recent),
                stringResource(R.string.ask_starter_brain_unresolved),
                stringResource(R.string.ask_starter_notes_topics),
            )
        }

        else -> {
            listOf(
                stringResource(R.string.ask_starter_library_next),
                stringResource(R.string.ask_starter_library_unfinished),
                stringResource(R.string.ask_starter_notes_topics),
                stringResource(R.string.ask_starter_brain_connections),
            )
        }
    }
}

@Composable
private fun StarterPromptRow(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(NostosSizes.corner))
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = text,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    contentDescription = text
                }.padding(vertical = NostosSpacing.medium, horizontal = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.askIconSmall),
            tint = colors.lightText,
        )
    }
}

@Composable
private fun ConversationTranscript(
    state: AskNostosUiState,
    onStop: () -> Unit,
    onApplyChangeset: (String) -> Unit,
    onDiscardChangeset: (String) -> Unit,
    onUndoChangeset: (String) -> Unit,
    onToggleChangesetStep: (String, Int) -> Unit,
    onEvidenceClick: (AssistantEvidenceReferenceWire) -> Unit,
    onSourceClick: (AssistantSourceReferenceWire) -> Unit,
    onApplySuggestion: (String, AssistantSuggestionWire) -> Unit,
    onDismissSuggestions: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val reducedMotion = page.nostos.app.ui.components.LocalReducedMotion.current
    val lastAssistant =
        state.items.lastOrNull { it is AskNostosItem.Assistant } as? AskNostosItem.Assistant
    val isAtBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf true
            lastVisible >= (info.totalItemsCount - 2).coerceAtLeast(0)
        }
    }
    var previousCount by remember { mutableIntStateOf(0) }
    val scrollKey =
        Triple(
            state.items.size,
            lastAssistant?.reply?.length ?: 0,
            lastAssistant?.changeset?.status.orEmpty() + (lastAssistant?.changeset?.steps?.size ?: 0),
        )
    LaunchedEffect(scrollKey, state.isStreaming) {
        val countChanged = state.items.size != previousCount
        previousCount = state.items.size
        if (state.items.isNotEmpty() && (countChanged || isAtBottom)) {
            val target = state.items.lastIndex + if (state.isStreaming) 1 else 0
            if (reducedMotion) {
                listState.scrollToItem(target)
            } else {
                listState.animateScrollToItem(target)
            }
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = listState,
        contentPadding =
            androidx.compose.foundation.layout.PaddingValues(
                horizontal = NostosSpacing.screen,
                vertical = NostosSpacing.medium,
            ),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        itemsIndexed(state.items, key = { _, item -> item.id }) { _, item ->
            when (item) {
                is AskNostosItem.User -> {
                    UserBubble(item)
                }

                is AskNostosItem.Assistant -> {
                    AssistantEntry(
                        item = item,
                        busyChangesetId = state.busyChangesetId,
                        busyChangesetAction = state.busyChangesetAction,
                        onApplyChangeset = onApplyChangeset,
                        onDiscardChangeset = onDiscardChangeset,
                        onUndoChangeset = onUndoChangeset,
                        onToggleChangesetStep = onToggleChangesetStep,
                        onEvidenceClick = onEvidenceClick,
                        onSourceClick = onSourceClick,
                        onApplySuggestion = onApplySuggestion,
                        onDismissSuggestions = onDismissSuggestions,
                    )
                }
            }
        }
        if (state.isStreaming) {
            item(key = "ask-streaming-status") {
                StreamingStatusRow(
                    message =
                        lastAssistant?.activityMessage?.takeIf { it.isNotBlank() }
                            ?: state.activityMessage?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.ask_working),
                    onStop = onStop,
                )
            }
        }
    }
}

@Composable
private fun UserBubble(item: AskNostosItem.User) {
    val colors = NostosTheme.colors
    val shape =
        RoundedCornerShape(
            topStart = NostosSizes.askBubbleCorner,
            topEnd = NostosSizes.askBubbleCorner,
            bottomEnd = NostosSizes.askBubbleTailCorner,
            bottomStart = NostosSizes.askBubbleCorner,
        )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.askMessageMaxWidth)
                    .background(colors.surfaceAlt, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
        ) {
            Text(
                text = item.text,
                style = NostosType.readingBody,
                color = colors.text,
            )
        }
    }
}

@Composable
private fun AssistantEntry(
    item: AskNostosItem.Assistant,
    busyChangesetId: String?,
    busyChangesetAction: AskNostosChangesetAction?,
    onApplyChangeset: (String) -> Unit,
    onDiscardChangeset: (String) -> Unit,
    onUndoChangeset: (String) -> Unit,
    onToggleChangesetStep: (String, Int) -> Unit,
    onEvidenceClick: (AssistantEvidenceReferenceWire) -> Unit,
    onSourceClick: (AssistantSourceReferenceWire) -> Unit,
    onApplySuggestion: (String, AssistantSuggestionWire) -> Unit,
    onDismissSuggestions: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        item.acknowledgement?.trim()?.takeIf { it.isNotEmpty() }?.let { acknowledgement ->
            Text(
                text = acknowledgement,
                style = NostosType.detailMuted.copy(fontStyle = FontStyle.Italic),
                color = colors.muted,
            )
        }
        if (item.reply.isNotBlank()) {
            val hasCitations = item.evidence.isNotEmpty() || item.sources.isNotEmpty()
            AssistantMarkdown(
                text = item.reply,
                onCitationClick =
                    if (hasCitations) {
                        { number ->
                            val index = number - 1
                            if (index in item.evidence.indices) {
                                onEvidenceClick(item.evidence[index])
                            } else {
                                val sourceIndex = index - item.evidence.size
                                item.sources.getOrNull(sourceIndex)?.let(onSourceClick)
                            }
                        }
                    } else {
                        null
                    },
            )
        }
        if (item.cancelled) {
            Text(
                text = stringResource(R.string.ask_stopped),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        if (item.evidence.isNotEmpty() || item.sources.isNotEmpty()) {
            val genericSource = stringResource(R.string.ask_source_generic)
            Text(
                text = stringResource(R.string.ask_evidence_sources),
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
            item.evidence.forEach { evidence ->
                val label =
                    evidence.label.trim().ifEmpty {
                        evidence.bookTitle?.trim()?.ifEmpty { null } ?: genericSource
                    }
                val iconRes =
                    when (evidence.handle.kind) {
                        "note" -> R.drawable.ic_notes
                        "topic" -> R.drawable.ic_topic
                        else -> R.drawable.ic_book
                    }
                EvidenceCard(
                    label = label,
                    excerpt = evidence.excerpt,
                    iconRes = iconRes,
                    onClick = { onEvidenceClick(evidence) },
                )
            }
            item.sources.forEach { source ->
                val label =
                    source.bookTitle.trim().ifEmpty { genericSource }
                EvidenceCard(
                    label = label,
                    excerpt = source.excerpt,
                    iconRes = R.drawable.ic_book,
                    onClick = { onSourceClick(source) },
                )
            }
        }
        if (item.suggestions.isNotEmpty() || item.suggestionOutcome != null) {
            val outcome = item.suggestionOutcome
            val done = outcome?.takeIf { it.status == AskSuggestionStatus.Done }
            if (done != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.touchTarget),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(NostosSizes.iconSmall),
                        tint = colors.accent,
                    )
                    Text(
                        text = stringResource(R.string.ask_suggestion_linked_to, done.label),
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.text,
                    )
                }
            } else if (item.suggestions.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.ask_suggestions_topics),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                )
                val locked = outcome?.status == AskSuggestionStatus.Busy
                item.suggestions.forEach { suggestion ->
                    val key = suggestion.value?.takeIf { it.isNotBlank() } ?: suggestion.label
                    val status = outcome?.takeIf { it.key == key }?.status
                    SuggestionCard(
                        suggestion = suggestion,
                        status = status,
                        enabled = !locked,
                        onClick = { onApplySuggestion(item.id, suggestion) },
                    )
                }
                outcome?.takeIf { it.status == AskSuggestionStatus.Failed }?.let { failed ->
                    Text(
                        text = suggestionFailureText(failed),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = NostosType.detailMuted,
                        color = colors.error,
                    )
                }
                NostosTextAction(
                    text = stringResource(R.string.ask_suggestion_none),
                    onClick = { onDismissSuggestions(item.id) },
                    enabled = outcome?.status != AskSuggestionStatus.Busy,
                )
            }
        }
        if (item.capturedNoteId != null || item.executedCapabilities.isNotEmpty()) {
            AssistantMetaRow(item)
        }
        item.changeset?.let { changeset ->
            ChangesetCard(
                changeset = changeset,
                conflicts = item.changesetConflicts,
                error = item.changesetError,
                busyChangesetId = busyChangesetId,
                busyChangesetAction = busyChangesetAction,
                onApply = { onApplyChangeset(changeset.changesetId) },
                onDiscard = { onDiscardChangeset(changeset.changesetId) },
                onUndo = { onUndoChangeset(changeset.changesetId) },
                onToggleStep = { stepIndex -> onToggleChangesetStep(changeset.changesetId, stepIndex) },
            )
        }
    }
}

@Composable
private fun StreamingStatusRow(
    message: String,
    onStop: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .background(colors.surfaceAlt, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            NostosProgressBar(modifier = Modifier.width(NostosSizes.askProgressWidth))
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        NostosTextAction(
            text = stringResource(R.string.ask_stop),
            onClick = onStop,
        )
    }
}

@Composable
private fun EvidenceCard(
    label: String,
    excerpt: String?,
    @androidx.annotation.DrawableRes iconRes: Int,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.askEvidenceMinHeight)
                .clip(shape)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    contentDescription = label
                }.padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.muted,
            )
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = NostosType.sectionLabel,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val snippet = excerpt?.trim()?.takeIf { it.isNotEmpty() }
        if (snippet != null) {
            Spacer(Modifier.height(NostosSpacing.xSmall))
            Text(
                text = snippet,
                style = NostosType.detailMuted,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SuggestionCard(
    suggestion: AssistantSuggestionWire,
    status: AskSuggestionStatus?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    val busy = status == AskSuggestionStatus.Busy
    val label = suggestion.label
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clip(shape)
                .background(colors.surfaceAlt, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = label
                }.padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        Text(
            text = suggestion.label,
            style = NostosType.sectionLabel,
            color = colors.text,
        )
        if (suggestion.reason.isNotBlank()) {
            Text(
                text = suggestion.reason,
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        if (busy) {
            Text(
                text = stringResource(R.string.ask_suggestion_linking),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun suggestionFailureText(outcome: AskSuggestionOutcome): String =
    when {
        outcome.contextMissing -> {
            stringResource(R.string.ask_suggestion_open_in_brain)
        }

        !outcome.serverMessage.isNullOrBlank() -> {
            outcome.serverMessage
        }

        outcome.kind != null && outcome.kind != AskNostosErrorKind.Other -> {
            askErrorCopy(AskNostosErrorInfo(kind = outcome.kind, serverMessage = outcome.serverMessage)).second
        }

        else -> {
            stringResource(R.string.ask_suggestion_failed)
        }
    }

@Composable
private fun AssistantMetaRow(item: AskNostosItem.Assistant) {
    Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
        if (item.capturedNoteId != null) {
            TopicLabel(name = stringResource(R.string.ask_captured_note))
        }
        if (item.executedCapabilities.isNotEmpty()) {
            TopicLabel(name = stringResource(R.string.ask_executed_actions))
        }
    }
}

@Composable
private fun ChangesetCard(
    changeset: AssistantChangesetWire,
    conflicts: List<String>,
    error: AskNostosChangesetError?,
    busyChangesetId: String?,
    busyChangesetAction: AskNostosChangesetAction?,
    onApply: () -> Unit,
    onDiscard: () -> Unit,
    onUndo: () -> Unit,
    onToggleStep: (Int) -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    val isBusy = busyChangesetId == changeset.changesetId
    val locked = busyChangesetId != null && !isBusy
    val enabled = !isBusy && !locked
    val review = changeset.status == CHANGESET_STATUS_REVIEW
    val applied = changeset.status == CHANGESET_STATUS_APPLIED
    val undone = changeset.status == CHANGESET_STATUS_UNDONE
    val canToggleSteps = review && changeset.steps.size > 1
    val hasIncludedSteps = changeset.steps.isEmpty() || changeset.steps.any { it.included }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(NostosSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        Text(
            text =
                stringResource(
                    when {
                        review -> R.string.ask_changeset_review
                        applied -> R.string.ask_changeset_applied
                        undone -> R.string.ask_changeset_undone
                        else -> R.string.ask_changeset_discarded
                    },
                ),
            style = MaterialTheme.typography.labelMedium,
            color = colors.muted,
        )
        Text(
            text =
                stringResource(
                    when {
                        review -> R.string.ask_changeset_review_headline
                        applied -> R.string.ask_changeset_applied_headline
                        undone -> R.string.ask_changeset_undone_headline
                        else -> R.string.ask_changeset_discarded_headline
                    },
                ),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        if (changeset.steps.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                changeset.steps.forEach { step ->
                    val toggleableStep = canToggleSteps && step.skippedReason == null
                    val stepRowModifier =
                        if (toggleableStep) {
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(NostosSizes.corner))
                                .clickable(
                                    enabled = enabled,
                                    role = Role.Checkbox,
                                    onClick = { onToggleStep(step.index) },
                                ).semantics {
                                    role = Role.Checkbox
                                    selected = step.included
                                }.padding(vertical = NostosSpacing.xSmall)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                    Row(
                        modifier = stepRowModifier,
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalAlignment = Alignment.Top,
                    ) {
                        if (toggleableStep) {
                            NostosCheckbox(
                                checked = step.included,
                                enabled = enabled,
                                modifier = Modifier.padding(top = NostosSizes.askCheckboxTopPadding),
                            )
                        } else {
                            Text(
                                text = if (step.included) "•" else "–",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.muted,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = step.summary,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (step.included) colors.text else colors.muted,
                            )
                            step.skippedReason?.trim()?.takeIf { it.isNotEmpty() }?.let { reason ->
                                Text(
                                    text = reason,
                                    style = NostosType.detailMuted,
                                    color = colors.muted,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (review && changeset.reviewReasons.isNotEmpty()) {
            Text(
                text = stringResource(R.string.ask_changeset_reasons),
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                changeset.reviewReasons.forEach { reason ->
                    Row(horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        Text(
                            text = reason,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    }
                }
            }
        }
        if (conflicts.isNotEmpty()) {
            Text(
                text = stringResource(R.string.ask_changeset_conflicts),
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                conflicts.forEach { conflict ->
                    Text(
                        text = conflict,
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                }
            }
        }
        error?.let { failure ->
            val failureCopy =
                failure.serverMessage?.trim()?.takeIf { it.isNotEmpty() }
                    ?: failure.kind?.let { askErrorCopy(AskNostosErrorInfo(kind = it)).second }
                    ?: stringResource(R.string.ask_changeset_failed)
            HelpNotice(
                title = failureCopy,
                danger = true,
            )
        }
        if (review) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                NostosButton(
                    text =
                        if (isBusy && busyChangesetAction == AskNostosChangesetAction.Discard) {
                            stringResource(R.string.ask_changeset_discarding)
                        } else {
                            stringResource(R.string.ask_changeset_discard)
                        },
                    onClick = onDiscard,
                    enabled = enabled,
                    style = NostosButtonStyle.Outline,
                    modifier = Modifier.weight(1f),
                )
                NostosButton(
                    text =
                        if (isBusy && busyChangesetAction == AskNostosChangesetAction.Apply) {
                            stringResource(R.string.ask_changeset_applying)
                        } else {
                            stringResource(R.string.ask_changeset_apply)
                        },
                    onClick = onApply,
                    enabled = enabled && hasIncludedSteps,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (applied && changeset.canUndo) {
            NostosButton(
                text =
                    if (isBusy && busyChangesetAction == AskNostosChangesetAction.Undo) {
                        stringResource(R.string.ask_changeset_undoing)
                    } else {
                        stringResource(R.string.ask_changeset_undo)
                    },
                onClick = onUndo,
                enabled = enabled,
                style = NostosButtonStyle.Outline,
            )
        }
    }
}

@Composable
private fun AnchorPromptCard(
    prompt: AssistantAnchorPromptWire,
    skipEnabled: Boolean,
    onSkip: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.xSmall)
                .background(colors.surfaceAlt, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(start = NostosSpacing.medium, end = NostosSpacing.small, top = NostosSpacing.small, bottom = NostosSpacing.small),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ask_anchor_label),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
            if (prompt.kind != AskNostosViewModel.PROMPT_KIND_BOOK) {
                NostosTextAction(
                    text = stringResource(R.string.ask_anchor_skip),
                    onClick = onSkip,
                    enabled = skipEnabled,
                )
            }
        }
        Text(
            text = prompt.question,
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
    }
}

@Composable
private fun ComposerBar(
    state: AskNostosUiState,
    onDraftChange: (String) -> Unit,
    onSubmitDraft: () -> Boolean,
    available: Boolean,
    onStop: () -> Unit,
    onMicClick: () -> Unit,
    onStopVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    onUndoTranscript: () -> Unit,
    onDismissVoiceError: () -> Unit,
) {
    val colors = NostosTheme.colors
    val answeringPrompt = state.pendingAnchorPrompt != null
    val sendEnabled = available && !state.isStreaming && state.draft.isNotBlank()
    val showOfflineVoice = state.showVoiceButton && !state.online && state.voicePhase == AskVoicePhase.Idle
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        if (state.transcriptSending) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.large, vertical = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                Text(
                    text = stringResource(R.string.ask_voice_sending),
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
                NostosTextAction(
                    text = stringResource(R.string.ask_voice_undo),
                    onClick = onUndoTranscript,
                )
            }
        }
        state.voiceError?.let { error ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.large, vertical = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                Text(
                    text = voiceErrorText(error),
                    modifier =
                        Modifier
                            .weight(1f)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    style = NostosType.detailMuted,
                    color = colors.error,
                )
                NostosTextAction(
                    text = stringResource(R.string.ask_voice_dismiss),
                    onClick = onDismissVoiceError,
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.large, vertical = NostosSpacing.small),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            NostosTextField(
                value = state.draft,
                onValueChange = onDraftChange,
                modifier = Modifier.weight(1f),
                placeholder =
                    stringResource(
                        if (answeringPrompt) {
                            R.string.ask_composer_answer_hint
                        } else {
                            R.string.ask_composer_hint
                        },
                    ),
                enabled = available,
                singleLine = false,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions =
                    KeyboardActions(
                        onSend = {
                            if (sendEnabled) onSubmitDraft()
                        },
                    ),
                corner = NostosSizes.dialogCorner,
            )
            when (state.voicePhase) {
                AskVoicePhase.Recording -> {
                    Text(
                        text = formatVoiceElapsed(state.voiceElapsedSeconds),
                        modifier = Modifier.heightIn(min = NostosSizes.touchTarget).wrapContentHeight(),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                        maxLines = 1,
                    )
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_stop),
                        contentDescription = stringResource(R.string.ask_voice_stop),
                        onClick = onStopVoice,
                        tint = colors.error,
                    )
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.ask_voice_cancel),
                        onClick = onCancelVoice,
                        tint = colors.muted,
                    )
                }

                AskVoicePhase.Transcribing -> {
                    Text(
                        text = stringResource(R.string.ask_voice_transcribing),
                        modifier =
                            Modifier
                                .weight(1f, fill = false)
                                .heightIn(min = NostosSizes.touchTarget)
                                .wrapContentHeight()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.ask_voice_cancel_transcription),
                        onClick = onCancelVoice,
                        tint = colors.muted,
                    )
                }

                AskVoicePhase.Idle -> {
                    if (state.showVoiceButton) {
                        val micLabel = stringResource(R.string.ask_voice_mic)
                        NostosIconButton(
                            painter = painterResource(R.drawable.ic_microphone),
                            contentDescription = micLabel,
                            onClick = onMicClick,
                            enabled = state.online,
                            tint = colors.muted,
                            stateDescription =
                                if (!state.online) {
                                    stringResource(R.string.ask_voice_offline)
                                } else {
                                    null
                                },
                        )
                    }
                    val actionClick: () -> Unit =
                        if (state.isStreaming) {
                            onStop
                        } else {
                            { onSubmitDraft() }
                        }
                    ComposerActionButton(
                        streaming = state.isStreaming,
                        enabled = state.isStreaming || sendEnabled,
                        onClick = actionClick,
                    )
                }
            }
        }
        if (showOfflineVoice) {
            Text(
                text = stringResource(R.string.ask_voice_offline),
                modifier =
                    Modifier.fillMaxWidth().padding(
                        start = NostosSpacing.large,
                        end = NostosSpacing.large,
                        bottom = NostosSpacing.small,
                    ),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun voiceErrorText(error: AskVoiceError): String =
    when (error.kind) {
        AskVoiceErrorKind.PermissionDenied -> {
            stringResource(R.string.ask_voice_permission_denied)
        }

        AskVoiceErrorKind.Offline -> {
            stringResource(R.string.ask_voice_offline)
        }

        AskVoiceErrorKind.OfflineTranscribe -> {
            stringResource(R.string.ask_voice_offline_transcribe)
        }

        AskVoiceErrorKind.Recorder -> {
            stringResource(R.string.ask_voice_recorder_failed)
        }

        AskVoiceErrorKind.Empty -> {
            stringResource(R.string.ask_voice_empty)
        }

        AskVoiceErrorKind.NotSetUp -> {
            error.serverMessage?.trim()?.takeIf { it.isNotEmpty() }
                ?: stringResource(R.string.ask_voice_not_set_up)
        }

        AskVoiceErrorKind.Busy -> {
            stringResource(R.string.ask_voice_busy)
        }

        AskVoiceErrorKind.TooLong -> {
            stringResource(R.string.ask_voice_too_long)
        }

        AskVoiceErrorKind.UnsupportedFormat -> {
            stringResource(R.string.ask_voice_unsupported_format)
        }

        AskVoiceErrorKind.Forbidden -> {
            stringResource(R.string.ask_voice_forbidden)
        }

        AskVoiceErrorKind.Failed -> {
            stringResource(R.string.ask_voice_failed)
        }
    }

/** Formats the elapsed recording time as the web does (`m:ss`). */
internal fun formatVoiceElapsed(seconds: Int): String {
    val whole = seconds.coerceAtLeast(0)
    val minutes = whole / 60
    val remainder = (whole % 60).toString().padStart(2, '0')
    return "$minutes:$remainder"
}

@Composable
private fun ComposerActionButton(
    streaming: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val label =
        stringResource(if (streaming) R.string.ask_stop else R.string.ask_send)
    val shape = RoundedCornerShape(percent = 50)
    val background = if (enabled) colors.primary else colors.surfaceAlt
    val tint = if (enabled) colors.onPrimary else colors.lightText
    Box(
        modifier =
            Modifier
                .size(NostosSizes.touchTarget)
                .clip(shape)
                .background(background, shape)
                .clickable(
                    enabled = enabled,
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    contentDescription = label
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(if (streaming) R.drawable.ic_stop else R.drawable.ic_arrow_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconMedium),
            tint = tint,
        )
    }
}

private const val CHANGESET_STATUS_REVIEW = "review"
private const val CHANGESET_STATUS_APPLIED = "applied"
private const val CHANGESET_STATUS_UNDONE = "undone"
