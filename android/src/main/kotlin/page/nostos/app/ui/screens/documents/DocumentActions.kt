package page.nostos.app.ui.screens.documents

import androidx.compose.runtime.compositionLocalOf

/**
 * The Writing Studio actions any screen may offer. The app shell provides
 * them; a screen rendered on its own in a test gets the safe defaults (no
 * Documents entry, no keep action), so nothing appears without the feature.
 */
data class DocumentActions(
    /** True when the server advertises `writings`. */
    val showDocuments: Boolean = false,
    val onOpenDocuments: () -> Unit = {},
    val onOpenDocument: (String) -> Unit = {},
    /** Opens the "Keep in a document" sheet for these note ids, or null when hidden. */
    val onKeepNotes: ((List<String>) -> Unit)? = null,
)

val LocalDocumentActions = compositionLocalOf { DocumentActions() }
