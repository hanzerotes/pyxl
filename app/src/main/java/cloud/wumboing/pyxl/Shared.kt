package cloud.wumboing.pyxl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.view.View
import android.widget.Toast

/** Tangkapan yang dioper dari layanan ke editor lewat memori (lebih cepat daripada lewat berkas). */
object PendingShot {
    @Volatile var bmp: Bitmap? = null

    fun take(): Bitmap? { val b = bmp; bmp = null; return b }
}

/** Bagikan dan salin gambar/video lewat Uri. */
object Share {
    fun send(ctx: Context, uris: List<Uri>, mime: String) {
        if (uris.isEmpty()) return
        try {
            val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            i.type = mime
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = clip(ctx, uris)
            ctx.startActivity(Intent.createChooser(i, "Bagikan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { Toast.makeText(ctx, "Tidak bisa membagikan", Toast.LENGTH_SHORT).show() }
    }

    fun copy(ctx: Context, uris: List<Uri>): Boolean {
        if (uris.isEmpty()) return false
        return try {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip(ctx, uris))
            true
        } catch (e: Exception) { false }
    }

    private fun clip(ctx: Context, uris: List<Uri>): ClipData {
        val c = ClipData.newUri(ctx.contentResolver, "PYXL", uris[0])
        for (k in 1 until uris.size) c.addItem(ClipData.Item(uris[k]))
        return c
    }
}

/** Ikon garis pada kisi 24x24. Dipakai tombol dan editor supaya tidak butuh berkas gambar. */
object Icons {
    fun draw(c: Canvas, kind: String, p: Paint) {
        val path = Path()
        when (kind) {
            "crop" -> { path.moveTo(6f, 2f); path.lineTo(6f, 18f); path.lineTo(22f, 18f); path.moveTo(2f, 6f); path.lineTo(18f, 6f); path.lineTo(18f, 22f); c.drawPath(path, p) }
            "pen" -> { path.moveTo(4f, 18f); path.cubicTo(8f, 8f, 10f, 22f, 13f, 12f); path.cubicTo(15f, 6f, 17f, 8f, 20f, 4f); c.drawPath(path, p) }
            "arrow" -> { path.moveTo(5f, 19f); path.lineTo(19f, 5f); path.moveTo(9f, 5f); path.lineTo(19f, 5f); path.lineTo(19f, 15f); c.drawPath(path, p) }
            "text" -> { path.moveTo(5f, 6f); path.lineTo(5f, 4f); path.lineTo(19f, 4f); path.lineTo(19f, 6f); path.moveTo(12f, 4f); path.lineTo(12f, 20f); path.moveTo(9f, 20f); path.lineTo(15f, 20f); c.drawPath(path, p) }
            "marker" -> { c.drawRoundRect(RectF(3f, 9f, 21f, 16f), 2f, 2f, p); c.drawLine(6f, 20f, 18f, 20f, p) }
            "redact" -> { val dash = p.pathEffect; p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f, 3f), 0f); c.drawRoundRect(RectF(3f, 6f, 21f, 18f), 2f, 2f, p); p.pathEffect = dash; c.drawLine(8f, 12f, 16f, 12f, p) }
            "undo" -> { path.moveTo(9f, 6f); path.lineTo(4f, 11f); path.lineTo(9f, 16f); path.moveTo(4f, 11f); path.lineTo(14f, 11f); path.cubicTo(19f, 11f, 20f, 18f, 14f, 18f); path.lineTo(11f, 18f); c.drawPath(path, p) }
            "redo" -> { path.moveTo(15f, 6f); path.lineTo(20f, 11f); path.lineTo(15f, 16f); path.moveTo(20f, 11f); path.lineTo(10f, 11f); path.cubicTo(5f, 11f, 4f, 18f, 10f, 18f); path.lineTo(13f, 18f); c.drawPath(path, p) }
            "ocr" -> { path.moveTo(3f, 8f); path.lineTo(3f, 3f); path.lineTo(8f, 3f); path.moveTo(16f, 3f); path.lineTo(21f, 3f); path.lineTo(21f, 8f); path.moveTo(3f, 16f); path.lineTo(3f, 21f); path.lineTo(8f, 21f); path.moveTo(16f, 21f); path.lineTo(21f, 21f); path.lineTo(21f, 16f); path.moveTo(8f, 9f); path.lineTo(16f, 9f); path.moveTo(12f, 9f); path.lineTo(12f, 16f); c.drawPath(path, p) }
            "auto" -> { path.moveTo(12f, 3f); path.lineTo(20f, 6f); path.lineTo(20f, 12f); path.cubicTo(20f, 17f, 16f, 20f, 12f, 21f); path.cubicTo(8f, 20f, 4f, 17f, 4f, 12f); path.lineTo(4f, 6f); path.close(); path.moveTo(9f, 12f); path.lineTo(11f, 14f); path.lineTo(15f, 10f); c.drawPath(path, p) }
            "pause" -> { c.drawRect(RectF(6f, 5f, 10f, 19f), p); c.drawRect(RectF(14f, 5f, 18f, 19f), p) }
            "stop" -> c.drawRoundRect(RectF(6f, 6f, 18f, 18f), 2f, 2f, p)
            "play" -> { path.moveTo(8f, 5f); path.lineTo(19f, 12f); path.lineTo(8f, 19f); path.close(); c.drawPath(path, p) }
            "share" -> { c.drawCircle(6f, 12f, 2.5f, p); c.drawCircle(18f, 6f, 2.5f, p); c.drawCircle(18f, 18f, 2.5f, p); c.drawLine(8.2f, 11f, 15.8f, 7f, p); c.drawLine(8.2f, 13f, 15.8f, 17f, p) }
            "trash" -> { path.moveTo(4f, 7f); path.lineTo(20f, 7f); path.moveTo(9f, 7f); path.lineTo(9f, 4f); path.lineTo(15f, 4f); path.lineTo(15f, 7f); path.moveTo(6f, 7f); path.lineTo(7f, 20f); path.lineTo(17f, 20f); path.lineTo(18f, 7f); c.drawPath(path, p) }
        }
    }
}

/** Ikon dalam View. Warna bisa diganti; ikon pause/stop/play terisi, sisanya garis. */
class IconView(ctx: Context, private val kind: String) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    var color: Int = 0xFFF4F1E8.toInt()
        set(v) { field = v; invalidate() }
    private val filled = kind == "pause" || kind == "stop" || kind == "play"

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) * 0.58f
        paint.color = color
        paint.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = 2.2f
        val save = c.save()
        c.translate((width - s) / 2f, (height - s) / 2f)
        c.scale(s / 24f, s / 24f)
        Icons.draw(c, kind, paint)
        c.restoreToCount(save)
    }
}
