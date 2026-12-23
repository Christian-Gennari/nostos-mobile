package page.nostos.shared.store

import android.content.Context
import androidx.room.Room
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

/** Opens the capture database in the app's database folder. */
fun openCaptureDatabase(
    context: Context,
    name: String = CaptureDatabase.DATABASE_NAME,
    driver: SQLiteDriver = BundledSQLiteDriver(),
): CaptureDatabase =
    Room
        .databaseBuilder<CaptureDatabase>(context.applicationContext, name)
        .configureCaptureDatabase(driver)
        .build()
