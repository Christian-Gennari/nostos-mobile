package page.nostos.app.ui.screens.brain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.TopicKind
import page.nostos.shared.repository.TopicRepository

private const val DRAG_SWAP_FRACTION = 0.5f
private const val BULK_KIND_LIMIT = 500

/**
 * The Kinds page: the reader's own categories for topics, with colour, name and
 * topic count, and the controls to create, rename, recolour, reorder and
 * delete them. Editing controls appear only when the server supports
 * `topic_kinds_write`; the sorter's bulk kind actions need `topics_write`.
 */
@Composable
fun BrainKindsScreen(
    state: NotesUiState,
    onBack: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onCreateKind: (String, String, (LibraryWriteResult) -> Unit) -> Unit,
    onUpdateKind: (String, String?, String?, Boolean, (LibraryWriteResult) -> Unit) -> Unit,
    onReorderKinds: (List<String>, (LibraryWriteResult) -> Unit) -> Unit,
    onDeleteKind: (String, (LibraryWriteResult) -> Unit) -> Unit,
    onSetTopicKinds: (List<String>, String?, (LibraryWriteResult) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    BackHandler(onBack = onBack)
    val kinds =
        remember(state.topicKinds) {
            state.topicKinds.sortedWith(compareBy<TopicKind> { it.sortOrder }.thenBy { kindNameKey(it.name) })
        }
    val topicCounts = remember(state.allTopics) { state.allTopics.groupBy { it.topic.kindId }.mapValues { it.value.size } }

    var pendingOrder by remember { mutableStateOf<List<String>?>(null) }
    val displayKinds =
        remember(kinds, pendingOrder) {
            val order = pendingOrder
            if (order == null) {
                kinds
            } else {
                val byId = kinds.associateBy { it.id }
                order.mapNotNull { byId[it] } + kinds.filter { it.id !in order }
            }
        }
    LaunchedEffect(kinds, pendingOrder) {
        val order = pendingOrder
        if (order != null && kinds.map { it.id } == order) pendingOrder = null
    }

    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragAccumulated by remember { mutableFloatStateOf(0f) }
    var dragOriginalOrder by remember { mutableStateOf<List<String>?>(null) }
    val rowBounds = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val latestDisplayOrder = rememberUpdatedState(displayKinds.map { it.id })
    val latestReorderKinds = rememberUpdatedState(onReorderKinds)
    val latestDisplayKinds = rememberUpdatedState(displayKinds)

    var newKindOpen by remember { mutableStateOf(false) }
    var newKindName by remember { mutableStateOf("") }
    var newKindError by remember { mutableStateOf<Int?>(null) }
    var renamingKindId by remember { mutableStateOf<String?>(null) }
    var renameName by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<Int?>(null) }
    var colourKindId by remember { mutableStateOf<String?>(null) }
    var pendingSwap by remember { mutableStateOf<BrainKindSwapState?>(null) }
    var deleteKindId by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf(false) }

    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(listOf<String>()) }
    var bulkSheetOpen by remember { mutableStateOf(false) }
    var sorterError by remember { mutableStateOf(false) }
    val selectedSet = selectedIds.toSet()
    val sorterTopics =
        remember(state.allTopics, filter, query) {
            val needle = topicNameKey(query)
            state.allTopics
                .filter { summary ->
                    when (val current = filter) {
                        null -> true
                        NotesViewModel.NO_KIND_FILTER -> summary.topic.kindId == null
                        else -> summary.topic.kindId == current
                    }
                }.filter { summary ->
                    needle.isEmpty() || topicNameKey(summary.topic.name).contains(needle)
                }.sortedWith(
                    compareBy<BrainTopicSummary> { topicNameKey(it.topic.name) }
                        .thenBy { it.topic.id },
                )
        }
    val visibleIds = remember(sorterTopics) { sorterTopics.map { it.topic.id } }
    val visibleIdSet = remember(visibleIds) { visibleIds.toSet() }
    val selectedVisible = selectedIds.filter { it in visibleIdSet }
    val allVisibleSelected =
        visibleIds.isNotEmpty() &&
            (selectedVisible.size == visibleIds.size || selectedVisible.size >= BULK_KIND_LIMIT)
    LaunchedEffect(sorterTopics) {
        val visible = sorterTopics.map { it.topic.id }.toSet()
        if (selectedIds.any { it !in visible }) selectedIds = selectedIds.filter { it in visible }
        if (selectedIds.isEmpty()) bulkSheetOpen = false
    }

    val commitOrder: (List<String>) -> Unit = { order ->
        pendingOrder = order
        latestReorderKinds.value(order) { result ->
            if (result !is LibraryWriteResult.Queued && result !is LibraryWriteResult.Applied) {
                pendingOrder = null
                actionError = true
            }
        }
    }

    val moveKind: (String, Int) -> Unit = { id, direction ->
        val order = latestDisplayOrder.value.toMutableList()
        val index = order.indexOf(id)
        val target = index + direction
        if (index >= 0 && target in order.indices) {
            order.removeAt(index)
            order.add(target, id)
            commitOrder(order)
        }
    }

    val dragStart: (String) -> Unit = { id ->
        val order = latestDisplayOrder.value
        draggingId = id
        dragAccumulated = 0f
        dragOriginalOrder = order
        pendingOrder = order
    }

    val drag: (String, Float) -> Unit = { id, deltaY ->
        dragAccumulated += deltaY
        val order = pendingOrder?.toMutableList()
        val index = order?.indexOf(id) ?: -1
        if (order != null && index >= 0) {
            val bounds = rowBounds[id]
            val height = bounds?.let { (it.second - it.first).coerceAtLeast(1f) } ?: 1f
            val threshold = height * DRAG_SWAP_FRACTION
            if (dragAccumulated > threshold && index < order.lastIndex) {
                val moved = order.removeAt(index)
                order.add(index + 1, moved)
                pendingOrder = order
                dragAccumulated = 0f
            } else if (dragAccumulated < -threshold && index > 0) {
                val moved = order.removeAt(index)
                order.add(index - 1, moved)
                pendingOrder = order
                dragAccumulated = 0f
            }
        }
    }

    val dragEnd: (String) -> Unit = { _ ->
        draggingId = null
        dragAccumulated = 0f
        val order = pendingOrder
        if (order == null || order == dragOriginalOrder) {
            pendingOrder = null
        } else {
            latestReorderKinds.value(order) { result ->
                if (result !is LibraryWriteResult.Queued && result !is LibraryWriteResult.Applied) {
                    pendingOrder = null
                    actionError = true
                }
            }
        }
    }

    val toggleSelected: (String, Boolean) -> Unit = { id, on ->
        val current = selectedIds.filter { it in visibleIdSet }
        if (on) {
            if (id !in current && current.size < BULK_KIND_LIMIT) selectedIds = current + id
        } else {
            selectedIds = current - id
        }
    }

    val applyBulk: (String?) -> Unit = { kindId ->
        val ids = selectedVisible
        if (ids.isNotEmpty()) {
            onSetTopicKinds(ids, kindId) { result ->
                when (result) {
                    is LibraryWriteResult.Queued, is LibraryWriteResult.Applied -> {
                        selectedIds = emptyList()
                        sorterError = false
                    }

                    else -> {
                        sorterError = true
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize().background(colors.background).testTag("brain-kinds-screen"),
    ) {
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier =
                    Modifier
                        .widthIn(max = adaptiveContentMaxWidth())
                        .fillMaxWidth()
                        .testTag("brain-kinds-list"),
                contentPadding = PaddingValues(bottom = NostosSpacing.xScreen),
            ) {
                item(key = "kinds-title") {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.small),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BackButton(onClick = onBack)
                            Spacer(Modifier.weight(1f))
                            if (state.canWriteKinds && displayKinds.size < TopicRepository.MAX_KINDS) {
                                NostosTopBarIconButton(
                                    painter = painterResource(R.drawable.ic_plus),
                                    contentDescription = stringResource(R.string.brain_kinds_new),
                                    onClick = {
                                        newKindName = ""
                                        newKindError = null
                                        newKindOpen = true
                                    },
                                    modifier = Modifier.testTag("brain-kinds-new"),
                                )
                            }
                        }
                        ScreenTitle(text = stringResource(R.string.brain_kinds_title))
                        Text(
                            text = stringResource(R.string.brain_kinds_editor_lead),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                        if (state.canWriteKinds && displayKinds.size >= TopicRepository.MAX_KINDS) {
                            Text(
                                text = stringResource(R.string.brain_kinds_at_limit),
                                modifier = Modifier.padding(top = NostosSpacing.xSmall).testTag("brain-kinds-limit"),
                                style = NostosType.detailMuted,
                                color = colors.muted,
                            )
                        }
                    }
                }
                item(key = "kinds-editor") {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.medium),
                    ) {
                        if (actionError) {
                            HelpNotice(
                                title = stringResource(R.string.brain_write_failure_title),
                                body = stringResource(R.string.brain_kinds_save_failed),
                                danger = true,
                                modifier = Modifier.testTag("brain-kinds-error"),
                                actions = {
                                    NostosTextAction(
                                        text = stringResource(R.string.action_dismiss),
                                        onClick = { actionError = false },
                                    )
                                },
                            )
                            Spacer(Modifier.padding(top = NostosSpacing.small))
                        }
                        if (displayKinds.isEmpty()) {
                            Text(
                                text = stringResource(R.string.brain_kinds_empty),
                                modifier = Modifier.testTag("brain-kinds-empty"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                        } else {
                            displayKinds.forEachIndexed { index, kind ->
                                key(kind.id) {
                                    KindRow(
                                        kind = kind,
                                        index = index,
                                        lastIndex = displayKinds.lastIndex,
                                        topicCount = topicCounts[kind.id] ?: 0,
                                        canWriteKinds = state.canWriteKinds,
                                        dragging = draggingId == kind.id,
                                        onBounds = { id, top, height -> rowBounds[id] = top to top + height },
                                        onRename = {
                                            renameName = kind.name
                                            renameError = null
                                            renamingKindId = kind.id
                                        },
                                        onColour = { colourKindId = kind.id },
                                        onMoveUp = { moveKind(kind.id, -1) },
                                        onMoveDown = { moveKind(kind.id, 1) },
                                        onDelete = { deleteKindId = kind.id },
                                        onDragStart = { dragStart(kind.id) },
                                        onDrag = { deltaY -> drag(kind.id, deltaY) },
                                        onDragEnd = { dragEnd(kind.id) },
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "kinds-sorter-header") {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.xLarge)
                                .testTag("brain-kinds-sorter"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        ) {
                            Text(
                                text = pluralStringResource(R.plurals.brain_kinds_topic_count, visibleIds.size, visibleIds.size),
                                modifier = Modifier.weight(1f).semantics { heading() }.testTag("brain-kinds-sorter-count"),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text,
                            )
                            if (state.canWriteTopics) {
                                NostosTextAction(
                                    text =
                                        stringResource(
                                            if (allVisibleSelected) {
                                                R.string.brain_kinds_clear_selection
                                            } else {
                                                R.string.brain_kinds_select_all
                                            },
                                        ),
                                    onClick = {
                                        selectedIds =
                                            if (allVisibleSelected) {
                                                selectedIds.filter { it !in visibleIdSet }
                                            } else {
                                                visibleIds.take(BULK_KIND_LIMIT)
                                            }
                                    },
                                    enabled = visibleIds.isNotEmpty(),
                                    modifier = Modifier.testTag("brain-kinds-select-all"),
                                )
                            }
                        }
                        SearchField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = stringResource(R.string.brain_topics_search_placeholder),
                            modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall).testTag("brain-kinds-search"),
                        )
                        BrainKindFilterRow(
                            kinds = kinds,
                            selectedFilter = filter,
                            onSelectFilter = { filter = it },
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        )
                        if (sorterError) {
                            Spacer(Modifier.padding(top = NostosSpacing.small))
                            HelpNotice(
                                title = stringResource(R.string.brain_write_failure_title),
                                body = stringResource(R.string.brain_kinds_bulk_failed),
                                danger = true,
                                modifier = Modifier.testTag("brain-kinds-sorter-error"),
                                actions = {
                                    NostosTextAction(
                                        text = stringResource(R.string.action_dismiss),
                                        onClick = { sorterError = false },
                                    )
                                },
                            )
                        }
                        Spacer(Modifier.padding(top = NostosSpacing.small))
                    }
                }
                if (sorterTopics.isEmpty()) {
                    item(key = "kinds-sorter-empty") {
                        Box(
                            modifier =
                                Modifier
                                    .padding(horizontal = NostosSpacing.screen)
                                    .testTag("brain-kinds-sorter-empty"),
                        ) {
                            if (state.allTopics.isEmpty()) {
                                EmptyState(
                                    title = stringResource(R.string.brain_topics_empty_title),
                                    body = stringResource(R.string.brain_kinds_sorter_no_topics),
                                )
                            } else {
                                EmptyState(
                                    title = stringResource(R.string.brain_topics_no_matches_title),
                                    body = stringResource(R.string.brain_topics_no_matches_body),
                                ) {
                                    NostosButton(
                                        text = stringResource(R.string.brain_topics_clear_filters),
                                        onClick = {
                                            query = ""
                                            filter = null
                                        },
                                        style = NostosButtonStyle.Outline,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = sorterTopics,
                        key = { summary -> "kinds-sorter-${summary.topic.id}" },
                    ) { summary ->
                        Box(modifier = Modifier.padding(horizontal = NostosSpacing.screen)) {
                            BrainSorterTopicRow(
                                summary = summary,
                                checked = summary.topic.id in selectedSet,
                                canWriteTopics = state.canWriteTopics,
                                onCheckedChange = { checked -> toggleSelected(summary.topic.id, checked) },
                                onOpenTopic = { onOpenTopic(summary.topic.id) },
                            )
                        }
                    }
                }
            }
        }
        if (state.canWriteTopics && selectedVisible.isNotEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                BrainKindsSelectionBar(
                    count = selectedVisible.size,
                    onSetKind = { bulkSheetOpen = true },
                    onClearKind = { applyBulk(null) },
                    onClose = { selectedIds = emptyList() },
                    modifier = Modifier.widthIn(max = adaptiveContentMaxWidth()),
                )
            }
        }
    }

    if (newKindOpen) {
        val colorKey = firstFreeKindColor(displayKinds)
        if (colorKey == null) {
            LaunchedEffect(Unit) { newKindOpen = false }
        } else {
            BrainKindNameDialog(
                title = stringResource(R.string.brain_kinds_new_title),
                body = stringResource(R.string.brain_kinds_new_body),
                name = newKindName,
                confirmText = stringResource(R.string.brain_kinds_add),
                errorRes = newKindError,
                tag = "brain-kind-new-dialog",
                onNameChange = {
                    newKindName = it
                    newKindError = null
                },
                onConfirm = {
                    val trimmed = newKindName.trim()
                    when {
                        trimmed.isEmpty() -> {
                            newKindError = R.string.brain_kinds_name_required
                        }

                        latestDisplayKinds.value.any { kindNameKey(it.name) == kindNameKey(trimmed) } -> {
                            newKindError = R.string.brain_kinds_name_exists
                        }

                        else -> {
                            onCreateKind(trimmed, colorKey) { result ->
                                when (result) {
                                    is LibraryWriteResult.Queued, is LibraryWriteResult.Applied -> {
                                        newKindOpen = false
                                        newKindName = ""
                                        newKindError = null
                                    }

                                    else -> {
                                        newKindError = R.string.brain_kinds_save_failed
                                    }
                                }
                            }
                        }
                    }
                },
                onDismiss = {
                    newKindOpen = false
                    newKindError = null
                },
            )
        }
    }
    renamingKindId?.let { id ->
        displayKinds.firstOrNull { it.id == id }?.let { kind ->
            BrainKindNameDialog(
                title = stringResource(R.string.brain_kinds_rename_title),
                body = "",
                name = renameName,
                confirmText = stringResource(R.string.brain_kinds_rename_confirm),
                errorRes = renameError,
                tag = "brain-kind-rename-dialog",
                onNameChange = {
                    renameName = it
                    renameError = null
                },
                onConfirm = {
                    val trimmed = renameName.trim()
                    when {
                        trimmed.isEmpty() -> {
                            renameError = R.string.brain_kinds_name_required
                        }

                        trimmed == kind.name -> {
                            renamingKindId = null
                            renameError = null
                        }

                        displayKinds.any { it.id != kind.id && kindNameKey(it.name) == kindNameKey(trimmed) } -> {
                            renameError = R.string.brain_kinds_name_exists
                        }

                        else -> {
                            onUpdateKind(kind.id, trimmed, null, false) { result ->
                                when (result) {
                                    is LibraryWriteResult.Queued, is LibraryWriteResult.Applied -> {
                                        if (renamingKindId == kind.id) renamingKindId = null
                                        renameError = null
                                    }

                                    is LibraryWriteResult.Invalid -> {
                                        renameError = R.string.brain_kinds_name_exists
                                    }

                                    else -> {
                                        renameError = R.string.brain_kinds_save_failed
                                    }
                                }
                            }
                        }
                    }
                },
                onDismiss = {
                    renamingKindId = null
                    renameError = null
                },
            )
        }
    }
    colourKindId?.let { id ->
        displayKinds.firstOrNull { it.id == id }?.let { kind ->
            BrainKindColourSheet(
                kind = kind,
                kinds = displayKinds,
                onChoose = { key ->
                    when {
                        key == kind.colorKey -> {
                            colourKindId = null
                        }

                        else -> {
                            val other = kindUsingColor(displayKinds, key, kind.id)
                            if (other != null) {
                                colourKindId = null
                                pendingSwap = BrainKindSwapState(kind, key, other)
                            } else {
                                onUpdateKind(kind.id, null, key, false) { result ->
                                    colourKindId = null
                                    if (result !is LibraryWriteResult.Queued && result !is LibraryWriteResult.Applied) {
                                        actionError = true
                                    }
                                }
                            }
                        }
                    }
                },
                onDismiss = { colourKindId = null },
            )
        }
    }
    pendingSwap?.let { swap ->
        BrainKindSwapDialog(
            swap = swap,
            onConfirm = {
                val current = swap
                pendingSwap = null
                onUpdateKind(current.kind.id, null, current.colorKey, true) { result ->
                    if (result !is LibraryWriteResult.Queued && result !is LibraryWriteResult.Applied) {
                        actionError = true
                    }
                }
            },
            onDismiss = { pendingSwap = null },
        )
    }
    deleteKindId?.let { id ->
        displayKinds.firstOrNull { it.id == id }?.let { kind ->
            BrainKindDeleteDialog(
                kind = kind,
                topicCount = topicCounts[id] ?: 0,
                onConfirm = {
                    deleteKindId = null
                    onDeleteKind(kind.id) { result ->
                        if (result !is LibraryWriteResult.Queued && result !is LibraryWriteResult.Applied) {
                            actionError = true
                        }
                    }
                },
                onDismiss = { deleteKindId = null },
            )
        }
    }
    if (bulkSheetOpen && state.canWriteTopics) {
        BrainKindPickerSheet(
            kinds = kinds,
            selectedKindId = null,
            onSelect = { kindId ->
                bulkSheetOpen = false
                if (kindId != null) applyBulk(kindId)
            },
            onDismiss = { bulkSheetOpen = false },
            title = stringResource(R.string.brain_kinds_set_kind_title),
            showNone = false,
            modifier = Modifier.testTag("brain-kinds-bulk-sheet"),
        )
    }
}

@Composable
private fun KindRow(
    kind: TopicKind,
    index: Int,
    lastIndex: Int,
    topicCount: Int,
    canWriteKinds: Boolean,
    dragging: Boolean,
    onBounds: (String, Float, Float) -> Unit,
    onRename: () -> Unit,
    onColour: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val top = coords.positionInParent().y
                    onBounds(kind.id, top, coords.size.height.toFloat())
                },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(
                        if (dragging) colors.hover else Color.Transparent,
                        RoundedCornerShape(NostosSizes.corner),
                    ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.touchTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KindSwatch(colorKey = kind.colorKey)
                Text(
                    text = kind.name,
                    modifier = Modifier.weight(1f).padding(horizontal = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
                val countLabel = pluralStringResource(R.plurals.brain_kinds_topic_count, topicCount, topicCount)
                Text(
                    text = topicCount.toString(),
                    modifier = Modifier.semantics { contentDescription = countLabel },
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
                if (canWriteKinds) {
                    KindDragHandle(kind = kind, onDragStart = onDragStart, onDrag = onDrag, onDragEnd = onDragEnd)
                    KindMenu(
                        kind = kind,
                        canMoveUp = index > 0,
                        canMoveDown = index < lastIndex,
                        onRename = onRename,
                        onColour = onColour,
                        onMoveUp = onMoveUp,
                        onMoveDown = onMoveDown,
                        onDelete = onDelete,
                    )
                }
            }
            LineDivider()
        }
    }
}

@Composable
private fun KindDragHandle(
    kind: TopicKind,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val dragLabel = stringResource(R.string.brain_kinds_drag, kind.name)
    Box(
        modifier =
            Modifier
                .size(NostosSizes.touchTarget)
                .pointerInput(kind.id) {
                    detectDragGestures(
                        onDragStart = { onDragStart() },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.y)
                        },
                    )
                }.semantics { contentDescription = dragLabel }
                .testTag("brain-kind-drag-${kind.id}"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_drag_handle),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconMedium),
            tint = NostosTheme.colors.lightText,
        )
    }
}

