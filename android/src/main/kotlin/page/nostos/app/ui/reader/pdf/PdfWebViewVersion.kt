package page.nostos.app.ui.reader.pdf

import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * The minimum Android System WebView major version for the bundled pdf.js
 * legacy (es5) build. WebViews older than this cannot run the reader.
 */
object PdfWebViewVersion {
    /** Android System WebView 80 is the oldest version the legacy build ran on in the spike. */
    const val MIN_MAJOR = 80

    private val chromeVersion = Regex("Chrome/(\\d+)")

    /** Parses the Chrome major version from a WebView user agent, or null when absent. */
    fun parseMajor(userAgent: String?): Int? =
        userAgent
            ?.let { chromeVersion.find(it) }
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()

    /** Whether [major] is a WebView version that can run the PDF reader. */
    fun isSupported(major: Int?): Boolean = major != null && major >= MIN_MAJOR

    /** Reads the installed Android System WebView major version, or null when it cannot be read. */
    fun currentMajor(context: Context): Int? {
        val fromUserAgent =
            runCatching { parseMajor(WebSettings.getDefaultUserAgent(context)) }.getOrNull()
        if (fromUserAgent != null) return fromUserAgent
        return runCatching {
            WebView
                .getCurrentWebViewPackage()
                ?.versionName
                ?.substringBefore('.')
                ?.toIntOrNull()
        }.getOrNull()
    }
}
