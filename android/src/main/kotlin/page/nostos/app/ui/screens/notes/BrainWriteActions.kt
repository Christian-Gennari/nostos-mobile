package page.nostos.app.ui.screens.notes

import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ServerFeatures

/**
 * The server write actions for topics and topic kinds. The ViewModel owns the
 * optimistic state updates and navigation; these lambdas only reach the
 * repository, so tests can substitute a fake without a database.
 */
data class BrainWriteActions(
    val renameTopic: suspend (id: String, name: String) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
    },
    val mergeTopic: suspend (id: String, targetId: String) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
    },
    val deleteTopic: suspend (id: String) -> Boolean = { false },
    val setDescription: suspend (id: String, text: String?) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
    },
    val setKind: suspend (ids: List<String>, kindId: String?) -> LibraryWriteResult = { _, _ ->
        LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
    },
    val clearFailure: suspend (kind: LibraryWriteKind, entityId: String) -> Unit = { _, _ -> },
)
