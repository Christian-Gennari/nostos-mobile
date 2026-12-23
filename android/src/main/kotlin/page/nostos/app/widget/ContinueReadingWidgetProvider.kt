package page.nostos.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import page.nostos.app.AppShortcuts
import page.nostos.app.NostosApplication
import page.nostos.app.R

/** Home-screen widget showing the current book and a Quick note action. */
class ContinueReadingWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val container = (context.applicationContext as? NostosApplication)?.container
        val state = container?.widgetState?.value ?: ContinueWidgetState.Empty
        ContinueReadingWidgetRenderer.bind(context, appWidgetManager, appWidgetIds, state)
    }

    companion object {
        fun componentName(context: Context): ComponentName = ComponentName(context, ContinueReadingWidgetProvider::class.java)

        /** Refreshes every placed widget with [state]. */
        fun refresh(
            context: Context,
            state: ContinueWidgetState,
        ) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(componentName(context))
            if (ids.isEmpty()) return
            ContinueReadingWidgetRenderer.bind(context, manager, ids, state)
        }
    }
}

/** Pure RemoteViews binding shared by widget updates and tests. */
object ContinueReadingWidgetRenderer {
    fun bind(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray,
        state: ContinueWidgetState,
    ) {
        for (widgetId in widgetIds) {
            manager.updateAppWidget(widgetId, buildViews(context, state))
        }
    }

    fun buildViews(
        context: Context,
        state: ContinueWidgetState,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.continue_reading_widget)
        val quickNote = AppShortcuts.quickNoteIntent(context)
        val quickPending =
            PendingIntent.getActivity(
                context,
                REQUEST_QUICK_NOTE,
                quickNote,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        views.setOnClickPendingIntent(R.id.widget_quick_note, quickPending)
        when (state) {
            ContinueWidgetState.Empty -> {
                views.setViewVisibility(R.id.widget_reading_group, View.GONE)
                views.setViewVisibility(R.id.widget_empty_group, View.VISIBLE)
            }

            is ContinueWidgetState.Reading -> {
                val book = state.book
                views.setViewVisibility(R.id.widget_reading_group, View.VISIBLE)
                views.setViewVisibility(R.id.widget_empty_group, View.GONE)
                views.setTextViewText(R.id.widget_book_title, book.title)
                if (book.author.isNullOrBlank()) {
                    views.setViewVisibility(R.id.widget_book_author, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_book_author, View.VISIBLE)
                    views.setTextViewText(R.id.widget_book_author, book.author)
                }
                views.setTextViewText(
                    R.id.widget_progress,
                    context.getString(R.string.widget_progress_read, book.progressPercent),
                )
                views.setProgressBar(R.id.widget_progress_bar, 100, book.progressPercent, false)
                val continueIntent =
                    AppShortcuts.continueBookIntent(
                        context = context,
                        bookId = book.bookId,
                        format = book.format,
                        downloaded = book.downloaded,
                    )
                val continuePending =
                    PendingIntent.getActivity(
                        context,
                        REQUEST_CONTINUE,
                        continueIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                views.setOnClickPendingIntent(R.id.widget_continue, continuePending)
                views.setOnClickPendingIntent(R.id.widget_book_title, continuePending)
            }
        }
        return views
    }

    private const val REQUEST_CONTINUE = 2101
    private const val REQUEST_QUICK_NOTE = 2102
}
