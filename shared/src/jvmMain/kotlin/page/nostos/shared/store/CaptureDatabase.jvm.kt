package page.nostos.shared.store

import androidx.room.Room

/** Opens the capture database at [path]. */
fun openCaptureDatabase(path: String): CaptureDatabase =
    Room
        .databaseBuilder<CaptureDatabase>(name = path)
        .configureCaptureDatabase()
        .build()
