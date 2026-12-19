package cloud.wumboing.pyxl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Kanvas coretan: pena, sorot, panah, teks, dan sensor (blur, pixel, kotak hitam).
 * Semua item disimpan dalam koordinat bitmap, jadi tampilan dan hasil akhir memakai fungsi gambar yang sama.
 */
class AnnotView(ctx: Context) : View(ctx) {
    private sealed class Item
    private class StrokeI(val path: Path, val color: Int, val w: Float, val hl: Boolean) : Item()
    private class ArrowI(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Int, val w: Float) : Item()
    private class TextI(val text: String, val x: Float, val y: Float, val color: Int, val size: Float) : Item()
    private class RedactI(val r: RectF, val mode: Int, val cache: Bitmap?) : Item()

    /** Kotak sorotan hasil OCR atau deteksi data pribadi (koordinat bitmap). */
    class Mark(val r: RectF, val label: String, var on: Boolean = true)
    var marks: List<Mark> = emptyList()
        set(v) { field = v; invalidate() }
    fun baseBitmap(): Bitmap? = base
    /** Sensor banyak kotak sekaligus. Mengembalikan jumlah yang berhasil. */
    fun redactRects(rects: List<RectF>, mode: Int): Int {
        var n = 0
        for (r in rects) makeRedact(RectF(r.left - 4, r.top - 4, r.right + 4, r.bottom + 4), mode)?.let { items.add(it); n++ }
        if (n > 0) { redo.clear(); invalidate(); onChange?.invoke() }
        return n
    }

    private var base: Bitmap? = null
    private val items = ArrayList<Item>()
    private val redo = ArrayList<Item>()
    private val fit = RectF()
    private var scale = 1f
    private val d = ctx.resources.displayMetrics.density
    private val pic = Paint(Paint.FILTER_BITMAP_FLAG)

    /** pen | marker | arrow | text | redact */
    var tool = "pen"
    var color = 0xFFFF6B4A.toInt()
    /** 0 kecil, 1 sedang, 2 besar */
    var sizeIdx = 1
    /** 0 blur, 1 pixel, 2 hitam */
    var redactMode = 0
    /** Kekuatan blur/pixel, 1..10 */
    var strength = 6

    var onChange: (() -> Unit)? = null
    var onText: ((Float, Float) -> Unit)? = null

    private var live: Path? = null
    private var lx = 0f; private var ly = 0f
    private var sx = 0f; private var sy = 0f
    private var cx = 0f; private var cy = 0f
    private var dragging = false
    private var moved = false

    fun setBase(b: Bitmap) {
        base = b; items.clear(); redo.clear(); layoutFit(); invalidate(); onChange?.invoke()
    }

    fun hasItems() = items.isNotEmpty()
    fun canUndo() = items.isNotEmpty()
    fun canRedo() = redo.isNotEmpty()

    fun undo() { if (items.isNotEmpty()) { redo.add(items.removeAt(items.size - 1)); invalidate(); onChange?.invoke() } }
    fun redo() { if (redo.isNotEmpty()) { items.add(redo.removeAt(redo.size - 1)); invalidate(); onChange?.invoke() } }

    private fun unit(): Float = max(1f, (base?.width ?: 1080) / 1080f)
    private fun strokeW(): Float = unit() * when (sizeIdx) { 0 -> 4f; 2 -> 14f; else -> 8f }
    private fun textSize(): Float = unit() * when (sizeIdx) { 0 -> 34f; 2 -> 80f; else -> 52f }

    fun addText(t: String, x: Float, y: Float) {
        if (t.isBlank()) return
        commit(TextI(t, x, y, color, textSize()))
    }

    private fun commit(i: Item) { items.add(i); redo.clear(); invalidate(); onChange?.invoke() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutFit(); invalidate() }

    private fun layoutFit() {
        val b = base ?: return
        if (width == 0) return
        val m = 18 * d
        scale = min((width - 2 * m) / b.width, (height - 2 * m) / b.height)
        val w = b.width * scale; val h = b.height * scale
        fit.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
    }

    private fun makeRedact(r: RectF, mode: Int): RedactI? {
        val b = base ?: return null
        val x = r.left.toInt().coerceIn(0, b.width - 1); val y = r.top.toInt().coerceIn(0, b.height - 1)
        val w = (r.right.toInt() - x).coerceIn(1, b.width - x); val h = (r.bottom.toInt() - y).coerceIn(1, b.height - y)
        if (w < 8 || h < 8) return null
        val rect = RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
        if (mode == 2) return RedactI(rect, 2, null)
        val part = Bitmap.createBitmap(b, x, y, w, h)
        val cell = max(3, (strength * unit() * 3f).toInt())
        val small = Bitmap.createScaledBitmap(part, max(1, w / cell), max(1, h / cell), true)
        val out = Bitmap.createScaledBitmap(small, w, h, mode == 0)
        if (part !== out) part.recycle()
        if (small !== out) small.recycle()
        return RedactI(rect, mode, out)
    }

