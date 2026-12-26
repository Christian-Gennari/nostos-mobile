package page.nostos.app.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.data.NOSTOS_FEEDBACK_URL

class WebSettingsTest {
    @Test
    fun cloudKeepsHostedAccountAndHidesSelfHostedOnlySections() {
        val links = webSettingsLinks("https://app.nostos.page/")
        val sections = links.map { it.section }
        assertTrue(WebSettingsSection.Account in sections)
        assertFalse(WebSettingsSection.AiConnections in sections)
        assertFalse(WebSettingsSection.ExternalMedia in sections)
        assertTrue(WebSettingsSection.Import in sections)
        assertTrue(WebSettingsSection.BackupsAndData in sections)
        assertTrue(links.all { it.url.startsWith("https://app.nostos.page/settings") })
        assertEquals(
            "https://app.nostos.page/settings?section=import",
            links.first { it.section == WebSettingsSection.Import }.url,
        )
        assertEquals(
            "https://app.nostos.page/settings/library",
            links.first { it.section == WebSettingsSection.BackupsAndData }.url,
        )
        assertEquals(
            "https://app.nostos.page/settings?section=account",
            links.first { it.section == WebSettingsSection.Account }.url,
        )
        assertEquals(NOSTOS_FEEDBACK_URL, feedbackUrl("https://app.nostos.page"))
        assertEquals("https://nostos.page/feedback?from=app", feedbackUrl("https://nostos.page"))
    }

    @Test
    fun selfHostedKeepsSelfHostedOnlySectionsAndHasNoFeedbackLink() {
        val links = webSettingsLinks("https://nostos.example.com:8443/")
        val sections = links.map { it.section }
        assertFalse(WebSettingsSection.Account in sections)
        assertTrue(WebSettingsSection.AiConnections in sections)
        assertTrue(WebSettingsSection.ExternalMedia in sections)
        assertTrue(WebSettingsSection.ConnectedApps in sections)
        assertTrue(WebSettingsSection.Companions in sections)
        assertEquals(
            "https://nostos.example.com:8443/settings?section=connections",
            links.first { it.section == WebSettingsSection.AiConnections }.url,
        )
        assertEquals(
            "https://nostos.example.com:8443/settings?section=external",
            links.first { it.section == WebSettingsSection.ExternalMedia }.url,
        )
        assertEquals(
            listOf(
                "https://nostos.example.com:8443/settings?section=library",
                "https://nostos.example.com:8443/settings?section=import",
                "https://nostos.example.com:8443/settings?section=assistant",
                "https://nostos.example.com:8443/settings?section=connections",
                "https://nostos.example.com:8443/settings?section=external",
                "https://nostos.example.com:8443/settings?section=apps",
                "https://nostos.example.com:8443/settings?section=devices",
                "https://nostos.example.com:8443/settings/library",
            ),
            links.map { it.url },
        )
        assertNull(feedbackUrl("https://nostos.example.com:8443"))
        assertNull(feedbackUrl("https://nostos.example.com"))
        assertTrue(links.all { !it.url.contains("app.nostos.page") })
    }

    @Test
    fun unknownOrInvalidOriginsHaveNoLinksAndUrlsCarryNothingPersonal() {
        assertTrue(webSettingsLinks(null).isEmpty())
        assertTrue(webSettingsLinks("").isEmpty())
        assertTrue(webSettingsLinks("ftp://nostos.example.com").isEmpty())
        assertNull(feedbackUrl(null))
        assertNull(feedbackUrl(""))

        val urls =
            webSettingsLinks("https://nostos.example.com").map { it.url } +
                listOfNotNull(feedbackUrl("https://app.nostos.page"))
        for (url in urls) {
            assertFalse(url.contains("token", ignoreCase = true))
            assertFalse(url.contains("email", ignoreCase = true))
            assertFalse(url.contains("@"))
            assertFalse(url.contains("password", ignoreCase = true))
            val query = url.substringAfter('?', "")
            assertTrue(query.isEmpty() || query.matches(Regex("section=[a-z]+|from=app")))
        }
    }
}
