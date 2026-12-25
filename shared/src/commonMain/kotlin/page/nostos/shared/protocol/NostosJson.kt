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

/** For the few request bodies that must carry an explicit `null` field. */
internal val NostosExplicitNullsJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = true
        encodeDefaults = true
        isLenient = false
    }
