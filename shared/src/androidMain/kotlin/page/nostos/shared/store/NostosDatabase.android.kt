package page.nostos.shared.store

import android.content.Context
import androidx.room.Room
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

/**
 * Opens the local database in the app's database folder. Tests may pass a
 * host SQLite driver (Robolectric cannot load the Android native library).
 */
fun openNostosDatabase(
    context: Context,
    name: String = "nostos.db",
    driver: SQLiteDriver = BundledSQLiteDriver(),
): NostosDatabase =
    Room
        .databaseBuilder<NostosDatabase>(context.applicationContext, name)
        .configureNostosDatabase(driver)
        .build()
