package page.nostos.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import page.nostos.shared.repository.OcrResult
import page.nostos.shared.repository.PageWord
import page.nostos.shared.repository.ocrLinesFromText
import page.nostos.shared.repository.pageWordsFromLines
import page.nostos.shared.repository.withoutSpecks
import java.io.File

/** On-device offline text recognition; no network and no Google Play Services. */
interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap): OcrResult
}

/**
 * Tesseract-based offline OCR with bundled English and Swedish fast models.
 * The models are copied from the APK assets into app-private storage once.
 */
class TesseractOcrEngine(
    context: Context,
) : OcrEngine {
    private val appContext = context.applicationContext
    private val mutex = Mutex()

    override suspend fun recognize(bitmap: Bitmap): OcrResult =
        mutex.withLock {
            val dataRoot = withContext(Dispatchers.IO) { ensureTrainedData() }
            withContext(Dispatchers.Default) {
                val api = TessBaseAPI()
                try {
                    if (!api.init(dataRoot.absolutePath, LANGUAGES)) {
                        return@withContext OcrResult(
                            lines = emptyList(),
                            meanConfidence = 0,
                        )
                    }
                    api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                    val page = prepareBitmap(bitmap)
                    api.setImage(page)
                    // This call does the reading; without it there is no result to walk through.
                    val text = api.getUTF8Text().orEmpty()
                    val words = readWords(api, page.width.toFloat(), page.height.toFloat())
                    val lines =
                        if (words.isEmpty()) {
                            ocrLinesFromText(text)
                        } else {
                            words.groupBy { it.line }.values.map { line -> line.joinToString(" ") { it.text } }
                        }
                    val confidence = runCatching { api.meanConfidence() }.getOrDefault(0)
                    OcrResult(lines, confidence, words.ifEmpty { pageWordsFromLines(lines) })
                } finally {
                    runCatching { api.recycle() }
                }
            }
        }

    private fun prepareBitmap(bitmap: Bitmap): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= MAX_SIDE) return bitmap
        val scale = MAX_SIDE.toFloat() / maxSide.toFloat()
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return bitmap.scale(width, height)
    }

    private fun readWords(
        api: TessBaseAPI,
        width: Float,
        height: Float,
    ): List<PageWord> {
        val iterator = api.resultIterator ?: return emptyList()
        val words = mutableListOf<PageWord>()
        var line = -1
        var paragraph = -1
        try {
            iterator.begin()
            do {
                if (iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_PARA)) paragraph++
                if (iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) line++
                val text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                if (text.isEmpty()) continue
                val box = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                words +=
                    PageWord(
                        text = text,
                        line = line,
                        paragraph = paragraph,
                        left = box.left / width,
                        top = box.top / height,
                        right = box.right / width,
                        bottom = box.bottom / height,
                    )
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        } finally {
            runCatching { iterator.delete() }
        }
        return withoutSpecks(words, shape = height / width)
    }

    private fun ensureTrainedData(): File {
        val root = File(appContext.filesDir, "tesseract").apply { mkdirs() }
        val dataDirectory = File(root, "tessdata").apply { mkdirs() }
        for (language in LANGUAGES.split("+")) {
            val target = File(dataDirectory, "$language.traineddata")
            if (target.exists() && target.length() > 0L) continue
            appContext.assets.open("tessdata/$language.traineddata").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return root
    }

    companion object {
        const val LANGUAGES: String = "eng+swe"
        private const val MAX_SIDE = 2200
    }
}

/** Decodes a gallery or camera image URI into a bitmap sized for offline OCR. */
object ImageDecode {
    fun decode(
        context: Context,
        uri: android.net.Uri,
        maxSide: Int = 2000,
    ): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > maxSide * 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap =
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return null
        val orientation =
            runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        return fitted(rotateForExif(bitmap, orientation), maxSide)
    }

    /** One picture from the camera: upright, cut to what the screen showed, and sized for OCR. */
    fun fromCamera(
        image: ImageProxy,
        maxSide: Int = 2000,
    ): Bitmap {
        val seen = image.cropRect
        val turn = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
        val upright = Bitmap.createBitmap(image.toBitmap(), seen.left, seen.top, seen.width(), seen.height(), turn, true)
        return fitted(upright, maxSide)
    }

    private fun fitted(
        rotated: Bitmap,
        maxSide: Int,
    ): Bitmap {
        val max = maxOf(rotated.width, rotated.height)
        if (max <= maxSide) return rotated
        val scale = maxSide.toFloat() / max.toFloat()
        val width = (rotated.width * scale).toInt().coerceAtLeast(1)
        val height = (rotated.height * scale).toInt().coerceAtLeast(1)
        return rotated.scale(width, height)
    }

    private fun rotateForExif(
        bitmap: Bitmap,
        orientation: Int,
    ): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
