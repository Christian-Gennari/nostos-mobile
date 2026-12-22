package page.nostos.shared.store

import androidx.room.Room

/** Opens the local database at [path]. */
fun openNostosDatabase(path: String): NostosDatabase =
    Room
        .databaseBuilder<NostosDatabase>(name = path)
        .configureNostosDatabase()
        .build()
