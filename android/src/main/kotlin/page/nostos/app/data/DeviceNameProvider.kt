package page.nostos.app.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import page.nostos.app.R

/** The phone name from Android's system settings, editable before pairing. */
fun interface DeviceNameProvider {
    fun deviceName(): String
}

class AndroidDeviceNameProvider(
    context: Context,
) : DeviceNameProvider {
    private val resolver = context.applicationContext.contentResolver
    private val defaultName = context.applicationContext.getString(R.string.device_default_name)

    override fun deviceName(): String {
        val fromSettings =
            runCatching {
                Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME)
            }.getOrNull()
        return resolveDeviceName(
            preferredName = fromSettings,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            rawIds = listOfNotNull(Build.PRODUCT, Build.DEVICE, Build.HARDWARE, Build.BOARD),
            fallbackName = defaultName,
        )
    }
}

/**
 * Picks the readable name the pair screen shows:
 * 1. the name given in system settings, when it is not a raw product id,
 * 2. maker plus model (for example "Google Pixel 9"),
 * 3. "Android phone", never a raw id such as `sdk_gphone64_x86_64`.
 */
internal fun resolveDeviceName(
    preferredName: String?,
    manufacturer: String?,
    model: String?,
    rawIds: List<String>,
    fallbackName: String = DEFAULT_NAME,
): String {
    val raw = rawIds.mapNotNull { it.cleanName()?.lowercase() }.toSet()

    fun isRawId(value: String): Boolean {
        val lower = value.lowercase()
        if (lower in raw) return true
        if (lower.startsWith("sdk_gphone")) return true
        return '_' in lower && lower.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }
    }
    val preferred = preferredName.cleanName()?.takeIf { !isRawId(it) }
    if (preferred != null) return preferred
    val cleanModel = model.cleanName()?.takeIf { !isRawId(it) }
    val maker = manufacturer.cleanName()?.takeIf { !it.equals("unknown", ignoreCase = true) }
    if (cleanModel != null) {
        if (maker == null || cleanModel.startsWith(maker, ignoreCase = true)) return cleanModel
        return "${maker.capitalizeFirst()} $cleanModel"
    }
    return fallbackName
}

private fun String?.cleanName(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun String.capitalizeFirst(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

private const val DEFAULT_NAME = "Android phone"
