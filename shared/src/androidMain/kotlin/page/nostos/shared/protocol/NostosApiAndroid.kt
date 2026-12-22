package page.nostos.shared.protocol

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

/** The Android HTTP engine (OkHttp), injected into [NostosApi]. */
fun androidHttpEngine(): HttpClientEngine = OkHttp.create {}
