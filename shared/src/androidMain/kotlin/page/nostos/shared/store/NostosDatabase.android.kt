package page.nostos.shared.store

import android.content.Context
import androidx.room.Room

/** Opens the local database in the app's database folder. */
fun openNostosDatabase(
    context: Context,
    name: String = "nostos.db",
): NostosDatabase =
    Room
        .databaseBuilder<NostosDatabase>(context.applicationContext, name)
        .configureNostosDatabase()
        .build()
