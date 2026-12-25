package page.nostos.app.ui.reader.pdf

import java.util.Locale

/** How a fixed-layout PDF advances as the reader scrolls (the web's scroll modes). */
enum class PdfScrollMode(
    val storageValue: String,
) {
    Scroll("scroll"),
    Page("page"),
    ;

    companion object {
        fun fromStorage(value: String?): PdfScrollMode =
            when (value?.trim()?.lowercase(Locale.ROOT)) {
                "page" -> Page
                else -> Scroll
            }
    }
}

/**
 * The render scale of a PDF page: one of the web's named fits, or an explicit
 * percentage of actual size. Mirrors `pdf-reader-settings.ts` preset names.
 */
sealed interface PdfZoom {
    data object FitWidth : PdfZoom

    data object WholePage : PdfZoom

    data class Percent(
        val value: Int,
    ) : PdfZoom

    val storageValue: String
        get() =
            when (this) {
                FitWidth -> JS_FIT_WIDTH
                WholePage -> JS_WHOLE_PAGE
                is Percent -> value.toString()
            }

    /** One `+`/`-` step of 10 percentage points from the current rendered scale. */
    fun step(
        direction: Int,
        renderedPercent: Double?,
    ): PdfZoom {
        val base =
            when (this) {
                is Percent -> value.toDouble()
                else -> renderedPercent?.takeIf { it.isFinite() && it > 0.0 } ?: 100.0
            }
        val next = (Math.round(base).toInt() + direction * STEP_PERCENT).coerceIn(MIN_PERCENT, MAX_PERCENT)
        return Percent(next)
    }

    companion object {
        const val JS_FIT_WIDTH = "page-width"
        const val JS_WHOLE_PAGE = "page-fit"
        const val MIN_PERCENT = 10
        const val MAX_PERCENT = 400
        const val STEP_PERCENT = 10

        val DEFAULT: PdfZoom
            get() = FitWidth

        fun fromStorage(value: String?): PdfZoom {
            val raw = value?.trim().orEmpty()
            when (raw.lowercase(Locale.ROOT)) {
                JS_FIT_WIDTH -> return FitWidth
                JS_WHOLE_PAGE -> return WholePage
            }
            val percent = raw.toDoubleOrNull()
            if (percent != null && percent.isFinite() && percent > 0.0) {
                return Percent(percent.roundToIntClamped(MIN_PERCENT, MAX_PERCENT))
            }
            return DEFAULT
        }

        /** Parses the zoom the WebView reports back as either a preset name or a percentage. */
        fun fromWire(value: String?): PdfZoom? {
            val raw = value?.trim().orEmpty()
            if (raw.isEmpty()) return null
            when (raw.lowercase(Locale.ROOT)) {
                JS_FIT_WIDTH -> return FitWidth
                JS_WHOLE_PAGE -> return WholePage
            }
            val percent = raw.toDoubleOrNull() ?: return null
            if (!percent.isFinite() || percent <= 0.0) return null
            return Percent(percent.roundToIntClamped(MIN_PERCENT, MAX_PERCENT))
        }

        private fun Double.roundToIntClamped(
            min: Int,
            max: Int,
        ): Int =
            kotlin.math
                .round(this)
                .toInt()
                .coerceIn(min, max)
    }
}

/** Per-book PDF view choices the web keeps in local storage, kept on this phone. */
data class PdfViewPreferences(
    val rotation: Int = 0,
    val zoom: PdfZoom = PdfZoom.FitWidth,
    val scrollMode: PdfScrollMode = PdfScrollMode.Scroll,
    /** Null until the reader chooses a page colour; dark defaults to inverted. */
    val pageInverted: Boolean? = null,
) {
    companion object {
        /** Normalises any angle to one of 0, 90, 180 or 270 degrees. */
        fun normaliseRotation(degrees: Int): Int {
            val wrapped = ((degrees % 360) + 360) % 360
            return ((wrapped + 45) / 90 % 4) * 90
        }
    }
}

/** Local persistence for [PdfViewPreferences], one set per book. */
interface PdfViewPreferencesStore {
    fun load(bookId: String): PdfViewPreferences

    fun save(
        bookId: String,
        preferences: PdfViewPreferences,
    )

    /** A store that remembers nothing, for previews and tests. */
    data object None : PdfViewPreferencesStore {
        override fun load(bookId: String): PdfViewPreferences = PdfViewPreferences()

        override fun save(
            bookId: String,
            preferences: PdfViewPreferences,
        ) = Unit
    }
}
