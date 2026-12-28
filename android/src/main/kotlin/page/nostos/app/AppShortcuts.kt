package page.nostos.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import page.nostos.app.ui.reader.ReaderLauncher
import page.nostos.shared.repository.BookSummary

/** Launch target parsed from a widget tap, shortcut or deep-link intent. */
sealed interface AppLaunchTarget {
    data object None : AppLaunchTarget

    data object QuickNote : AppLaunchTarget

    data object Search : AppLaunchTarget

    data class ContinueBook(
        val bookId: String,
        val format: String?,
        val openReader: Boolean,
        val openIntent: page.nostos.app.ui.reader.ReaderOpenIntent =
            page.nostos.app.ui.reader.ReaderOpenIntent.CONTINUE,
    ) : AppLaunchTarget
}

/** Intent actions and extras shared by the widget, shortcuts and MainActivity. */
object AppShortcuts {
    const val ACTION_CONTINUE_READING = "page.nostos.app.action.CONTINUE_READING"
    const val ACTION_QUICK_NOTE = "page.nostos.app.action.QUICK_NOTE"
    const val ACTION_SEARCH = "page.nostos.app.action.SEARCH"
    const val EXTRA_BOOK_ID = "page.nostos.app.extra.BOOK_ID"
    const val EXTRA_FORMAT = "page.nostos.app.extra.FORMAT"
    const val EXTRA_OPEN_READER = "page.nostos.app.extra.OPEN_READER"
    const val DYNAMIC_CONTINUE_ID = "continue_reading"
    const val STATIC_QUICK_NOTE_ID = "quick_note"
    const val STATIC_SEARCH_ID = "search"

    fun launchFlags(): Int =
        Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP

    fun quickNoteIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_QUICK_NOTE)
            .addFlags(launchFlags())

    fun searchIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_SEARCH)
            .addFlags(launchFlags())

    fun continueBookIntent(
        context: Context,
        bookId: String,
        format: String? = null,
        downloaded: Boolean = false,
        annotationId: String? = null,
        openIntent: page.nostos.app.ui.reader.ReaderOpenIntent =
            if (annotationId != null) {
                page.nostos.app.ui.reader.ReaderOpenIntent.LOOKUP
            } else {
                page.nostos.app.ui.reader.ReaderOpenIntent.CONTINUE
            },
    ): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_CONTINUE_READING)
            .putExtra(EXTRA_BOOK_ID, bookId)
            .putExtra(EXTRA_FORMAT, format)
            .putExtra(EXTRA_OPEN_READER, downloaded && ReaderLauncher.isSupportedFormat(format))
            .putExtra(ReaderLauncher.EXTRA_ANNOTATION_ID, annotationId)
            .putExtra(ReaderLauncher.EXTRA_OPEN_INTENT, openIntent.wire)
            .addFlags(launchFlags())

    /** The dynamic "Continue: <Title>" shortcut for the current book. */
    fun buildContinueShortcut(
        context: Context,
        book: BookSummary,
    ): ShortcutInfo {
        val intent =
            continueBookIntent(
                context = context,
                bookId = book.id,
                format = book.format,
                downloaded = book.downloaded,
            )
        return ShortcutInfo
            .Builder(context, DYNAMIC_CONTINUE_ID)
            .setShortLabel(context.getString(R.string.shortcut_continue_short, book.title))
            .setLongLabel(context.getString(R.string.shortcut_continue_long, book.title))
            .setIcon(Icon.createWithResource(context, R.drawable.ic_book))
            .setIntent(intent)
            .build()
    }

    /** Keeps the single dynamic continue-reading shortcut in step with the current book. */
    fun updateDynamicShortcut(
        context: Context,
        book: BookSummary?,
    ) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        runCatching {
            if (book == null) {
                manager.removeDynamicShortcuts(listOf(DYNAMIC_CONTINUE_ID))
            } else {
                manager.setDynamicShortcuts(listOf(buildContinueShortcut(context, book)))
            }
        }
    }

    /** Static shortcuts declared in `res/xml/shortcuts.xml` as component names. */
    fun staticShortcutIds(): List<String> = listOf(STATIC_QUICK_NOTE_ID, STATIC_SEARCH_ID)

    fun quickNoteComponent(context: Context): ComponentName = ComponentName(context, MainActivity::class.java)
}

/** Reads the launch target from an intent; unknown actions and missing ids return None. */
fun parseAppLaunchTarget(intent: Intent?): AppLaunchTarget {
    if (intent == null) return AppLaunchTarget.None
    return when (intent.action) {
        AppShortcuts.ACTION_QUICK_NOTE -> {
            AppLaunchTarget.QuickNote
        }

        AppShortcuts.ACTION_SEARCH -> {
            AppLaunchTarget.Search
        }

        AppShortcuts.ACTION_CONTINUE_READING -> {
            val bookId =
                intent.getStringExtra(AppShortcuts.EXTRA_BOOK_ID)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return AppLaunchTarget.None
            AppLaunchTarget.ContinueBook(
                bookId = bookId,
                format = intent.getStringExtra(AppShortcuts.EXTRA_FORMAT),
                openReader = intent.getBooleanExtra(AppShortcuts.EXTRA_OPEN_READER, false),
                openIntent = ReaderLauncher.readOpenIntent(intent),
            )
        }

        else -> {
            AppLaunchTarget.None
        }
    }
}
