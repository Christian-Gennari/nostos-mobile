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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import page.nostos.app.NostosApplication
import page.nostos.app.R
import page.nostos.app.data.displayNameOf
import page.nostos.app.data.wrapWithAppLanguage
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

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
        val fallbackName =
            intent
                ?.getCharSequenceExtra(Intent.EXTRA_TITLE)
                ?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        val displayName = displayNameOf(contentResolver, uri) ?: fallbackName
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
                    AddFileBookHost(
                        container = container,
                        uri = uri,
                        displayName = displayName,
                        mimeType = intent?.type,
                        title = stringResource(R.string.share_file_title),
                        onBack = { finish() },
                        onAdded = { finish() },
                    )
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
