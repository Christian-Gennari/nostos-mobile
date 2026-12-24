package page.nostos.app.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** The in-app language choice: follow the system, or force English or Swedish. */
enum class AppLanguage(
    val storageValue: String,
    val languageTag: String?,
) {
    System("system", null),
    English("en", "en"),
    Swedish("sv", "sv"),
    ;

    companion object {
        fun fromStorage(value: String?): AppLanguage = entries.firstOrNull { it.storageValue == value } ?: System

        fun fromLanguageTag(tag: String?): AppLanguage {
            val normalized = tag?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when {
                normalized.startsWith("en") -> English
                normalized.startsWith("sv") -> Swedish
                else -> System
            }
        }
    }
}

/**
 * Remembers the in-app language. On Android 13+ the per-app locale is the
 * source of truth, so changes made in Android Settings stay in sync. On older
 * versions the choice lives only in private preferences and is applied by
 * [wrapWithAppLanguage].
 */
class LanguageStore(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableLanguage = MutableStateFlow(readLanguage())
    val language: StateFlow<AppLanguage> = mutableLanguage.asStateFlow()

    fun currentLanguage(): AppLanguage = readLanguage()

    fun refresh() {
        mutableLanguage.value = readLanguage()
    }

    fun setLanguage(language: AppLanguage) {
        if (readLanguage() == language) {
            mutableLanguage.value = language
            return
        }
        prefs.edit { putString(KEY_LANGUAGE, language.storageValue) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            applyApplicationLocales(language)
        }
        mutableLanguage.value = language
    }

    private fun readLanguage(): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val tag = applicationLocaleTag()
            if (tag != null) return AppLanguage.fromLanguageTag(tag)
        }
        return AppLanguage.fromStorage(prefs.getString(KEY_LANGUAGE, null))
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun applicationLocaleTag(): String? {
        val manager = appContext.getSystemService(LocaleManager::class.java) ?: return null
        val locales = manager.applicationLocales
        if (locales.isEmpty) return null
        return locales[0].toLanguageTag()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun applyApplicationLocales(language: AppLanguage) {
        val manager = appContext.getSystemService(LocaleManager::class.java) ?: return
        val tag = language.languageTag
        manager.applicationLocales =
            if (tag == null) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(tag)
            }
    }

    companion object {
        const val PREFS_NAME = "nostos_preferences"
        const val KEY_LANGUAGE = "language"
    }
}

/**
 * Wraps a base context with the stored app language on Android 8-12. On
 * Android 13+ the framework applies the per-app locale to every component.
 */
fun Context.wrapWithAppLanguage(): Context {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return this
    val prefs = getSharedPreferences(LanguageStore.PREFS_NAME, Context.MODE_PRIVATE)
    val language = AppLanguage.fromStorage(prefs.getString(LanguageStore.KEY_LANGUAGE, null))
    val tag = language.languageTag ?: return this
    val locale = Locale.forLanguageTag(tag)
    Locale.setDefault(locale)
    val configuration = Configuration(resources.configuration)
    configuration.setLocales(LocaleList(locale))
    return createConfigurationContext(configuration)
}
