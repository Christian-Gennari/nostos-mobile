package page.nostos.app.ui.reader.epub

import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem

/**
 * Suppresses Android's floating selection menu. The Nostos selection bar is
 * drawn by Compose at a position computed to stay clear of the selected words.
 */
class NostosSelectionActionModeCallback(
    private val onSelectionModeStarted: () -> Unit,
    private val onSelectionModeEnded: () -> Unit,
) : ActionMode.Callback {
    override fun onCreateActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        onSelectionModeStarted()
        return true
    }

    override fun onPrepareActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        menu.clear()
        runCatching { mode.hide(0L) }
        return true
    }

    override fun onActionItemClicked(
        mode: ActionMode,
        item: MenuItem,
    ): Boolean = false

    override fun onDestroyActionMode(mode: ActionMode) {
        onSelectionModeEnded()
    }
}
