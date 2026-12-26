package page.nostos.app.ui.capture

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import page.nostos.app.NostosApplication
import page.nostos.app.R
import page.nostos.app.data.BookFileMetadata
import page.nostos.app.data.BookMetadataReader
import page.nostos.app.data.SharedFileKind
import page.nostos.app.data.StagedSharedFile
import page.nostos.app.data.classifySharedFile
import page.nostos.app.data.displayNameOf
import page.nostos.app.data.stageSharedFile
import page.nostos.app.data.wrapWithAppLanguage
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import java.io.File

/**
 * The system share target: text opens the quick note prefilled, and shared
 * EPUB/PDF files are copied to private staging storage at once, then queued
 * for offline book creation and resumable upload.
 */
class ShareReceiveActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.wrapWithAppLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as NostosApplication).container
        val intent = intent
        val text = shareText(intent)
        val stream = shareStream(intent)
        if (text != null) {
            setContent {
                val theme by container.themeStore.themeMode.collectAsStateWithLifecycle()
                NostosTheme(themeMode = theme) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(NostosTheme.colors.background)
                                .safeDrawingPadding(),
                    ) {
                        CaptureHost(
                            container = container,
                            initialText = text,
                            onBack = { finish() },
                            onSaved = { finish() },
                        )
                    }
                }
            }
            return
        }
        if (stream != null) {
            setFileContent(container, intent, stream)
            return
        }
        setContent {
            val theme by container.themeStore.themeMode.collectAsStateWithLifecycle()
            NostosTheme(themeMode = theme) {
                ShareMessageScreen(
                    title = stringResource(R.string.share_unsupported_title),
                    body = stringResource(R.string.share_unsupported_body),
                    onClose = { finish() },
                )
            }
        }
    }

    private fun setFileContent(
        container: page.nostos.app.AppContainer,
        intent: Intent?,
        uri: Uri,
    ) {
        val resolver = contentResolver
        val mimeType = intent?.type
        val fallbackName =
            intent
                ?.getCharSequenceExtra(Intent.EXTRA_TITLE)
                ?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        val displayName = displayNameOf(resolver, uri) ?: fallbackName
        val kind = classifySharedFile(mimeType, displayName)
        setContent {
            val theme by container.themeStore.themeMode.collectAsStateWithLifecycle()
            NostosTheme(themeMode = theme) {
                var staged by remember { mutableStateOf<StagedSharedFile?>(null) }
                var metadata by remember { mutableStateOf(BookFileMetadata()) }
                var loading by remember { mutableStateOf(true) }
                var failed by remember { mutableStateOf(kind == null) }
                val scope = rememberCoroutineScope()
                androidx.compose.runtime.LaunchedEffect(uri) {
                    if (kind == null) {
                        loading = false
                        return@LaunchedEffect
                    }
                    val result =
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val stagedFile = stageSharedFile(applicationContext, uri, displayName, mimeType)
                                if (stagedFile != null) {
                                    val read = BookMetadataReader.read(File(stagedFile.stagingPath), stagedFile.kind)
                                    stagedFile to read
                                } else {
                                    null
                                }
                            }
                        }.getOrNull()
                    if (result == null) {
                        failed = true
                    } else {
                        staged = result.first
                        metadata = result.second
                    }
                    loading = false
                }
                val ready = staged
                when {
                    loading -> {
                        ShareFilePreparing(onClose = { finish() })
                    }

                    failed || ready == null || kind == null -> {
                        ShareMessageScreen(
                            title = stringResource(R.string.share_file_failed_title),
                            body = stringResource(R.string.share_file_failed_body),
                            onClose = { finish() },
                        )
                    }

                    else -> {
                        ShareFileForm(
                            staged = ready,
                            kind = kind,
                            metadata = metadata,
                            onAdd = { title, author, isbn ->
                                scope.launch {
                                    val localId =
                                        container.runInAppScope {
                                            container.captureRepository.addSharedFileBook(
                                                title = title,
                                                author = author,
                                                isbn = isbn,
                                                format = ready.kind.format,
                                                mediaType = ready.kind.mediaType,
                                                localFilePath = ready.stagingPath,
                                                fileName = ready.fileName,
                                                contentType = ready.kind.contentType,
                                                totalBytes = ready.totalBytes,
                                                sha256 = ready.sha256,
                                            )
                                        }
                                    container.enqueueBookUpload(localId)
                                    container.requestCaptureSync()
                                    finish()
                                }
                            },
                            onCancel = {
                                runCatching { File(ready.stagingPath).delete() }
                                finish()
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun shareText(intent: Intent?): String? {
    if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
        val raw =
            intent
                .getCharSequenceExtra(Intent.EXTRA_TEXT)
                ?.toString()
                ?.trim()
                .orEmpty()
        val subject =
            intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.trim()
                ?: intent.getCharSequenceExtra(Intent.EXTRA_TITLE)?.toString()?.trim()
        val combined =
            when {
                raw.isEmpty() && !subject.isNullOrEmpty() -> subject
                raw.isNotEmpty() && !subject.isNullOrEmpty() && !raw.contains(subject) -> "$subject\n\n$raw"
                else -> raw
            }
        if (combined.isNotEmpty()) return combined
    }
    return null
}

private fun shareStream(intent: Intent?): Uri? {
    if (intent?.action != Intent.ACTION_SEND) return null
    val extra = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
    if (extra != null) return extra
    val clip = intent.clipData ?: return null
    if (clip.itemCount > 0) return clip.getItemAt(0).uri
    return null
}

@Composable
private fun ShareFilePreparing(onClose: () -> Unit) {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xSmall),
        ) {
            BackButton(onClick = onClose)
            ScreenTitle(text = stringResource(R.string.share_file_title))
            Spacer(Modifier.height(NostosSpacing.large))
            Text(
                text = stringResource(R.string.share_file_preparing),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun ShareMessageScreen(
    title: String,
    body: String,
    onClose: () -> Unit,
) {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xSmall),
        ) {
            BackButton(onClick = onClose)
            ScreenTitle(text = title)
            Spacer(Modifier.height(NostosSpacing.large))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.large))
            NostosButton(
                text = stringResource(R.string.share_close),
                onClick = onClose,
                style = NostosButtonStyle.Outline,
            )
        }
    }
}

