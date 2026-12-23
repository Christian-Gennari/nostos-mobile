package page.nostos.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context

/**
 * Small seam between [page.nostos.app.AppContainer] and the app widget
 * provider, so widget updates from repository flows are one call.
 */
object WidgetUpdater {
    fun refresh(
        context: Context,
        state: ContinueWidgetState,
    ) {
        ContinueReadingWidgetProvider.refresh(context, state)
    }

    fun bind(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray,
        state: ContinueWidgetState,
    ) {
        ContinueReadingWidgetRenderer.bind(context, manager, widgetIds, state)
    }
}
