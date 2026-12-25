package page.nostos.app.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import kotlin.math.roundToInt

/** How an edition reached from the one being read is read. */
enum class SwitchEditionKind(
    val wireName: String,
) {
    Audiobook("audiobook"),
    Epub("epub"),
    Pdf("pdf"),
    Ebook("ebook"),
}

/** One other edition of the work, as the switch dialog lists it. */
data class SwitchEditionTarget(
    val id: String,
    val kind: SwitchEditionKind,
    val subtitle: String?,
    /** The edition's own saved progress, 1 to 100; null when it has none. */
    val progressPercent: Int?,
    /** True when Nostos can try to land on the same sentence or page. */
    val sameSentence: Boolean,
)

/** What happened when the dialog asked to continue in [SwitchEditionTarget.id]. */
sealed interface SwitchEditionOutcome {
    /** The target opened at the mapped place. */
    data object Opened : SwitchEditionOutcome

    /** The exact place was not found; open the edition where it was left. */
    data object PlaceNotFound : SwitchEditionOutcome

    /** Only a rough place is known. */
    data class WrongPlaceFound(
        val approximateSeconds: Double? = null,
    ) : SwitchEditionOutcome

    /** Same-sentence switching is not available on this server. */
    data object Unavailable : SwitchEditionOutcome

    /** Too many tries in a row (HTTP 429). */
    data object RateLimited : SwitchEditionOutcome

    /** The place could not be looked up just now. */
    data object Failed : SwitchEditionOutcome

    /** The edition could not be opened. */
    data object OpenFailed : SwitchEditionOutcome
}

sealed interface SwitchEditionMessage {
    data object ExactPlace : SwitchEditionMessage

    data object Sentence : SwitchEditionMessage
}

sealed interface SwitchEditionErrorKind {
    data object RateLimited : SwitchEditionErrorKind

    data object Generic : SwitchEditionErrorKind

    data object OpenFailed : SwitchEditionErrorKind
}

data class SwitchDeclinedState(
    val targetId: String,
    val message: SwitchEditionMessage,
    val approximateSeconds: Double? = null,
)

data class SwitchErrorState(
    val targetId: String,
    val kind: SwitchEditionErrorKind,
)

data class SwitchEditionUiState(
    val busyTargetId: String? = null,
    val slow: Boolean = false,
    val declined: SwitchDeclinedState? = null,
    val error: SwitchErrorState? = null,
    val unavailable: Boolean = false,
    val opened: Boolean = false,
)

/** What an edition's row promises, in the web's own states. */
sealed interface SwitchRowMeta {
    data object FindingPlace : SwitchRowMeta

    data object StartsWherePageBegins : SwitchRowMeta

    data object OpensAtPageHearing : SwitchRowMeta

    data object OpensAtSentenceHearing : SwitchRowMeta

    data class OpensWhereLeft(
        val percent: Int,
    ) : SwitchRowMeta

    data object OpensAtBeginning : SwitchRowMeta
}

/** Other editions of [sourceBookId] that can be opened, in library order. */
fun switchEditionTargets(
    sourceBookId: String?,
    editions: List<BookSummary>,
    sameSentence: (BookSummary) -> Boolean = { false },
): List<SwitchEditionTarget> =
    editions
        .filter { it.id != sourceBookId && it.hasFile }
        .map { edition ->
            SwitchEditionTarget(
                id = edition.id,
                kind = switchKindOf(edition),
                subtitle = edition.edition?.trim()?.takeIf { it.isNotEmpty() },
                progressPercent = edition.progressPercent.roundToInt().takeIf { it in 1..100 },
                sameSentence = sameSentence(edition),
            )
        }

/** The readable kind of an edition, from its type and file format. */
fun switchKindOf(edition: BookSummary): SwitchEditionKind {
    if (edition.type == BookType.Audiobook) return SwitchEditionKind.Audiobook
    val format =
        edition.format
            ?.trim()
            ?.lowercase()
            .orEmpty()
    return when (format) {
        "pdf" -> SwitchEditionKind.Pdf
        "epub", "kepub" -> SwitchEditionKind.Epub
        else -> SwitchEditionKind.Ebook
    }
}

/** The meta line a row shows: what will happen, in the web's wording. */
fun switchRowMeta(
    target: SwitchEditionTarget,
    busy: Boolean,
): SwitchRowMeta =
    when {
        busy -> SwitchRowMeta.FindingPlace
        target.sameSentence && target.kind == SwitchEditionKind.Audiobook -> SwitchRowMeta.StartsWherePageBegins
        target.sameSentence && target.kind == SwitchEditionKind.Pdf -> SwitchRowMeta.OpensAtPageHearing
        target.sameSentence -> SwitchRowMeta.OpensAtSentenceHearing
        target.progressPercent != null -> SwitchRowMeta.OpensWhereLeft(target.progressPercent)
        else -> SwitchRowMeta.OpensAtBeginning
    }

