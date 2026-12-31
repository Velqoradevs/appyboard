package app.appy.board

import android.annotation.TargetApi
import android.content.ClipDescription
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A message as a picture, for fonts of one's own: the other phone does not have the font, but it can show a picture.
 * Only the last one is kept, in the app's cache, and an app may read it only after the person has sent it there.
 */
object Picture {
    const val LONGEST = 600

    /** Whether the app being typed in takes pictures from a keyboard. */
    fun wanted(info: EditorInfo?): Boolean = android.os.Build.VERSION.SDK_INT >= 25 &&
        info?.contentMimeTypes.orEmpty().any { ClipDescription.compareMimeTypes("image/png", it) }

    fun draw(text: String, face: Typeface, style: Style): Bitmap {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = face
        paint.textSize = if (text.length < 24) 96f else if (text.length < 90) 72f else 52f
        paint.color = if (style.dark) -1 else 0xff10141c.toInt()
        val widest = text.lines().maxOf { Layout.getDesiredWidth(it, paint) }
        val w = ceil(widest).toInt().coerceIn(1, 880)
        @Suppress("DEPRECATION") // the builder needs Android 6, and says no more than this
        val lines = StaticLayout(text, paint, w, if (text.length < 24) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL, 1.05f, 0f, true)
        val edge = 56
        val b = Bitmap.createBitmap(max(200, w + 2 * edge), lines.height + 2 * edge, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val colours = Glass.palette(style)
        val back = Paint(Paint.ANTI_ALIAS_FLAG)
        back.shader = LinearGradient(0f, 0f, b.width.toFloat(), b.height.toFloat(), intArrayOf(colours[2] or OPAQUE, colours[0] or OPAQUE, colours[3] or OPAQUE), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), 44f, 44f, back)
        c.translate((b.width - w) / 2f, edge.toFloat())
        lines.draw(c)
        return b
    }

    private const val OPAQUE = 0xff shl 24

    fun save(c: Context, b: Bitmap): Uri {
        val folder = File(c.cacheDir, "message")
        folder.mkdirs()
        folder.listFiles()?.forEach { it.delete() }
        // A new name every time, or the other app might show the one it remembers.
        val name = "message-${System.currentTimeMillis()}.png"
        File(folder, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.parse("content://${c.packageName}.message/$name")
    }

    @TargetApi(25)
    fun send(ic: InputConnection, uri: Uri): Boolean = ic.commitContent(
        InputContentInfo(uri, ClipDescription("Message", arrayOf("image/png")), null), InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
}

/** Hands the picture to the one app it was sent to. Not open to others: see the manifest. */
class PictureProvider : ContentProvider() {
    private fun file(uri: Uri): File {
        val name = uri.lastPathSegment.orEmpty()
        val f = File(File(context!!.cacheDir, "message"), name)
        if (!name.matches(Regex("message-\\d+\\.png")) || !f.exists()) throw FileNotFoundException()
        return f
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("read only")
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, columns: Array<out String>?, where: String?, args: Array<out String>?, order: String?): Cursor {
        val f = try { file(uri) } catch (e: FileNotFoundException) { null }
        val ask = columns ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(ask).apply { if (f != null) addRow(ask.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, where: String?, args: Array<out String>?) = 0
}
