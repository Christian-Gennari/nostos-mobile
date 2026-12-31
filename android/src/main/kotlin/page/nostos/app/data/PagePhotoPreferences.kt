package page.nostos.app.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.core.content.edit
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Whether a photographed page may go to the AI service, off until the reader says so. */
class PagePhotoPreferences(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableAllowed = MutableStateFlow(prefs.getBoolean(KEY_ALLOWED, false))
    val allowed: StateFlow<Boolean> = mutableAllowed.asStateFlow()

    fun setAllowed(allowed: Boolean) {
        prefs.edit { putBoolean(KEY_ALLOWED, allowed) }
        mutableAllowed.value = allowed
    }

    private companion object {
        const val PREFS_NAME = "nostos_preferences"
        const val KEY_ALLOWED = "page_photos_to_ai"
    }
}

private const val PHOTO_MAX_SIDE = 1800
private const val PHOTO_QUALITY = 82

/** The page as a base64 JPEG, small enough to send and large enough to read. */
suspend fun encodePagePhoto(bitmap: Bitmap): String =
    withContext(Dispatchers.Default) {
        val longest = maxOf(bitmap.width, bitmap.height)
        val sized =
            if (longest <= PHOTO_MAX_SIDE) {
                bitmap
            } else {
                val factor = PHOTO_MAX_SIDE.toFloat() / longest
                bitmap.scale(
                    (bitmap.width * factor).toInt().coerceAtLeast(1),
                    (bitmap.height * factor).toInt().coerceAtLeast(1),
                )
            }
        val out = ByteArrayOutputStream()
        sized.compress(Bitmap.CompressFormat.JPEG, PHOTO_QUALITY, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