/** Everything that can be done with one kind, behind one button. */
@Composable
private fun KindMenu(
    kind: TopicKind,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onRename: () -> Unit,
    onColour: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val choose: (() -> Unit) -> () -> Unit = { action ->
        {
            open = false
            action()
        }
    }
    Box {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_more_vertical),
            contentDescription = stringResource(R.string.brain_kinds_row_actions, kind.name),
            onClick = { open = true },
            tint = NostosTheme.colors.muted,
            modifier = Modifier.testTag("brain-kind-menu-${kind.id}"),
            inset = NostosSizes.topBarOverflowInset,
        )
        NostosMenu(expanded = open, onDismissRequest = { open = false }) {
            NostosMenuItem(
                text = stringResource(R.string.brain_kinds_rename_confirm),
                onClick = choose(onRename),
                modifier = Modifier.testTag("brain-kind-name-${kind.id}"),
            )
            NostosMenuItem(
                text = stringResource(R.string.brain_kinds_change_colour),
                onClick = choose(onColour),
                modifier = Modifier.testTag("brain-kind-colour-${kind.id}"),
            )
            if (canMoveUp) {
                NostosMenuItem(
                    text = stringResource(R.string.brain_kinds_move_up_short),
                    onClick = choose(onMoveUp),
                    modifier = Modifier.testTag("brain-kind-up-${kind.id}"),
                )
            }
            if (canMoveDown) {
                NostosMenuItem(
                    text = stringResource(R.string.brain_kinds_move_down_short),
                    onClick = choose(onMoveDown),
                    modifier = Modifier.testTag("brain-kind-down-${kind.id}"),
                )
            }
            NostosMenuItem(
                text = stringResource(R.string.brain_kinds_delete_confirm),
                onClick = choose(onDelete),
                danger = true,
                modifier = Modifier.testTag("brain-kind-delete-${kind.id}"),
            )
        }
    }
}

@Composable
private fun KindSwatch(
    colorKey: String,
    size: Dp = NostosSizes.kindSwatch,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(topicKindColor(colorKey), CircleShape)
                .border(NostosSpacing.hairline, colors.controlBorder, CircleShape),
    )
}
