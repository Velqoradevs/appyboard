package app.appy.board

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

enum class Icon { SHIFT, DELETE, SMILE, ENTER, TOOL, WHOLE, LEFT, RIGHT }

/** Line icons, drawn with one shared path so that a redraw makes no garbage. */
class Icons(private val dp: Float) {
    private val path = Path()
    private val box = RectF()
    private val tools = ART.map { art -> art.split('|').map { it.trim().split(' ') }.map { part ->
        if (part[0] == "o") floatArrayOf(part[1].toFloat(), part[2].toFloat(), part[3].toFloat())
        else FloatArray(part.size) { part[it].toFloat() } } }

    fun draw(c: Canvas, p: Paint, icon: Icon, x: Float, y: Float, colour: Int, filled: Boolean = false,
             underline: Boolean = false, cross: Int = 0, tool: Int = 0, galaxy: Boolean = false) {
        path.rewind()
        p.shader = null
        p.color = colour
        p.strokeWidth = 1.7f * dp
        p.strokeJoin = Paint.Join.ROUND
        p.strokeCap = Paint.Cap.ROUND
        p.style = if (filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        when (icon) {
            Icon.SHIFT -> {
                if (galaxy) line(x, y, 0f, -8.6f, 7.6f, -.6f, 3.7f, -.6f, 3.7f, 7f, -3.7f, 7f, -3.7f, -.6f, -7.6f, -.6f)
                else line(x, y, 0f, -8.5f, 8.5f, .5f, 4f, .5f, 4f, 6f, -4f, 6f, -4f, .5f, -8.5f, .5f)
                path.close()
                c.drawPath(path, p)
                if (underline) c.drawLine(x - 4 * dp, y + 9.6f * dp, x + 4 * dp, y + 9.6f * dp, p)
            }
            Icon.DELETE -> {
                if (galaxy) line(x, y, -9.5f, 0f, -4.2f, -5.8f, 9f, -5.8f, 9f, 5.8f, -4.2f, 5.8f)
                else line(x, y, -11f, 0f, -4.5f, -7f, 10f, -7f, 10f, 7f, -4.5f, 7f)
                path.close()
                c.drawPath(path, p)
                if (filled) p.color = cross
                p.style = Paint.Style.STROKE
                c.drawLine(x, y - 3 * dp, x + 6 * dp, y + 3 * dp, p)
                c.drawLine(x + 6 * dp, y - 3 * dp, x, y + 3 * dp, p)
            }
            Icon.SMILE -> {
                c.drawCircle(x, y, 9 * dp, p)
                box.set(x - 5 * dp, y - 4 * dp, x + 5 * dp, y + 5 * dp)
                path.addArc(box, 20f, 140f)
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                c.drawCircle(x - 3.2f * dp, y - 2.6f * dp, 1.3f * dp, p)
                c.drawCircle(x + 3.2f * dp, y - 2.6f * dp, 1.3f * dp, p)
            }
            Icon.ENTER -> {
                if (galaxy) { line(x, y, 7.5f, -7f, 7.5f, 2.6f, -7.5f, 2.6f); line(x, y, -3.6f, -1.3f, -7.5f, 2.6f, -3.6f, 6.5f) }
                else { line(x, y, 8f, -6f, 8f, 2f, -8f, 2f); line(x, y, -3.5f, -2.5f, -8f, 2f, -3.5f, 6.5f) }
                c.drawPath(path, p)
            }
            Icon.TOOL -> art(c, p, x, y, tool)
            Icon.WHOLE -> art(c, p, x, y, 13)
            Icon.LEFT -> art(c, p, x, y, 14)
            Icon.RIGHT -> art(c, p, x, y, 15)
        }
        p.style = Paint.Style.FILL
    }

    private fun line(x: Float, y: Float, vararg at: Float) {
        for (i in at.indices step 2) {
            if (i == 0) path.moveTo(x + at[0] * dp, y + at[1] * dp) else path.lineTo(x + at[i] * dp, y + at[i + 1] * dp)
        }
    }

    private fun art(c: Canvas, p: Paint, x: Float, y: Float, n: Int) {
        for (a in tools[n]) {
            if (a.size == 3) c.drawCircle(x + (a[0] - 12) * dp, y + (a[1] - 12) * dp, a[2] * dp, p)
            else for (i in 0 until a.size - 1 step 2) {
                val px = x + (a[i] - 12) * dp; val py = y + (a[i + 1] - 12) * dp
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
        }
        c.drawPath(path, p)
    }

    companion object {
        const val PICTURE = 5; const val SPEAKER = 8; const val KEYBOARD = 11; const val BACK = 14; const val NEXT = 15
        const val HOME = 16; const val LOCK = 17; const val INFO = 18; const val SPARK = 19; const val BIN = 20
        const val KEYS = 21; const val PENCIL = 22; const val TICK = 23
        const val TAB_HOME = 24; const val TAB_LOOK = 25; const val TAB_KEYS = 26; const val TAB_TYPING = 27
        const val MENU = 28; const val GRIP = 29; const val LETTER = 30; const val CLOSE = 31
        const val FANCY = 32; const val EFFECTS = 33; const val FACE = 34; const val LANGUAGES = 35; const val GLOBE = 10

        /** On a 24 by 24 grid: lines, or "o x y radius" for a circle. The first twelve follow [Tool]. */
        private val ART = arrayOf(
            "4 8 13 8|18 8 20 8|o 15.5 8 2.5|4 16 6 16|11 16 20 16|o 8.5 16 2.5",
            "6 5 18 5 18 21 6 21 6 5|9 3 15 3 15 7 9 7 9 3|9 12 15 12|9 16 15 16",
            "9 4 15 4|12 4 12 20|9 20 15 20|4 8 4 16|20 8 20 16",
            "9.5 5.5 9.5 11|14.5 5.5 14.5 11|9.5 5.5 10.5 3.6 13.5 3.6 14.5 5.5|9.5 11 10.5 12.9 13.5 12.9 14.5 11|6 10.5 7 14 9.5 16.2 14.5 16.2 17 14 18 10.5|12 16.2 12 20.5|9 20.5 15 20.5",
            "3 5 21 5 21 19 3 19 3 5|13 5 13 19|8 9 6 12 8 15",
            "4 5 20 5 20 19 4 19 4 5|4 16 9 11 14 16 17 13 20 16|o 15 9 1.4",
            "o 12 12 4.5|12 3 12 4.5|12 19.5 12 21|3 12 4.5 12|19.5 12 21 12|5.6 5.6 6.7 6.7|17.3 17.3 18.4 18.4|5.6 18.4 6.7 17.3|17.3 6.7 18.4 5.6",
            "5 8 7.5 6 7.5 18|11 7 15 7 15 11 11 17 15.5 17|18 7 21 7 21 17 18 17|18.5 12 21 12",
            "4 9.5 7.5 9.5 12 5.5 12 18.5 7.5 14.5 4 14.5 4 9.5|15.5 9 16.8 12 15.5 15|18 6.5 20.5 12 18 17.5",
            "8 4 16 4 16 20 8 20 8 4|5 8 5 16|19 8 19 16|2.3 10 2.3 14|21.7 10 21.7 14",
            "o 12 12 9|3 12 21 12|12 3 8.5 8 8.5 16 12 21 15.5 16 15.5 8 12 3",
            "4 5 20 5 20 14 4 14 4 5|8 10.5 16 10.5|9 18 12 21 15 18",
            "12 12",
            "14 5 19 5 19 10|19 5 13 11|10 19 5 19 5 14|5 19 11 13",
            "14 6 8 12 14 18",
            "10 6 16 12 10 18",
            // For the app's own screens.
            "4 11.5 12 4.5 20 11.5|6.5 9.5 6.5 19.5 17.5 19.5 17.5 9.5|10 19.5 10 14 14 14 14 19.5",
            "6 11 18 11 18 20 6 20 6 11|8.5 11 8.5 8 10 5.6 14 5.6 15.5 8 15.5 11",
            "o 12 12 8.5|12 11 12 16.2|12 7.7 12 8.2",
            "12 4 13.8 10.2 20 12 13.8 13.8 12 20 10.2 13.8 4 12 10.2 10.2 12 4",
            "5 7 19 7|7 7 8 20 16 20 17 7|9.5 7 9.5 4.5 14.5 4.5 14.5 7",
            "4 5 9 5 9 10 4 10 4 5|15 5 20 5 20 10 15 10 15 5|4 14 9 14 9 19 4 19 4 14|15 14 20 14 20 19 15 19 15 14",
            "5 19 6 15 15.5 5.5 18.5 8.5 9 18 5 19|13.5 7.5 16.5 10.5",
            "5 12.5 10 17.5 19 7",
            // Filled, for the tab bar.
            "12 4 20 10.8 18.2 10.8 18.2 19.6 14.2 19.6 14.2 14.4 9.8 14.4 9.8 19.6 5.8 19.6 5.8 10.8 4 10.8 12 4",
            "10 5.5 11.8 11.2 17.5 13 11.8 14.8 10 20.5 8.2 14.8 2.5 13 8.2 11.2 10 5.5|18.3 3.2 19.1 5.9 21.8 6.7 19.1 7.5 18.3 10.2 17.5 7.5 14.8 6.7 17.5 5.9 18.3 3.2",
            "4.6 4.6 9.8 4.6 9.8 9.8 4.6 9.8 4.6 4.6|14.2 4.6 19.4 4.6 19.4 9.8 14.2 9.8 14.2 4.6|4.6 14.2 9.8 14.2 9.8 19.4 4.6 19.4 4.6 14.2|14.2 14.2 19.4 14.2 19.4 19.4 14.2 19.4 14.2 14.2",
            "4.6 19.4 5.6 15.2 14 6.8 17.2 10 8.8 18.4 4.6 19.4|15.6 5.2 17 3.9 20.1 7 18.8 8.4 15.6 5.2",
            "4.5 8 19.5 8|4.5 12 14.5 12|4.5 16 19.5 16",
            "6 9.5 18 9.5|6 14.5 18 14.5",
            "5 19 11.4 5 12.6 5 19 19|7.4 14 16.6 14",
            "6 6 18 18|18 6 6 18",
            "3.5 18.5 8.6 5.5 13.7 18.5|5.3 14 11.9 14|o 17.6 15.4 2.9|20.6 11.9 20.6 18.5",
            "10 4.5 11.8 10.2 17.5 12 11.8 13.8 10 19.5 8.2 13.8 2.5 12 8.2 10.2 10 4.5|18.5 3.4 18.5 7.6|16.4 5.5 20.6 5.5|o 18.6 18 1.4",
            "o 12 12 8.6|9 9.6 9 10.2|15 9.6 15 10.2|7.8 13.8 9.4 15.8 12 16.6 14.6 15.8 16.2 13.8",
            "3.5 19.5 7.8 9 12.1 19.5|5 16 10.6 16|12 5.4 21 5.4|16.5 3.2 16.5 5.4|19.8 5.4 18 9.4 13.4 12.8|14.2 8 16.6 10.6 20.8 12.8")
    }
}
