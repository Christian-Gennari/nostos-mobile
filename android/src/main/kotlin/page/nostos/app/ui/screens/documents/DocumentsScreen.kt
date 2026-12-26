package page.nostos.app.ui.screens.documents

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.Writing
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** The Documents list: folders drill in, documents open their reading page. */
@Composable
fun DocumentsScreen(
    state: DocumentsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenDocument: (String) -> Unit,
    onFolderUp: () -> Unit,
    onDismissFailure: (LibraryWriteFailure) -> Unit,
    modifier: Modifier = Modifier,
    showRootBack: Boolean = true,
) {
    val colors = NostosTheme.colors
    if (!state.supported) {
        Box(modifier = modifier.fillMaxSize().background(colors.background))
        return
    }
    val showBack = showRootBack || state.folderId != null
    val goBack: () -> Unit = {
        if (state.folderId != null) onFolderUp() else onBack()
    }
    BackHandler(enabled = showBack, onBack = goBack)
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.screen)
                        .padding(top = if (showBack) NostosSpacing.small else NostosSpacing.xLarge),
            ) {
                if (showBack) {
                    BackButton(onClick = goBack)
                }
                ScreenTitle(
                    text = state.folderName ?: stringResource(R.string.documents_title),
                    modifier = Modifier.testTag("documents-title"),
                )
            }
            Spacer(Modifier.height(NostosSpacing.small))
            SearchField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.documents_search_placeholder),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.screen)
                        .testTag("documents-search"),
            )
            Spacer(Modifier.height(NostosSpacing.small))
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("documents-list"),
                contentPadding =
                    PaddingValues(
                        start = NostosSpacing.screen,
                        end = NostosSpacing.screen,
                        top = NostosSpacing.xSmall,
                        bottom = NostosSpacing.xScreen,
                    ),
            ) {
                if (state.failures.isNotEmpty()) {
                    items(
                        items = state.failures,
                        key = { failure -> "failure-${failure.kind.wire}-${failure.entityId}" },
                    ) { failure ->
                        val message =
                            failure.message
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?: stringResource(R.string.documents_write_refused)
                        HelpNotice(
                            title = message,
                            modifier = Modifier.padding(bottom = NostosSpacing.small),
                            danger = true,
                            actions = {
                                NostosTextAction(
                                    text = stringResource(R.string.action_dismiss),
                                    onClick = { onDismissFailure(failure) },
                                )
                            },
                        )
                    }
                }
                if (state.pendingCount > 0) {
                    item(key = "pending") {
                        QuietNotice(
                            text = stringResource(R.string.documents_pending_notice),
                            modifier = Modifier.padding(bottom = NostosSpacing.small).testTag("documents-pending"),
                        )
                    }
                }
                if (state.offline && !state.isEmpty) {
                    item(key = "offline-notice") {
                        QuietNotice(
                            text = stringResource(R.string.documents_offline_notice),
                            modifier = Modifier.padding(bottom = NostosSpacing.small).testTag("documents-offline"),
                        )
                    }
                }
                when {
                    !state.loaded -> {
                        if (state.loading) {
                            item(key = "loading") {
                                Text(
                                    text = stringResource(R.string.documents_loading),
                                    modifier = Modifier.padding(top = NostosSpacing.large).testTag("documents-loading"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.muted,
                                )
                            }
                        }
                    }

                    state.isEmpty && state.offline -> {
                        item(key = "offline-empty") {
                            EmptyState(
                                title = stringResource(R.string.documents_offline_title),
                                body = stringResource(R.string.documents_offline_body),
                                modifier = Modifier.testTag("documents-offline-empty"),
                            ) {
                                NostosButton(
                                    text = stringResource(R.string.action_try_again),
                                    onClick = onRetry,
                                    style = NostosButtonStyle.Outline,
                                    modifier = Modifier.testTag("documents-retry"),
                                )
                            }
                        }
                    }

                    state.isEmpty && state.searching -> {
                        item(key = "no-matches") {
                            EmptyState(
                                title = stringResource(R.string.documents_no_matches_title),
                                body = stringResource(R.string.documents_no_matches_body),
                                modifier = Modifier.testTag("documents-no-matches"),
                            ) {
                                NostosButton(
                                    text = stringResource(R.string.action_clear_search),
                                    onClick = onClearQuery,
                                    style = NostosButtonStyle.Outline,
                                )
                            }
                        }
                    }

                    state.isEmpty && state.folderId != null -> {
                        item(key = "folder-empty") {
                            EmptyState(
                                title = stringResource(R.string.documents_folder_empty_title),
                                body = stringResource(R.string.documents_folder_empty_body),
                                modifier = Modifier.testTag("documents-folder-empty"),
                            )
                        }
                    }

                    state.isEmpty -> {
                        item(key = "empty") {
                            EmptyState(
                                title = stringResource(R.string.documents_empty_title),
                                body = stringResource(R.string.documents_empty_body),
                                modifier = Modifier.testTag("documents-empty"),
                            )
                        }
                    }

                    else -> {
                        items(
                            items = state.folders,
                            key = { folder -> "folder-${folder.id}" },
                        ) { folder ->
                            FolderRow(folder = folder, onClick = { onOpenFolder(folder.id) })
                        }
                        items(
                            items = state.documents,
                            key = { document -> "document-${document.id}" },
                        ) { document ->
                            DocumentRow(document = document, onClick = { onOpenDocument(document.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    folder: Writing,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = folder.name,
                        onClick = onClick,
                    ).testTag("documents-folder-${folder.id}")
                    .padding(vertical = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_folder),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconMedium),
                tint = colors.muted,
            )
            Spacer(Modifier.width(NostosSpacing.medium))
            Text(
                text = folder.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                painter = painterResource(R.drawable.ic_arrow_right),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.lightText,
            )
        }
        LineDivider()
    }
}

@Composable
private fun DocumentRow(
    document: Writing,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val date = remember(document.updatedAtMillis) { formatDocumentDate(document.updatedAtMillis) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = document.name,
                        onClick = onClick,
                    ).testTag("documents-document-${document.id}")
                    .padding(vertical = NostosSpacing.small),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Text(
                text = document.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.documents_last_changed, date),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        LineDivider()
    }
}

internal fun formatDocumentDate(
    millis: Long,
    locale: Locale = Locale.getDefault(),
): String = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(millis))