/**
 * Owns the switch dialog's request, its busy and slow states and the honest
 * outcome. Ported from the web app's `switch-edition-dialog.component.ts`.
 */
class SwitchEditionController(
    private val scope: CoroutineScope,
    private val slowAfterMillis: Long = SLOW_AFTER_MILLIS,
) {
    private val mutableState = MutableStateFlow(SwitchEditionUiState())
    val state: StateFlow<SwitchEditionUiState> = mutableState.asStateFlow()

    private var generation = 0L
    private var slowJob: Job? = null
    private var requestJob: Job? = null

    /** A dialog reopened later, or on another book, starts clean. */
    fun reset() {
        generation++
        slowJob?.cancel()
        slowJob = null
        requestJob?.cancel()
        requestJob = null
        mutableState.value = SwitchEditionUiState()
    }

    /**
     * Tries [attempt] for [targetId]: the row shows "Finding your place…"
     * while it runs, turns slow after [slowAfterMillis], and the outcome is
     * kept against the row.
     */
    fun choose(
        targetId: String,
        attempt: suspend () -> SwitchEditionOutcome,
    ) {
        if (mutableState.value.busyTargetId != null) return
        val chosenGeneration = ++generation
        slowJob?.cancel()
        requestJob?.cancel()
        mutableState.update {
            it.copy(
                busyTargetId = targetId,
                slow = false,
                declined = null,
                error = null,
            )
        }
        slowJob =
            scope.launch {
                delay(slowAfterMillis)
                if (chosenGeneration == generation && mutableState.value.busyTargetId == targetId) {
                    mutableState.update { it.copy(slow = true) }
                }
            }
        requestJob =
            scope.launch {
                val outcome =
                    try {
                        attempt()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        SwitchEditionOutcome.Failed
                    }
                if (chosenGeneration != generation) return@launch
                endBusy()
                when (outcome) {
                    SwitchEditionOutcome.Opened -> {
                        mutableState.update { it.copy(opened = true) }
                    }

                    SwitchEditionOutcome.PlaceNotFound -> {
                        mutableState.update {
                            it.copy(
                                declined =
                                    SwitchDeclinedState(
                                        targetId = targetId,
                                        message = SwitchEditionMessage.ExactPlace,
                                        approximateSeconds = null,
                                    ),
                            )
                        }
                    }

                    is SwitchEditionOutcome.WrongPlaceFound -> {
                        mutableState.update {
                            it.copy(
                                declined =
                                    SwitchDeclinedState(
                                        targetId = targetId,
                                        message = SwitchEditionMessage.Sentence,
                                        approximateSeconds = outcome.approximateSeconds,
                                    ),
                            )
                        }
                    }

                    SwitchEditionOutcome.Unavailable -> {
                        mutableState.update { it.copy(unavailable = true) }
                    }

                    SwitchEditionOutcome.RateLimited -> {
                        mutableState.update {
                            it.copy(error = SwitchErrorState(targetId, SwitchEditionErrorKind.RateLimited))
                        }
                    }

                    SwitchEditionOutcome.Failed -> {
                        mutableState.update {
                            it.copy(error = SwitchErrorState(targetId, SwitchEditionErrorKind.Generic))
                        }
                    }

                    SwitchEditionOutcome.OpenFailed -> {
                        mutableState.update {
                            it.copy(error = SwitchErrorState(targetId, SwitchEditionErrorKind.OpenFailed))
                        }
                    }
                }
            }
    }

    /** While a search runs long: stop waiting and open the edition where it was left. */
    fun stopWaitingAndOpen(
        targetId: String,
        openWhereLeft: (String) -> Unit,
    ) {
        if (mutableState.value.busyTargetId != targetId) return
        generation++
        slowJob?.cancel()
        slowJob = null
        requestJob?.cancel()
        requestJob = null
        endBusy()
        openWhereLeft(targetId)
        mutableState.update { it.copy(opened = true) }
    }

    /** After a decline or an error: open the edition where it was left. */
    fun openWhereLeft(
        targetId: String,
        open: (String) -> Unit,
    ) {
        if (mutableState.value.busyTargetId != null) return
        open(targetId)
        mutableState.update { it.copy(opened = true) }
    }

    /** After a decline with an estimate: jump there, labelled as approximate. */
    fun openApproximate(open: (String, Double) -> Unit) {
        val declined = mutableState.value.declined ?: return
        val seconds = declined.approximateSeconds ?: return
        if (mutableState.value.busyTargetId != null) return
        open(declined.targetId, seconds)
        mutableState.update { it.copy(opened = true) }
    }

    private fun endBusy() {
        slowJob?.cancel()
        slowJob = null
        mutableState.update { it.copy(busyTargetId = null, slow = false) }
    }

    companion object {
        /** "Finding your place…" turns into "Still looking." after this. */
        const val SLOW_AFTER_MILLIS = 10_000L
    }
}

