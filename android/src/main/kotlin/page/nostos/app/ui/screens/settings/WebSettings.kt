package page.nostos.app.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import page.nostos.app.R
import page.nostos.app.data.NOSTOS_FEEDBACK_URL
import page.nostos.app.data.isNostosCloudOrigin

/**
 * The web app's settings sections the phone does not have natively. Each one
 * opens the paired server's own settings page at a fixed section path. The
 * links carry only the paired server's origin and the section path, never a
 * token, email or other personal value.
 */
enum class WebSettingsSection(
    val path: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    @DrawableRes val iconRes: Int,
    val onlyCloud: Boolean = false,
    val onlySelfHosted: Boolean = false,
) {
    Library(
        path = "/settings?section=library",
        labelRes = R.string.settings_web_library,
        descriptionRes = R.string.settings_web_library_desc,
        iconRes = R.drawable.ic_library,
    ),
    Import(
        path = "/settings?section=import",
        labelRes = R.string.settings_web_import,
        descriptionRes = R.string.settings_web_import_desc,
        iconRes = R.drawable.ic_download,
    ),
    Assistant(
        path = "/settings?section=assistant",
        labelRes = R.string.settings_web_assistant,
        descriptionRes = R.string.settings_web_assistant_desc,
        iconRes = R.drawable.ic_sparkle,
    ),
    AiConnections(
        path = "/settings?section=connections",
        labelRes = R.string.settings_web_connections,
        descriptionRes = R.string.settings_web_connections_desc,
        iconRes = R.drawable.ic_link_simple,
        onlySelfHosted = true,
    ),
    ExternalMedia(
        path = "/settings?section=external",
        labelRes = R.string.settings_web_external,
        descriptionRes = R.string.settings_web_external_desc,
        iconRes = R.drawable.ic_folder_open,
        onlySelfHosted = true,
    ),
    ConnectedApps(
        path = "/settings?section=apps",
        labelRes = R.string.settings_web_apps,
        descriptionRes = R.string.settings_web_apps_desc,
        iconRes = R.drawable.ic_plugs_connected,
    ),
    Companions(
        path = "/settings?section=devices",
        labelRes = R.string.settings_web_companions,
        descriptionRes = R.string.settings_web_companions_desc,
        iconRes = R.drawable.ic_stack,
    ),
    BackupsAndData(
        path = "/settings/library",
        labelRes = R.string.settings_web_data,
        descriptionRes = R.string.settings_web_data_desc,
        iconRes = R.drawable.ic_archive,
    ),
    Account(
        path = "/settings?section=account",
        labelRes = R.string.settings_web_account,
        descriptionRes = R.string.settings_web_account_desc,
        iconRes = R.drawable.ic_user,
        onlyCloud = true,
    ),
}

/** One web settings link with its safe URL. */
data class WebSettingsLink(
    val section: WebSettingsSection,
    val url: String,
)

/** Builds the section links for [origin]; empty when there is no usable paired origin. */
fun webSettingsLinks(origin: String?): List<WebSettingsLink> {
    val base = serverOriginBase(origin) ?: return emptyList()
    val cloud = isNostosCloudOrigin(base)
    return WebSettingsSection.entries
        .filter { section -> !(section.onlyCloud && !cloud) && !(section.onlySelfHosted && cloud) }
        .map { section -> WebSettingsLink(section, base + section.path) }
}

/** The feedback page URL for Nostos Cloud only, with no personal values. */
fun feedbackUrl(origin: String?): String? {
    val base = serverOriginBase(origin) ?: return null
    return if (isNostosCloudOrigin(base)) NOSTOS_FEEDBACK_URL else null
}

private fun serverOriginBase(origin: String?): String? {
    val base = origin?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
    val scheme = base.substringBefore("://", "").lowercase()
    if (scheme != "https" && scheme != "http") return null
    val host = base.substringAfter("://").substringBefore('/').takeIf { it.isNotEmpty() } ?: return null
    return "$scheme://$host"
}
