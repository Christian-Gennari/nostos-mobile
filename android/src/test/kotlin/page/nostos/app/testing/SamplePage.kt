package page.nostos.app.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import androidx.test.core.app.ApplicationProvider
import page.nostos.app.R
import page.nostos.shared.repository.PageWord

/** A book page as a phone sees it: a little turned, on a table, with the light from one side. */
object SamplePage {
    class Photo(
        val bitmap: Bitmap,
        val words: List<PageWord>,
    )

    private const val WIDTH = 1200
    private const val HEIGHT = 1600

    fun photo(): Photo {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(74, 58, 46))
        val turn = Matrix().apply { setRotate(-1.1f, WIDTH / 2f, HEIGHT / 2f) }
        canvas.concat(turn)
        val paper = Paint(Paint.ANTI_ALIAS_FLAG)
        paper.shader =
            LinearGradient(90f, 0f, 1130f, 300f, Color.rgb(216, 205, 184), Color.rgb(246, 239, 224), Shader.TileMode.CLAMP)
        canvas.drawRect(90f, 50f, 1130f, 1660f, paper)
        val ink =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(48, 41, 35)
                textSize = 41f
                typeface = context.resources.getFont(R.font.newsreader_regular)
            }
        val words = mutableListOf<PageWord>()
        var y = 170f
        var line = 0
        PAGE.split("\n\n").forEachIndexed { paragraph, text ->
            val lines = mutableListOf(mutableListOf<String>())
            text.split(" ").forEach { word ->
                if (ink.measureText((lines.last() + word).joinToString(" ")) > 840f) lines += mutableListOf<String>()
                lines.last() += word
            }
            lines.forEach { row ->
                var x = if (paragraph == 0) 560f else 190f
                row.forEach { word ->
                    val wide = ink.measureText(word)
                    canvas.drawText(word, x, y, ink)
                    val box = RectF(x, y - 30f, x + wide, y + 10f).also(turn::mapRect)
                    words += PageWord(word, line, paragraph, box.left / WIDTH, box.top / HEIGHT, box.right / WIDTH, box.bottom / HEIGHT)
                    x += wide + ink.measureText(" ")
                }
                line++
                y += 59f
            }
            y += 20f
        }
        return Photo(bitmap, words)
    }

    /** Dostoevsky, Notes from Underground, part 1, chapter 7, in Constance Garnett's translation. */
    private const val PAGE =
        "VII\n\nBut these are all golden dreams. Oh, tell me, who was it first announced, who was it first proclaimed, " +
            "that man only does nasty things because he does not know his own interests; and that if he were enlightened, " +
            "if his eyes were opened to his real normal interests, man would at once cease to do nasty things, would at " +
            "once become good and noble because, being enlightened and understanding his real advantage, he would see his " +
            "own advantage in the good and nothing else, and we all know that not one man can, consciously, act against " +
            "his own interests, consequently, so to say, through necessity, he would begin doing good? Oh, the babe! Oh, " +
            "the pure, innocent child! Why, in the first place, when in all these thousands of years has there been a " +
            "time when man has acted only from his own interest?"
}
