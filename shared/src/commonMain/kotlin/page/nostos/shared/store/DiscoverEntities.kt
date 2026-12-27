package page.nostos.shared.store

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One cached Discover answer for a mood, stored as the server's snake_case JSON. */
@Entity(tableName = "discover_snapshots")
internal data class DiscoverSnapshotEntity(
    @PrimaryKey val mood: String,
    val seed: Int,
    val payloadJson: String,
    val fetchedAtMillis: Long,
)

/** The last known Discover tuning preferences. There is one row, with id 1. */
@Entity(tableName = "discover_preferences")
internal data class DiscoverPreferencesEntity(
    @PrimaryKey val id: Int = 1,
    val useLibrary: Boolean,
    val useNotes: Boolean,
    val includeShelves: Boolean,
    val instantOnly: Boolean,
    val includeAudio: Boolean,
    val excludedCollectionIdsJson: String,
    val dismissedCount: Int,
    val updatedAtMillis: Long,
)

/** One queued Discover tuning, dismissal or reset write waiting for the server. */
@Entity(
    tableName = "discover_outbox",
    primaryKeys = ["kind", "entityId"],
)
internal data class DiscoverOutboxEntity(
    val kind: String,
    val entityId: String,
    val payload: String? = null,
    val generation: Long,
    val queuedAtMillis: Long,
)

internal object DiscoverOutboxKinds {
    const val PREFERENCES = "PREFERENCES"
    const val DISMISS = "DISMISS"
    const val RESET = "RESET"

    const val PREFERENCES_ENTITY_ID = "preferences"
    const val RESET_ENTITY_ID = "reset"
}
