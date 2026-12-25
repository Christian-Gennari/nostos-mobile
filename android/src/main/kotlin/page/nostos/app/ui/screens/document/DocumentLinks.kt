package page.nostos.app.ui.screens.document

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri

/**
 * The web app's route for one document in the Writing Studio. The token is
 * never part of the URL; the browser tab uses its own signed-in session.
 */
fun writingStudioUrl(
    origin: String,
    writingId: String,
): String = "${origin.trimEnd('/')}/studio?writingId=${Uri.encode(writingId)}"

/** Opens an external document link in a Custom Tab, falling back to the default browser. */
fun openDocumentWebPage(
    context: Context,
    url: String,
): Boolean {
    val uri = url.toUri()
    try {
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
        return true
    } catch (_: ActivityNotFoundException) {
        // Fall through to the plain browser.
    } catch (_: RuntimeException) {
        // Some browsers refuse the custom tab intent; try a plain VIEW intent.
    }
    return try {
        val fallback =
            Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
        context.startActivity(fallback)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
