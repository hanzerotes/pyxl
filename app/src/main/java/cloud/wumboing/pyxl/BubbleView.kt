package cloud.wumboing.pyxl

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import kotlin.math.abs

/**
 * Simbol melayang: bentuk tetes dengan ujung runcing menghadap tepi layar,
 * tanda bidik di tengah. Ketuk = tangkap, tahan = menu, geser = pindah (menempel ke tepi).
 */
class BubbleView(ctx: Context, private val lp: WindowManager.LayoutParams, private val wm: WindowManager) : View(ctx) {
    var onTap: () -> Unit = {}
    var onLong: () -> Unit = {}
    var onMoved: (y: Int, right: Boolean) -> Unit = { _, _ -> }
    var tipRight = true
        set(v) { field = v; invalidate() }
    /** Kalau true, simbol setengah masuk ke tepi setelah diam beberapa detik. */
    var autoHide = true
    /** Selama menu kipas terbuka simbol tidak boleh bersembunyi. */
    var holdOpen = false
        set(v) { field = v; if (v) { removeCallbacks(idleRun); reveal(false) } else scheduleIdle() }
    private var hidden = false
    private var pressed0 = false
    private var slide: android.animation.ValueAnimator? = null
    private val idleRun = Runnable { if (autoHide && !holdOpen && !pressed0) peek() }

    private val d = ctx.resources.displayMetrics.density
    val size = (58 * d).toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD6FF3D.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.5f * d; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF6B4A.toInt() }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x66000000; style = Paint.Style.STROKE; strokeWidth = 1.5f * d
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f)
    }
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var dx = 0f; private var dy = 0f; private var sx = 0; private var sy = 0
    private var moved = false; private var longDone = false
    private val longRun = Runnable { if (!moved) { longDone = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onLong() } }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(size, size)

    override fun onDraw(c: Canvas) {
        val s = size.toFloat(); val pad = 3 * d; val r = s / 2 - pad
        val p = Path()
        val box = RectF(pad, pad, s - pad, s - pad)
        // Bulat penuh, satu sudut dibuat runcing menghadap tepi.
        val radii = if (tipRight) floatArrayOf(r, r, 0f, 0f, r, r, r, r) else floatArrayOf(0f, 0f, r, r, r, r, r, r)
        // Ujung runcing di sudut atas pada sisi tepi.
        p.addRoundRect(box, radii, Path.Direction.CW)
        c.drawPath(p, fill); c.drawPath(p, line)
        c.drawCircle(s / 2, s / 2, r - 7 * d, dash)
        val a = 15 * d; val l = 7 * d; val cx = s / 2; val cy = s / 2
        for (sxn in intArrayOf(-1, 1)) for (syn in intArrayOf(-1, 1)) {
            val x = cx + sxn * a; val y = cy + syn * a
            c.drawLine(x, y, x - sxn * l, y, line); c.drawLine(x, y, x, y - syn * l, line)
        }
        c.drawCircle(cx, cy, 3.5f * d, dot)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed0 = true; removeCallbacks(idleRun); reveal(false)
                dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false; longDone = false
                postDelayed(longRun, 550); animate().scaleX(.92f).scaleY(.92f).setDuration(80).start()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (abs(e.rawX - dx) > slop || abs(e.rawY - dy) > slop)) { moved = true; removeCallbacks(longRun) }
                if (moved) {
                    lp.x = sx + (e.rawX - dx).toInt(); lp.y = sy + (e.rawY - dy).toInt()
                    try { wm.updateViewLayout(this, lp) } catch (x: Exception) { }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressed0 = false; scheduleIdle()
                removeCallbacks(longRun); animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                if (moved) snap()
                else if (!longDone && e.actionMasked == MotionEvent.ACTION_UP) onTap()
            }
        }
        return true
    }

    /** Tempel ke tepi terdekat. Posisi x memakai gravity TOP|START, jadi hitung dari lebar layar. */
    fun snap() {
        val sw = resources.displayMetrics.widthPixels; val sh = resources.displayMetrics.heightPixels
        val right = lp.x + size / 2 > sw / 2
        lp.x = if (right) sw - size else 0
        lp.y = lp.y.coerceIn(0, sh - size)
        tipRight = right
        try { wm.updateViewLayout(this, lp) } catch (x: Exception) { }
        onMoved(lp.y, right)
        hidden = false
        scheduleIdle()
    }

    private fun edgeX(show: Boolean): Int {
        val sw = resources.displayMetrics.widthPixels
        return if (tipRight) (if (show) sw - size else sw - size / 2) else (if (show) 0 else -size / 2)
    }

    fun scheduleIdle() { removeCallbacks(idleRun); if (autoHide && !holdOpen) postDelayed(idleRun, 2500) }

    /** Masuk setengah ke tepi layar dan memudar sedikit. */
    private fun peek() {
        if (hidden) return
        hidden = true
        moveTo(edgeX(false), false)
        animate().alpha(.7f).setDuration(160).start()
    }

    /** Muncul penuh. instant = true tanpa animasi (dipakai saat disentuh supaya posisi awal geser tepat). */
    fun reveal(animated: Boolean) {
        animate().alpha(1f).setDuration(80).start()
        if (!hidden && lp.x == edgeX(true)) return
        hidden = false
        moveTo(edgeX(true), animated)
    }

    private fun moveTo(x: Int, animated: Boolean) {
        slide?.cancel()
        if (!animated) { lp.x = x; try { wm.updateViewLayout(this, lp) } catch (e: Exception) { }; return }
        val from = lp.x
        slide = android.animation.ValueAnimator.ofInt(from, x).apply {
            duration = 160
            addUpdateListener { lp.x = it.animatedValue as Int; try { wm.updateViewLayout(this@BubbleView, lp) } catch (e: Exception) { } }
            start()
        }
    }

    override fun onDetachedFromWindow() { removeCallbacks(idleRun); slide?.cancel(); super.onDetachedFromWindow() }
}
