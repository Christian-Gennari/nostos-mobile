package page.nostos.app.ui.screens.book

import page.nostos.app.data.IsbnMetadata
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.BookType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** Which tab of the edit form is showing for a book with several editions. */
enum class BookEditTab {
    Book,
    Edition,
}

/** What the edit form's ISBN lookup says after running. */
enum class EditLookupNotice {
    Filled,
    NothingToFill,
    Failed,
}

/** One open edit form, its baseline and its local UI state. */
data class BookEditUi(
    val draft: BookEditDraft,
    val baseline: BookEditDraft,
    val editionCount: Int,
    val activeTab: BookEditTab = BookEditTab.Book,
    val revealed: Set<String> = emptySet(),
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val discardConfirm: Boolean = false,
    val newCollectionName: String = "",
    val newCollectionError: Boolean = false,
    val lookupBusy: Boolean = false,
    val lookupNotice: EditLookupNotice? = null,
) {
    val showTabs: Boolean
        get() = editionCount > 1

    /** A detail is an input when it has a value or was revealed from its chip. */
    fun showField(key: String): Boolean {
        if (!allowedByFormat(key)) return false
        return hasValue(key) || key in revealed
    }

    fun hasValue(key: String): Boolean {
        val draft = draft
        return when (key) {
            "pageCount" -> draft.pageCount.trim().isNotEmpty() && (draft.pageCount.toIntOrNull() ?: 0) > 0
            "collectionIds" -> draft.collectionIds.isNotEmpty()
            "title" -> draft.title.trim().isNotEmpty()
            "author" -> draft.author.trim().isNotEmpty()
            "subtitle" -> draft.subtitle.trim().isNotEmpty()
            "description" -> draft.description.trim().isNotEmpty()
            "categories" -> draft.categories.trim().isNotEmpty()
            "series" -> draft.series.trim().isNotEmpty()
            "volume" -> draft.volume.trim().isNotEmpty()
            "firstPublished" -> draft.firstPublished.trim().isNotEmpty()
            "translator" -> draft.translator.trim().isNotEmpty()
            "editor" -> draft.editor.trim().isNotEmpty()
            "narrator" -> draft.narrator.trim().isNotEmpty()
            "publisher" -> draft.publisher.trim().isNotEmpty()
            "placeOfPublication" -> draft.placeOfPublication.trim().isNotEmpty()
            "publishedDate" -> draft.publishedDate.trim().isNotEmpty()
            "edition" -> draft.edition.trim().isNotEmpty()
            "editionSubtitle" -> draft.editionSubtitle.trim().isNotEmpty()
            "editionDescription" -> draft.editionDescription.trim().isNotEmpty()
            "language" -> draft.language.trim().isNotEmpty()
            "asin" -> draft.asin.trim().isNotEmpty()
            "isbn" -> draft.isbn.trim().isNotEmpty()
            else -> false
        }
    }

    fun allowedByFormat(key: String): Boolean {
        val audiobook = draft.type == BookType.Audiobook
        if (key == "narrator" || key == "duration" || key == "asin") return audiobook
        if (key == "pageCount" || key == "isbn") return !audiobook
        return true
    }
}

/** The editable text of one book's details, in the web form's field order. */
data class BookEditDraft(
    val type: BookType = BookType.Ebook,
    val title: String = "",
    val author: String = "",
    val subtitle: String = "",
    val description: String = "",
    val categories: String = "",
    val series: String = "",
    val volume: String = "",
    val firstPublished: String = "",
    val translator: String = "",
    val editor: String = "",
    val narrator: String = "",
    val publisher: String = "",
    val placeOfPublication: String = "",
    val publishedDate: String = "",
    val edition: String = "",
    val editionSubtitle: String = "",
    val editionDescription: String = "",
    val language: String = "",
    val pageCount: String = "",
    val asin: String = "",
    val isbn: String = "",
    val collectionIds: List<String> = emptyList(),
) {
    val titleValid: Boolean
        get() = title.trim().isNotEmpty()

    fun hasChanges(baseline: BookEditDraft): Boolean = this != baseline

    /** True when the draft differs from the server value in any field the user can see. */
    fun toPatch(
        baseline: BookEditDraft,
        editionCount: Int,
    ): BookPatch {
        fun changed(
            current: String,
            base: String,
        ): Boolean = current != base

        val multiEdition = editionCount > 1
        return BookPatch(
            title = if (changed(title, baseline.title)) title else null,
            author = if (changed(author, baseline.author)) author else null,
            subtitle = if (changed(subtitle, baseline.subtitle)) subtitle else null,
            description = if (changed(description, baseline.description)) description else null,
            categories = if (changed(categories, baseline.categories)) categories else null,
            series = if (changed(series, baseline.series)) series else null,
            volume = if (changed(volume, baseline.volume)) volume else null,
            firstPublished = if (changed(firstPublished, baseline.firstPublished)) firstPublished else null,
            translator = if (changed(translator, baseline.translator)) translator else null,
            editor = if (changed(editor, baseline.editor)) editor else null,
            narrator = if (changed(narrator, baseline.narrator)) narrator else null,
            publisher = if (changed(publisher, baseline.publisher)) publisher else null,
            placeOfPublication =
                if (changed(placeOfPublication, baseline.placeOfPublication)) placeOfPublication else null,
            publishedDate =
                if (changed(publishedDate, baseline.publishedDate)) {
                    sanitizeDate(publishedDate).orEmpty()
                } else {
                    null
                },
            edition = if (changed(edition, baseline.edition)) edition else null,
            editionSubtitle =
                if (multiEdition && changed(editionSubtitle, baseline.editionSubtitle)) {
                    editionSubtitle
                } else {
                    null
                },
            editionDescription =
                if (multiEdition && changed(editionDescription, baseline.editionDescription)) {
                    editionDescription
                } else {
                    null
                },
            language =
                if (changed(language, baseline.language)) {
                    languageName(language) ?: language
                } else {
                    null
                },
            pageCount =
                if (changed(pageCount, baseline.pageCount)) {
                    pageCount.trim().toIntOrNull()?.takeIf { it > 0 }
                } else {
                    null
                },
            asin = if (changed(asin, baseline.asin)) asin else null,
            isbn = if (changed(isbn, baseline.isbn)) sanitizeIsbn(isbn) else null,
            collectionIds =
                if (collectionIds.toSet() != baseline.collectionIds.toSet()) {
                    collectionIds.distinct()
                } else {
                    null
                },
        )
    }

    companion object {
        fun fromBook(
            book: Book,
            collectionIds: List<String> = emptyList(),
        ): BookEditDraft =
            BookEditDraft(
                type = book.type,
                title = book.title,
                author = book.author.orEmpty(),
                subtitle = book.subtitle.orEmpty(),
                description = book.description.orEmpty(),
                categories = book.categories.orEmpty(),
                series = book.series.orEmpty(),
                volume = book.volume.orEmpty(),
                firstPublished = book.firstPublished.orEmpty(),
                translator = book.translator.orEmpty(),
                editor = book.editor.orEmpty(),
                narrator = book.narrator.orEmpty(),
                publisher = book.publisher.orEmpty(),
                placeOfPublication = book.placeOfPublication.orEmpty(),
                publishedDate = book.published.orEmpty(),
                edition = book.edition.orEmpty(),
                editionSubtitle = book.editionSubtitle.orEmpty(),
                editionDescription = book.editionDescription.orEmpty(),
                language = book.language.orEmpty(),
                pageCount = book.pageCount?.toString().orEmpty(),
                asin = book.asin.orEmpty(),
                isbn = book.isbn.orEmpty(),
                collectionIds = collectionIds,
            )
    }
}

