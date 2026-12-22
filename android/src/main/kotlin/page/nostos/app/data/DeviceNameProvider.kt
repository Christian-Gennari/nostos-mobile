package page.nostos.app.data

import android.content.Context
import android.os.Build
import android.provider.Settings

/** The phone name from Android's system settings, editable before pairing. */
fun interface DeviceNameProvider {
    fun deviceName(): String
}

class AndroidDeviceNameProvider(
    context: Context,
) : DeviceNameProvider {
    private val resolver = context.applicationContext.contentResolver

    override fun deviceName(): String {
        val fromSettings =
            runCatching {
                Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME)
            }.getOrNull()
        return fromSettings?.trim()?.takeIf { it.isNotEmpty() }
            ?: Build.MODEL?.trim()?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_NAME
    }

    private companion object {
        const val DEFAULT_NAME = "Android phone"
    }
}
