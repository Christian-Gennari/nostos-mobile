package page.nostos.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Checks that English and Swedish string resources stay in exact parity:
 * every string and plural key exists in both, parameterized formats match,
 * plural quantities match and no translation is empty or a placeholder.
 */
class LocalizationParityTest {
    private data class ResourceEntry(
        val kind: String,
        val name: String,
        val quantity: String?,
        val value: String,
    )

    private val valuesDir = findResFile("values/strings.xml")
    private val valuesSvDir = findResFile("values-sv/strings.xml")

    private fun findResFile(relative: String): File {
        val candidates =
            listOf(
                File("src/main/res/$relative"),
                File("android/src/main/res/$relative"),
                File("../android/src/main/res/$relative"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("strings resource not found from ${File(".").absolutePath}")
    }

    private fun parse(file: File): List<ResourceEntry> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val root = document.documentElement
        val entries = mutableListOf<ResourceEntry>()
        val children = root.childNodes
        for (index in 0 until children.length) {
            val node = children.item(index)
            if (node !is Element) continue
            when (node.tagName) {
                "string" -> {
                    val name = node.getAttribute("name")
                    entries += ResourceEntry("string", name, null, node.textContent)
                }

                "plurals" -> {
                    val name = node.getAttribute("name")
                    val items = node.getElementsByTagName("item")
                    for (itemIndex in 0 until items.length) {
                        val item = items.item(itemIndex) as Element
                        entries += ResourceEntry("plurals", name, item.getAttribute("quantity"), item.textContent)
                    }
                }
            }
        }
        return entries
    }

    private fun keyOf(entry: ResourceEntry): String =
        if (entry.kind == "string") "string:${entry.name}" else "plurals:${entry.name}[${entry.quantity}]"

    private fun pluralKeyOf(entry: ResourceEntry): String = "plurals:${entry.name}"

    private fun formatSpecifiers(value: String): List<String> =
        Regex("%(?:\\d+\\$)?[-#+0,(]*\\d*(?:\\.\\d+)?[a-zA-Z%]")
            .findAll(value)
            .map { it.value }
            .toList()

    private fun assertUsableTranslation(
        label: String,
        value: String,
    ) {
        val trimmed = value.trim()
        assertTrue("$label is empty", trimmed.isNotEmpty())
        val placeholder =
            Regex(
                "^(?:todo|fixme|tbd|xxx|placeholder|translation\\s+missing|\\?\\?+|…|\\.\\.\\.)$",
                RegexOption.IGNORE_CASE,
            )
        assertFalse("$label is a placeholder: '$trimmed'", placeholder.matches(trimmed))
        assertFalse("$label contains TODO", trimmed.contains("TODO", ignoreCase = true))
        assertFalse("$label contains FIXME", trimmed.contains("FIXME", ignoreCase = true))
    }

    @Test
    fun englishAndSwedishHaveExactStringAndPluralKeyParity() {
        val english = parse(valuesDir)
        val swedish = parse(valuesSvDir)
        val englishKeys = english.map(::keyOf)
        val swedishKeys = swedish.map(::keyOf)

        assertEquals("duplicate English resource keys", englishKeys.size, englishKeys.toSet().size)
        assertEquals("duplicate Swedish resource keys", swedishKeys.size, swedishKeys.toSet().size)
        assertEquals(
            "keys only in English",
            emptyList<String>(),
            (englishKeys.toSet() - swedishKeys.toSet()).sorted(),
        )
        assertEquals(
            "keys only in Swedish",
            emptyList<String>(),
            (swedishKeys.toSet() - englishKeys.toSet()).sorted(),
        )
        assertEquals(
            "plural quantities differ",
            english.map(::pluralKeyOf).toSet(),
            swedish.map(::pluralKeyOf).toSet(),
        )
        assertTrue("expected a substantial resource file", englishKeys.size > 300)
    }

    @Test
    fun formatSpecifiersMatchForEveryParameterizedStringAndPlural() {
        val english = parse(valuesDir).associateBy(::keyOf)
        val swedish = parse(valuesSvDir).associateBy(::keyOf)
        for ((key, englishEntry) in english) {
            val swedishEntry = swedish[key] ?: continue
            assertEquals(
                "format specifiers differ for $key",
                formatSpecifiers(englishEntry.value),
                formatSpecifiers(swedishEntry.value),
            )
        }
    }

    @Test
    fun noTranslationIsEmptyOrAPlaceholder() {
        val english = parse(valuesDir)
        val swedish = parse(valuesSvDir)
        for (entry in english) {
            assertUsableTranslation("English ${keyOf(entry)}", entry.value)
        }
        for (entry in swedish) {
            assertUsableTranslation("Swedish ${keyOf(entry)}", entry.value)
        }
    }
}
