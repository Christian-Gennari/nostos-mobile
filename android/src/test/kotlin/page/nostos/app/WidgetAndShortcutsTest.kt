package page.nostos.app

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.widget.ContinueReadingWidgetRenderer
import page.nostos.app.widget.ContinueWidgetBook
import page.nostos.app.widget.ContinueWidgetState
import page.nostos.app.widget.continueWidgetStateFrom
import page.nostos.app.widget.widgetProgressPercent
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.HomeDesk
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WidgetAndShortcutsTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    private fun summary(
        id: String = "019b6f3e-4444-7000-8000-000000000001",
        title: String = "Moby-Dick",
        author: String? = "Herman Melville",
        format: String? = "epub",
        downloaded: Boolean = true,
        progress: Double = 42.4,
    ): BookSummary =
        BookSummary(
            id = id,
            workId = "work-1",
            type = BookType.Ebook,
            title = title,
            author = author,
            series = null,
            coverVersion = null,
            hasFile = true,
            downloaded = downloaded,
            readingStatus = ReadingStatus.Reading,
            progressPercent = progress,
            location = null,
            lastReadAtMillis = 1_000L,
            favourite = false,
            rating = 0,
            format = format,
        )

    @Test
    fun widgetStateFormatsProgressAndFallsBackToEmpty() {
        assertEquals(0, widgetProgressPercent(-4.0))
        assertEquals(42, widgetProgressPercent(42.4))
        assertEquals(100, widgetProgressPercent(140.0))
        assertEquals(ContinueWidgetState.Empty, continueWidgetStateFrom(null))
        assertEquals(ContinueWidgetState.Empty, continueWidgetStateFrom(HomeDesk(current = null, open = emptyList())))

        val reading = continueWidgetStateFrom(HomeDesk(current = summary(), open = emptyList()))
        assertTrue(reading is ContinueWidgetState.Reading)
        val book = (reading as ContinueWidgetState.Reading).book
        assertEquals("Moby-Dick", book.title)
        assertEquals("Herman Melville", book.author)
        assertEquals(42, book.progressPercent)
        assertEquals("epub", book.format)
        assertTrue(book.downloaded)
    }

    @Test
    fun widgetRendersReadingAndEmptyStates() {
        val reading =
            ContinueReadingWidgetRenderer.buildViews(
                context,
                ContinueWidgetState.Reading(
                    ContinueWidgetBook(
                        bookId = "book-1",
                        title = "Moby-Dick",
                        author = "Herman Melville",
                        progressPercent = 42,
                        format = "epub",
                        downloaded = true,
                    ),
                ),
            )
        val readingRoot: View = reading.apply(context, FrameLayout(context))
        assertEquals("Moby-Dick", readingRoot.findViewById<TextView>(R.id.widget_book_title).text.toString())
        assertEquals("Herman Melville", readingRoot.findViewById<TextView>(R.id.widget_book_author).text.toString())
        assertEquals(
            context.getString(R.string.widget_progress_read, 42),
            readingRoot.findViewById<TextView>(R.id.widget_progress).text.toString(),
        )
        assertEquals(View.VISIBLE, readingRoot.findViewById<View>(R.id.widget_reading_group).visibility)
        assertEquals(View.GONE, readingRoot.findViewById<View>(R.id.widget_empty_group).visibility)
        assertEquals(
            context.getString(R.string.widget_quick_note),
            readingRoot.findViewById<TextView>(R.id.widget_quick_note).text.toString(),
        )

        val empty = ContinueReadingWidgetRenderer.buildViews(context, ContinueWidgetState.Empty)
        val emptyRoot: View = empty.apply(context, FrameLayout(context))
        assertEquals(View.GONE, emptyRoot.findViewById<View>(R.id.widget_reading_group).visibility)
        assertEquals(View.VISIBLE, emptyRoot.findViewById<View>(R.id.widget_empty_group).visibility)
    }

    @Test
    fun shortcutGenerationBuildsContinueShortcutAndParsesEveryIntent() {
        val book = summary()
        val shortcut = AppShortcuts.buildContinueShortcut(context, book)
        assertEquals(AppShortcuts.DYNAMIC_CONTINUE_ID, shortcut.id)
        assertEquals(context.getString(R.string.shortcut_continue_short, "Moby-Dick"), shortcut.shortLabel.toString())
        assertNotNull(shortcut.intent)
        val parsed = parseAppLaunchTarget(shortcut.intent)
        assertEquals(AppLaunchTarget.ContinueBook(book.id, "epub", true), parsed)

        val notDownloaded = summary(downloaded = false)
        val parsedUnopened =
            parseAppLaunchTarget(
                AppShortcuts.continueBookIntent(context, notDownloaded.id, notDownloaded.format, notDownloaded.downloaded),
            )
        assertEquals(AppLaunchTarget.ContinueBook(notDownloaded.id, "epub", false), parsedUnopened)
        val paper = summary(format = null, downloaded = false)
        val parsedPaper =
            parseAppLaunchTarget(
                AppShortcuts.continueBookIntent(context, paper.id, paper.format, paper.downloaded),
            )
        assertEquals(AppLaunchTarget.ContinueBook(paper.id, null, false), parsedPaper)

        assertEquals(AppLaunchTarget.QuickNote, parseAppLaunchTarget(AppShortcuts.quickNoteIntent(context)))
        assertEquals(AppLaunchTarget.Search, parseAppLaunchTarget(AppShortcuts.searchIntent(context)))
        val missingBook =
            android.content
                .Intent(context, MainActivity::class.java)
                .setAction(AppShortcuts.ACTION_CONTINUE_READING)
        assertEquals(AppLaunchTarget.None, parseAppLaunchTarget(missingBook))
        assertEquals(
            AppLaunchTarget.None,
            parseAppLaunchTarget(android.content.Intent(context, MainActivity::class.java).setAction("unknown")),
        )
        assertEquals(AppLaunchTarget.None, parseAppLaunchTarget(null))
    }

    @Test
    fun dynamicContinueShortcutFollowsTheCurrentBook() {
        val manager = context.getSystemService(android.content.pm.ShortcutManager::class.java)
        if (manager != null) {
            AppShortcuts.updateDynamicShortcut(context, summary())
            val continueShortcut = manager.dynamicShortcuts.firstOrNull { it.id == AppShortcuts.DYNAMIC_CONTINUE_ID }
            assertNotNull("dynamic shortcut should exist", continueShortcut)
            assertEquals("Continue: Moby-Dick", continueShortcut!!.shortLabel.toString())
            AppShortcuts.updateDynamicShortcut(context, null)
            assertTrue(
                manager.dynamicShortcuts.none { it.id == AppShortcuts.DYNAMIC_CONTINUE_ID },
            )
        }
    }

    @Test
    fun staticShortcutsDeclareQuickNoteAndSearch() {
        val parser = context.resources.getXml(R.xml.shortcuts)
        val ids = mutableListOf<String>()
        val actions = mutableListOf<String>()
        try {
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "shortcut" -> ids += parser.getAttributeValue(ANDROID_NS, "shortcutId")
                        "intent" -> actions += parser.getAttributeValue(ANDROID_NS, "action")
                    }
                }
                event = parser.next()
            }
        } finally {
            parser.close()
        }
        assertEquals(listOf("quick_note", "search"), ids)
        assertEquals(listOf(AppShortcuts.ACTION_QUICK_NOTE, AppShortcuts.ACTION_SEARCH), actions)
        assertEquals(listOf("quick_note", "search"), AppShortcuts.staticShortcutIds())
        assertFalse(AppShortcuts.quickNoteIntent(context).action.isNullOrBlank())
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
