package page.nostos.app.ui.reader

import android.app.Activity
import android.content.Intent
import page.nostos.app.AppContainer
import page.nostos.app.AppShortcuts
import page.nostos.app.MainActivity
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LocalFileState

/**
 * Opens another edition from a reader Activity after a switch-edition choice.
 * Uses the shared edition handoff ([AppContainer.continueInEdition]) and the
 * app's reader, player and book-page entry points.
 */
object EditionSwitchLauncher {
    /**
     * Maps the place into the target edition and opens it.
     * Returns [SwitchEditionOutcome.PlaceNotFound] when the place cannot be
     * mapped, so the dialog can offer to open where the reader left off.
     */
    suspend fun switchFromReader(
        activity: Activity,
        container: AppContainer,
        sourceBookId: String,
        targetId: String,
        openIntent: ReaderOpenIntent = ReaderOpenIntent.CONTINUE,
    ): SwitchEditionOutcome {
        val lookup = openIntent == ReaderOpenIntent.LOOKUP
        val handoff =
            container.continueInEdition(sourceBookId, targetId, lookupMode = lookup)
                ?: return SwitchEditionOutcome.PlaceNotFound
        return if (
            openTarget(
                activity = activity,
                container = container,
                targetId = handoff.targetBookId,
                targetType = handoff.targetType,
                openIntent = openIntent,
                lookup = lookup,
                lookupLocator = handoff.locator,
                lookupPercent = handoff.percent,
                lookupPositionSeconds = handoff.positionSeconds,
            )
        ) {
            SwitchEditionOutcome.Opened
        } else {
            SwitchEditionOutcome.OpenFailed
        }
    }

    /** Opens the target edition where it was left, without moving its place. */
    suspend fun openWhereLeftFromReader(
        activity: Activity,
        container: AppContainer,
        targetId: String,
        openIntent: ReaderOpenIntent = ReaderOpenIntent.CONTINUE,
    ) {
        val target = container.libraryRepository.book(targetId) ?: return
        openTarget(
            activity = activity,
            container = container,
            targetId = targetId,
            targetType = target.type,
            openIntent = openIntent,
            lookup = openIntent == ReaderOpenIntent.LOOKUP,
        )
    }

    private suspend fun openTarget(
        activity: Activity,
        container: AppContainer,
        targetId: String,
        targetType: BookType?,
        openIntent: ReaderOpenIntent,
        lookup: Boolean = false,
        lookupLocator: String? = null,
        lookupPercent: Double? = null,
        lookupPositionSeconds: Double? = null,
    ): Boolean {
        val target = container.libraryRepository.book(targetId)
        val type = targetType ?: target?.type
        if (type == BookType.Audiobook) {
            container.requestPlayer(
                targetId,
                openIntent,
                startSeconds = if (lookup) lookupPositionSeconds else null,
            )
            activity.startActivity(
                Intent(activity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            activity.finish()
            return true
        }
        val format = target?.format
        val local = container.libraryRepository.localFile(targetId)
        if (target != null && local?.state == LocalFileState.Done && ReaderLauncher.isSupportedFormat(format)) {
            val opened =
                ReaderLauncher.open(
                    context = activity,
                    bookId = targetId,
                    format = format,
                    openIntent = openIntent,
                    lookupLocator = if (lookup) lookupLocator else null,
                    lookupPercent = if (lookup) lookupPercent else null,
                )
            if (opened) {
                activity.finish()
                return true
            }
        }
        activity.startActivity(
            AppShortcuts.continueBookIntent(
                context = activity,
                bookId = targetId,
                format = format,
                downloaded = false,
                openIntent = openIntent,
            ),
        )
        activity.finish()
        return true
    }
}
