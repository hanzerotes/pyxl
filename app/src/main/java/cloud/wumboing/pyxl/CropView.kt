package cloud.wumboing.pyxl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Pemotong gambar: bingkai dengan 8 pegangan, garis sepertiga, dan rasio terkunci (null = bebas). */
class CropView(ctx: Context) : View(ctx) {
    private var bmp: Bitmap? = null
    private val crop = RectF()          // dalam koordinat bitmap
    private val fit = RectF()           // area bitmap di layar
    private var scale = 1f
    var ratio: Float? = null            // lebar / tinggi
        set(v) { field = v; applyRatio(); invalidate() }

    private val d = ctx.resources.displayMetrics.density
    private val shade = Paint().apply { color = 0xAA000000.toInt() }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD6FF3D.toInt(); style = Paint.Style.STROKE; strokeWidth = 2 * d }
    private val grid = Paint().apply { color = 0x66FFFFFF; strokeWidth = 1f }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD6FF3D.toInt() }
    private val pic = Paint(Paint.FILTER_BITMAP_FLAG)

    private var drag = 0 // 0 tidak ada, 1 geser, bit-bit sisi: 2 kiri, 4 atas, 8 kanan, 16 bawah
    private var lx = 0f; private var ly = 0f
    private val hit = 28 * d
    private val minPx = 48f

    fun setBitmap(b: Bitmap) { bmp = b; crop.set(0f, 0f, b.width.toFloat(), b.height.toFloat()); layoutFit(); applyRatio(); invalidate() }
    fun bitmap(): Bitmap? = bmp
    /** True kalau bingkai masih menutupi seluruh gambar. */
    fun isFull(): Boolean { val b = bmp ?: return true; return crop.left <= 0f && crop.top <= 0f && crop.right >= b.width && crop.bottom >= b.height }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutFit(); invalidate() }

    private fun layoutFit() {
        val b = bmp ?: return
        if (width == 0) return
        val m = 18 * d
        scale = min((width - 2 * m) / b.width, (height - 2 * m) / b.height)
        val w = b.width * scale; val h = b.height * scale
        fit.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
    }

    private fun applyRatio() {
        val b = bmp ?: return
        val r = ratio ?: return
        var w = crop.width(); var h = w / r
        if (h > b.height) { h = b.height.toFloat(); w = h * r }
        if (w > b.width) { w = b.width.toFloat(); h = w / r }
        val cx = crop.centerX().coerceIn(w / 2, b.width - w / 2); val cy = crop.centerY().coerceIn(h / 2, b.height - h / 2)
        crop.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }

    private fun toScreen(r: RectF) = RectF(fit.left + r.left * scale, fit.top + r.top * scale, fit.left + r.right * scale, fit.top + r.bottom * scale)

    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        c.drawBitmap(b, null, fit, pic)
        val s = toScreen(crop)
        c.drawRect(fit.left, fit.top, fit.right, s.top, shade); c.drawRect(fit.left, s.bottom, fit.right, fit.bottom, shade)
        c.drawRect(fit.left, s.top, s.left, s.bottom, shade); c.drawRect(s.right, s.top, fit.right, s.bottom, shade)
        for (i in 1..2) {
            c.drawLine(s.left + s.width() * i / 3, s.top, s.left + s.width() * i / 3, s.bottom, grid)
            c.drawLine(s.left, s.top + s.height() * i / 3, s.right, s.top + s.height() * i / 3, grid)
        }
        c.drawRect(s, edge)
        val k = 6 * d
        for (x in floatArrayOf(s.left, s.centerX(), s.right)) for (y in floatArrayOf(s.top, s.centerY(), s.bottom)) {
            if (x == s.centerX() && y == s.centerY()) continue
            c.drawCircle(x, y, k, knob)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = toScreen(crop)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lx = e.x; ly = e.y; drag = 0
                if (abs(e.x - s.left) < hit) drag = drag or 2
                if (abs(e.x - s.right) < hit) drag = drag or 8
                if (abs(e.y - s.top) < hit) drag = drag or 4
                if (abs(e.y - s.bottom) < hit) drag = drag or 16
                // Sudut kecil: kalau dua sisi sama-sama dekat, tetap valid. Di tengah bingkai: geser.
                if (drag == 0 && s.contains(e.x, e.y)) drag = 1
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> if (drag != 0) {
                val dx = (e.x - lx) / scale; val dy = (e.y - ly) / scale
                lx = e.x; ly = e.y
                move(dx, dy); invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> drag = 0
        }
        return true
    }

    private fun move(dx: Float, dy: Float) {
        val b = bmp ?: return
        val W = b.width.toFloat(); val H = b.height.toFloat()
        if (drag == 1) {
            val nx = (crop.left + dx).coerceIn(0f, W - crop.width()); val ny = (crop.top + dy).coerceIn(0f, H - crop.height())
            crop.offsetTo(nx, ny); return
        }
        val r = RectF(crop)
        if (drag and 2 != 0) r.left = (r.left + dx).coerceIn(0f, r.right - minPx)
        if (drag and 8 != 0) r.right = (r.right + dx).coerceIn(r.left + minPx, W)
        if (drag and 4 != 0) r.top = (r.top + dy).coerceIn(0f, r.bottom - minPx)
        if (drag and 16 != 0) r.bottom = (r.bottom + dy).coerceIn(r.top + minPx, H)
        val q = ratio
        if (q != null) {
            // Pertahankan rasio: lebar mengikuti sisi yang ditarik, tinggi disesuaikan dari titik jangkar.
            var w = r.width(); var h = w / q
            if (drag and (4 or 16) != 0 && drag and (2 or 8) == 0) { h = r.height(); w = h * q }
            w = min(w, W); h = min(w / q, H); w = h * q
            val ax = if (drag and 2 != 0) crop.right else crop.left
            val ay = if (drag and 4 != 0) crop.bottom else crop.top
            val nl = if (drag and 2 != 0) ax - w else ax; val nt = if (drag and 4 != 0) ay - h else ay
            r.set(nl, nt, nl + w, nt + h)
            if (r.left < 0) r.offset(-r.left, 0f); if (r.top < 0) r.offset(0f, -r.top)
            if (r.right > W) r.offset(W - r.right, 0f); if (r.bottom > H) r.offset(0f, H - r.bottom)
            if (r.width() < minPx) return
        }
        crop.set(r)
    }

    fun rotate() { transform(Matrix().apply { postRotate(90f) }) }
    fun flip() { transform(Matrix().apply { postScale(-1f, 1f) }) }
    private fun transform(m: Matrix) {
        val b = bmp ?: return
        val n = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        if (n !== b) b.recycle()
        bmp = n; crop.set(0f, 0f, n.width.toFloat(), n.height.toFloat()); layoutFit(); applyRatio(); invalidate()
    }

    /** Hasil potongan, diperkecil ke [outScale] (1.0, 0.75, 0.5). */
    fun result(outScale: Float): Bitmap? {
        val b = bmp ?: return null
        val x = crop.left.toInt().coerceIn(0, b.width - 1); val y = crop.top.toInt().coerceIn(0, b.height - 1)
        val w = crop.width().toInt().coerceIn(1, b.width - x); val h = crop.height().toInt().coerceIn(1, b.height - y)
        val c = Bitmap.createBitmap(b, x, y, w, h)
        if (outScale >= 0.999f) return c
        val o = Bitmap.createScaledBitmap(c, max(1, (w * outScale).toInt()), max(1, (h * outScale).toInt()), true)
        if (o !== c) c.recycle()
        return o
    }

    fun cropSize() = "${crop.width().toInt()} × ${crop.height().toInt()}"
}
