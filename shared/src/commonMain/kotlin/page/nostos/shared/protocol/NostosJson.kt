package page.nostos.shared.protocol

import kotlinx.serialization.json.Json

/** The JSON settings for every Nostos wire type: unknown fields are ignored. */
val NostosJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
        isLenient = false
    }