@Composable
private fun ShareFileForm(
    staged: StagedSharedFile,
    kind: SharedFileKind,
    metadata: BookFileMetadata,
    onAdd: (String, String?, String?) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = NostosTheme.colors
    var title by remember(staged.stagingPath) {
        mutableStateOf(metadata.title ?: BookMetadataReader.titleFromFileName(staged.fileName))
    }
    var author by remember(staged.stagingPath) { mutableStateOf(metadata.author.orEmpty()) }
    var isbn by remember(staged.stagingPath) { mutableStateOf("") }
    var error by remember(staged.stagingPath) { mutableStateOf(false) }
    var submitting by remember(staged.stagingPath) { mutableStateOf(false) }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .safeDrawingPadding()
                .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.xScreen),
        ) {
            BackButton(onClick = onCancel)
            ScreenTitle(text = stringResource(R.string.share_file_title))
            Spacer(Modifier.height(NostosSpacing.small))
            Text(
                text = staged.fileName,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Text(
                text =
                    stringResource(
                        when (kind) {
                            SharedFileKind.Epub -> R.string.share_format_epub
                            SharedFileKind.Pdf -> R.string.share_format_pdf
                            SharedFileKind.Mp3, SharedFileKind.M4a, SharedFileKind.M4b -> R.string.book_type_audiobook
                        },
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            Text(
                text = stringResource(R.string.share_file_offline_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.large))
            NostosTextField(
                value = title,
                onValueChange = {
                    title = it
                    error = false
                },
                label = stringResource(R.string.capture_book_title_label),
                isError = error,
            )
            if (error) {
                Text(
                    text = stringResource(R.string.capture_book_title_required),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                )
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosTextField(
                value = author,
                onValueChange = { author = it },
                label = stringResource(R.string.capture_book_author_label),
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosTextField(
                value = isbn,
                onValueChange = { isbn = it },
                label = stringResource(R.string.capture_isbn_label),
            )
            Spacer(Modifier.height(NostosSpacing.xLarge))
            NostosButton(
                text = stringResource(R.string.share_file_add),
                enabled = !submitting,
                onClick = {
                    if (submitting) return@NostosButton
                    if (title.isBlank()) {
                        error = true
                    } else {
                        submitting = true
                        onAdd(
                            title.trim(),
                            author.trim().takeIf { it.isNotEmpty() },
                            isbn.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                },
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.action_cancel),
                onClick = onCancel,
                style = NostosButtonStyle.Quiet,
            )
        }
    }
}