/**
 * "Continue in another edition": every other readable edition of the work,
 * one row each. Rows say what will happen in the web's words: the busy row
 * shows "Finding your place…", a declined place opens where the edition was
 * left, and the person is told so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwitchEditionDialog(
    bookTitle: String?,
    editions: List<BookSummary>,
    sourceBookId: String?,
    onChoose: suspend (String) -> SwitchEditionOutcome,
    onOpenWhereLeft: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    slowAfterMillis: Long = SwitchEditionController.SLOW_AFTER_MILLIS,
    sameSentence: (BookSummary) -> Boolean = { false },
    onOpenApproximate: (String, Double) -> Unit = { _, _ -> },
) {
    val colors = NostosTheme.colors
    val scope = rememberCoroutineScope()
    val controller = remember { SwitchEditionController(scope, slowAfterMillis) }
    DisposableEffect(controller) { onDispose { controller.reset() } }
    val state by controller.state.collectAsState()
    val targets = remember(sourceBookId, editions) { switchEditionTargets(sourceBookId, editions, sameSentence) }
    val latestDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(state.opened) {
        if (state.opened) {
            controller.reset()
            latestDismiss()
        }
    }
    val close = {
        controller.reset()
        latestDismiss()
    }

    BasicAlertDialog(
        onDismissRequest = { close() },
        modifier = modifier,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = NostosSpacing.screen),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier =
                    Modifier
                        .widthIn(max = NostosSizes.dialogMaxWidth)
                        .fillMaxWidth()
                        .testTag("switch-edition-dialog"),
                shape = RoundedCornerShape(NostosSizes.dialogCorner),
                color = colors.surface,
                contentColor = colors.text,
                tonalElevation = 0.dp,
                shadowElevation = NostosSizes.menuShadow,
                border = BorderStroke(NostosSpacing.hairline, colors.border),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = ReaderSizes.switchEditionMaxHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(NostosSizes.dialogPadding),
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.switch_edition_title),
                                modifier = Modifier.semantics { heading() },
                                style = NostosType.dialogTitle,
                                color = colors.text,
                            )
                            if (!bookTitle.isNullOrBlank()) {
                                Text(
                                    text = bookTitle,
                                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                                    style = NostosType.detailMuted,
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        NostosIconButton(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.switch_edition_close),
                            onClick = close,
                            tint = colors.muted,
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    ) {
                        targets.forEach { target ->
                            SwitchEditionRow(
                                target = target,
                                state = state,
                                onChoose = { controller.choose(target.id) { onChoose(target.id) } },
                                onOpenWhereLeft = { controller.openWhereLeft(target.id, onOpenWhereLeft) },
                                onStopWaiting = { controller.stopWaitingAndOpen(target.id, onOpenWhereLeft) },
                                onOpenApproximate = { controller.openApproximate(onOpenApproximate) },
                            )
                        }
                    }
                    if (state.unavailable) {
                        Text(
                            text = stringResource(R.string.switch_edition_unavailable),
                            modifier =
                                Modifier
                                    .padding(top = NostosSpacing.medium)
                                    .testTag("switch-edition-unavailable"),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                }
            }
        }
    }
}

private const val SPINNER_PROGRESS = 0.72f

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwitchEditionRow(
    target: SwitchEditionTarget,
    state: SwitchEditionUiState,
    onChoose: () -> Unit,
    onOpenWhereLeft: () -> Unit,
    onStopWaiting: () -> Unit,
    onOpenApproximate: () -> Unit,
) {
    val colors = NostosTheme.colors
    val busy = state.busyTargetId == target.id
    val anyBusy = state.busyTargetId != null
    Column(modifier = Modifier.fillMaxWidth()) {
        NostosChoiceRow(
            title = stringResource(switchKindLabelRes(target.kind)),
            subtitle = target.subtitle,
            meta = switchRowMetaText(target, busy),
            leadingIcon =
                painterResource(
                    if (target.kind == SwitchEditionKind.Audiobook) R.drawable.ic_headphones else R.drawable.ic_book,
                ),
            trailing = {
                if (busy) {
                    CircularProgressIndicator(
                        progress = { SPINNER_PROGRESS },
                        modifier = Modifier.size(NostosSizes.choiceTrailSize),
                        color = colors.muted,
                        strokeWidth = NostosSizes.choiceSpinnerStroke,
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_right),
                        contentDescription = null,
                        modifier = Modifier.size(NostosSizes.choiceTrailSize),
                        tint = colors.muted,
                    )
                }
            },
            enabled = !anyBusy,
            busy = busy,
            onClick = onChoose,
            modifier = Modifier.testTag("switch-edition-${target.kind.wireName}"),
        )
        if (target.sameSentence && target.progressPercent != null && !busy) {
            NostosCompactButton(
                text = stringResource(R.string.switch_edition_open_where_left_alt, target.progressPercent),
                onClick = onOpenWhereLeft,
                enabled = !anyBusy,
                style = NostosButtonStyle.Quiet,
                modifier =
                    Modifier
                        .padding(start = NostosSpacing.medium, top = NostosSpacing.xSmall)
                        .testTag("switch-edition-${target.kind.wireName}-where-left"),
            )
        }
        if (state.slow && busy) {
            HelpNotice(
                title = stringResource(R.string.switch_edition_slow),
                modifier =
                    Modifier
                        .padding(top = NostosSpacing.small)
                        .testTag("switch-edition-slow"),
                actions = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        NostosCompactButton(
                            text = stringResource(R.string.switch_edition_open_where_left),
                            onClick = onStopWaiting,
                            style = NostosButtonStyle.Outline,
                        )
                    }
                },
            )
        }
        val declined = state.declined
        if (declined != null && declined.targetId == target.id) {
            val message =
                stringResource(
                    if (declined.message == SwitchEditionMessage.Sentence) {
                        R.string.switch_edition_declined_sentence
                    } else {
                        R.string.switch_edition_declined_exact
                    },
                )
            HelpNotice(
                title = message,
                modifier =
                    Modifier
                        .padding(top = NostosSpacing.small)
                        .testTag("switch-edition-declined"),
                actions = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        if (declined.approximateSeconds != null) {
                            NostosCompactButton(
                                text = stringResource(R.string.switch_edition_jump_roughly),
                                onClick = onOpenApproximate,
                                style = NostosButtonStyle.Outline,
                                modifier = Modifier.testTag("switch-edition-approximate"),
                            )
                        }
                        NostosCompactButton(
                            text = stringResource(R.string.switch_edition_open_where_left),
                            onClick = onOpenWhereLeft,
                            style =
                                if (declined.approximateSeconds != null) {
                                    NostosButtonStyle.Quiet
                                } else {
                                    NostosButtonStyle.Outline
                                },
                            modifier = Modifier.testTag("switch-edition-open-anyway"),
                        )
                    }
                },
            )
        }
        val error = state.error
        if (error != null && error.targetId == target.id) {
            val message =
                stringResource(
                    when (error.kind) {
                        SwitchEditionErrorKind.RateLimited -> R.string.switch_edition_error_rate
                        SwitchEditionErrorKind.Generic -> R.string.switch_edition_error_generic
                        SwitchEditionErrorKind.OpenFailed -> R.string.switch_edition_error_open
                    },
                )
            HelpNotice(
                title = message,
                modifier =
                    Modifier
                        .padding(top = NostosSpacing.small)
                        .testTag("switch-edition-error"),
                danger = true,
                actions = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        NostosCompactButton(
                            text = stringResource(R.string.switch_edition_open_where_left),
                            onClick = onOpenWhereLeft,
                            style = NostosButtonStyle.Outline,
                        )
                    }
                },
            )
        }
    }
}

@androidx.annotation.StringRes
private fun switchKindLabelRes(kind: SwitchEditionKind): Int =
    when (kind) {
        SwitchEditionKind.Audiobook -> R.string.book_type_audiobook
        SwitchEditionKind.Pdf -> R.string.book_type_pdf
        SwitchEditionKind.Epub, SwitchEditionKind.Ebook -> R.string.book_type_ebook
    }

@Composable
private fun switchRowMetaText(
    target: SwitchEditionTarget,
    busy: Boolean,
): String =
    when (val meta = switchRowMeta(target, busy)) {
        SwitchRowMeta.FindingPlace -> stringResource(R.string.switch_edition_finding_place)
        SwitchRowMeta.StartsWherePageBegins -> stringResource(R.string.switch_edition_starts_where_page_begins)
        SwitchRowMeta.OpensAtPageHearing -> stringResource(R.string.switch_edition_opens_at_page_hearing)
        SwitchRowMeta.OpensAtSentenceHearing -> stringResource(R.string.switch_edition_opens_at_sentence_hearing)
        is SwitchRowMeta.OpensWhereLeft -> stringResource(R.string.switch_edition_opens_where_left, meta.percent)
        SwitchRowMeta.OpensAtBeginning -> stringResource(R.string.switch_edition_opens_at_beginning)
    }