    private fun drawItem(c: Canvas, it: Item) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (it) {
            is StrokeI -> {
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                p.strokeWidth = if (it.hl) it.w * 3f else it.w
                p.color = if (it.hl) (it.color and 0x00FFFFFF) or 0x77000000 else it.color
                c.drawPath(it.path, p)
            }
            is ArrowI -> {
                p.color = it.color; p.strokeWidth = it.w; p.strokeCap = Paint.Cap.ROUND
                val a = atan2((it.y2 - it.y1).toDouble(), (it.x2 - it.x1).toDouble())
                val len = max(it.w * 4f, 28f)
                val bx = it.x2 - (len * 0.7f * cos(a)).toFloat(); val by = it.y2 - (len * 0.7f * sin(a)).toFloat()
                c.drawLine(it.x1, it.y1, bx, by, p)
                val head = Path()
                head.moveTo(it.x2, it.y2)
                head.lineTo(it.x2 - (len * cos(a - 0.45)).toFloat(), it.y2 - (len * sin(a - 0.45)).toFloat())
                head.lineTo(it.x2 - (len * cos(a + 0.45)).toFloat(), it.y2 - (len * sin(a + 0.45)).toFloat())
                head.close()
                p.style = Paint.Style.FILL
                c.drawPath(head, p)
            }
            is TextI -> {
                p.color = it.color; p.textSize = it.size; p.isFakeBoldText = true
                p.setShadowLayer(it.size / 14f, 0f, 0f, 0xCC000000.toInt())
                var y = it.y
                for (line in it.text.split("\n")) { c.drawText(line, it.x, y, p); y += it.size * 1.15f }
            }
            is RedactI -> {
                if (it.cache == null) { p.color = 0xFF000000.toInt(); c.drawRect(it.r, p) }
                else c.drawBitmap(it.cache, it.r.left, it.r.top, null)
            }
        }
    }

    override fun onDraw(c: Canvas) {
        val b = base ?: return
        c.save()
        c.translate(fit.left, fit.top); c.scale(scale, scale)
        c.drawBitmap(b, 0f, 0f, pic)
        for (i in items) drawItem(c, i)
        if (marks.isNotEmpty()) {
            val fill = Paint().apply { style = Paint.Style.FILL }
            val ln = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d / scale }
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d / scale; isFakeBoldText = true; color = 0xFF0A0A0B.toInt() }
            for (m in marks) {
                fill.color = if (m.on) 0x55D6FF3D else 0x22FFFFFF
                ln.color = if (m.on) 0xFFD6FF3D.toInt() else 0x88FFFFFF.toInt()
                c.drawRect(m.r, fill); c.drawRect(m.r, ln)
                if (m.label.isNotEmpty() && m.on) {
                    val w = tp.measureText(m.label) + 8 * d / scale
                    val h = 15 * d / scale
                    val top = (m.r.top - h).coerceAtLeast(0f)
                    fill.color = 0xFFD6FF3D.toInt()
                    c.drawRect(m.r.right - w, top, m.r.right, top + h, fill)
                    c.drawText(m.label, m.r.right - w + 4 * d / scale, top + h - 4 * d / scale, tp)
                }
            }
        }
        // Item yang sedang digambar
        val lp = live
        if (lp != null) drawItem(c, StrokeI(lp, color, strokeW(), tool == "marker"))
        if (dragging && tool == "arrow") drawItem(c, ArrowI(sx, sy, cx, cy, color, strokeW()))
        if (dragging && tool == "redact") {
            val p = Paint().apply { style = Paint.Style.STROKE; this.color = 0xFFD6FF3D.toInt(); strokeWidth = 2 * d / scale; pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f / scale * d, 8f / scale * d), 0f) }
            c.drawRect(min(sx, cx), min(sy, cy), max(sx, cx), max(sy, cy), p)
        }
        c.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val b = base ?: return true
        val x = ((e.x - fit.left) / scale).coerceIn(0f, b.width.toFloat())
        val y = ((e.y - fit.top) / scale).coerceIn(0f, b.height.toFloat())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                sx = x; sy = y; cx = x; cy = y; lx = x; ly = y; moved = false; dragging = true
                if (tool == "pen" || tool == "marker") { live = Path().apply { moveTo(x, y); lineTo(x + 0.01f, y + 0.01f) } }
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                if (abs(x - sx) + abs(y - sy) > 6f) moved = true
                cx = x; cy = y
                live?.let { it.quadTo(lx, ly, (x + lx) / 2f, (y + ly) / 2f) }
                lx = x; ly = y
                invalidate()
            }
            MotionEvent.ACTION_UP -> if (dragging) {
                dragging = false
                when (tool) {
                    "pen", "marker" -> live?.let { commit(StrokeI(it, color, strokeW(), tool == "marker")) }
                    "arrow" -> if (moved) commit(ArrowI(sx, sy, x, y, color, strokeW()))
                    "redact" -> makeRedact(RectF(min(sx, x), min(sy, y), max(sx, x), max(sy, y)), redactMode)?.let { commit(it) }
                    "text" -> if (!moved) onText?.invoke(x, y)
                }
                live = null; invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { dragging = false; live = null; invalidate() }
        }
        return true
    }

    /** Hasil akhir dengan semua coretan, diperkecil ke [outScale]. */
    fun render(outScale: Float): Bitmap? {
        val b = base ?: return null
        val ow = max(1, (b.width * outScale).toInt()); val oh = max(1, (b.height * outScale).toInt())
        val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.scale(ow / b.width.toFloat(), oh / b.height.toFloat())
        c.drawBitmap(b, 0f, 0f, pic)
        for (i in items) drawItem(c, i)
        return out
    }
}
