package page.nostos.shared.protocol

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

/**
 * The Android HTTP engine (OkHttp), injected into [NostosApi]. Redirects are
 * followed by the API client's own policy-checked redirect handling, not by
 * OkHttp, so a redirect cannot reach a public plain-HTTP host unnoticed.
 */
fun androidHttpEngine(): HttpClientEngine =
    OkHttp.create {
        config {
            followRedirects(false)
            followSslRedirects(false)
        }
    }

/** The Android engine that shares the app's own OkHttp client. */
fun androidHttpEngine(client: okhttp3.OkHttpClient): HttpClientEngine =
    OkHttp.create {
        preconfigured = client
    }