/** Fills only empty fields from an ISBN lookup, as the web edit form does. */
fun BookEditDraft.filledFromLookup(
    metadata: IsbnMetadata,
    multiEdition: Boolean,
): Pair<BookEditDraft, Boolean> {
    var next = this
    var changed = false

    fun fillBook(
        current: String,
        base: String,
        value: String?,
    ): Boolean {
        val clean = value?.trim().orEmpty()
        if (clean.isEmpty() || base.trim().isNotEmpty() || current.trim().isNotEmpty()) return false
        return true
    }
    if (fillBook(next.title, title, metadata.title)) {
        next = next.copy(title = metadata.title.orEmpty().trim())
        changed = true
    }
    if (fillBook(next.author, author, metadata.author)) {
        next = next.copy(author = metadata.author.orEmpty().trim())
        changed = true
    }
    if (fillBook(next.subtitle, subtitle, metadata.subtitle)) {
        next = next.copy(subtitle = metadata.subtitle.orEmpty().trim())
        changed = true
    }
    if (next.publisher.trim().isEmpty() && !metadata.publisher.isNullOrBlank()) {
        next = next.copy(publisher = metadata.publisher.trim())
        changed = true
    }
    if (next.publishedDate.trim().isEmpty() && !metadata.publishedDate.isNullOrBlank()) {
        next = next.copy(publishedDate = sanitizeDate(metadata.publishedDate).orEmpty())
        changed = true
    }
    val count = metadata.pageCount
    if (next.type != BookType.Audiobook && count != null && count > 0 && next.pageCount.trim().isEmpty()) {
        next = next.copy(pageCount = count.toString())
        changed = true
    }
    if (multiEdition && metadata.subtitle != null && next.editionSubtitle.trim().isEmpty() &&
        next.subtitle.trim().isNotEmpty()
    ) {
        next = next.copy(editionSubtitle = metadata.subtitle.trim())
        changed = true
    }
    return next to changed
}

/** Applies the web form's date cleaning ("1999", a parsed date, or its first four-digit year). */
fun sanitizeDate(value: String?): String? {
    val clean = value?.trim() ?: return null
    if (clean.isEmpty()) return ""
    if (Regex("^\\d{4}$").matches(clean)) return clean
    val patterns =
        listOf(
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "yyyy-MM",
            "MMM d, yyyy",
            "MMMM d, yyyy",
            "d MMM yyyy",
            "d MMMM yyyy",
        )
    for (pattern in patterns) {
        try {
            val formatter = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)
            val parsed =
                if (pattern.contains("d")) {
                    LocalDate.parse(clean, formatter)
                } else {
                    java.time.YearMonth
                        .parse(clean, formatter)
                        .atDay(1)
                }
            return parsed.format(DateTimeFormatter.ISO_LOCAL_DATE)
        } catch (_: DateTimeParseException) {
            // Try the next accepted shape.
        }
    }
    return Regex("\\d{4}").find(clean)?.value ?: clean
}

/** Removes everything but digits and X, upper-cased, as the web ISBN field does. */
fun sanitizeIsbn(value: String?): String = value.orEmpty().replace(Regex("[^0-9Xx]"), "").uppercase(Locale.ROOT)

/** A short language code becomes its English display name; longer input is kept as typed. */
fun languageName(input: String?): String? {
    val clean = input?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (clean.length > 3) return clean
    return Locale.forLanguageTag(clean).getDisplayLanguage(Locale.ENGLISH).ifBlank { clean }
}
