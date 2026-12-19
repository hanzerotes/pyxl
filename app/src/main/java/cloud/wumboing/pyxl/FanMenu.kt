package cloud.wumboing.pyxl

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Satu aksi di menu kipas. */
class FanItem(val kind: Kind, val label: String, val primary: Boolean = false, val danger: Boolean = false, val run: () -> Unit) {
    enum class Kind { CAPTURE, LONG, AREA, OPEN, OFF }
}

/**
 * Menu kipas: tombol bulat berisi ikon (tanpa teks) mengipas dari simbol melayang.
 * Satu lapisan layar penuh yang transparan, jadi ketukan di luar tombol menutup menu.
 * Label muncul sebentar saat sebuah tombol ditekan.
 */
class FanMenu(
    ctx: Context,
    private val items: List<FanItem>,
    private val cx: Float,
    private val cy: Float,
    private val toLeft: Boolean,
    private val onClose: () -> Unit,
) : FrameLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val btn = (48 * d).toInt()
    private val radius = 96 * d
    private val step = 36.0
    private val label = TextView(ctx).apply {
        setTextColor(0xFF0B0C0E.toInt()); textSize = 12f; setTypeface(null, android.graphics.Typeface.BOLD)
        setBackgroundColor(0xFFF4F1E8.toInt()); setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
        visibility = GONE
    }
    private val buttons = ArrayList<FanButton>()

    init {
        // Tombol utama (Tangkap layar) berada tepat sejajar dengan simbol; yang lain mengipas di atas/bawahnya.
        val mid = max(0, items.indexOfFirst { it.primary })
        val sh = ctx.resources.displayMetrics.heightPixels
        items.forEachIndexed { i, it ->
            val a = (i - mid) * step * PI / 180.0
            val dir = if (toLeft) -1 else 1
            var x = cx + dir * (radius * cos(a)).toFloat()
            var y = cy + (radius * sin(a)).toFloat()
            y = y.coerceIn(btn / 2f + 8 * d, sh - btn / 2f - 8 * d)
            val b = FanButton(ctx, it)
            addView(b, LayoutParams(btn, btn).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = (x - btn / 2).toInt(); topMargin = (y - btn / 2).toInt()
            })
            b.alpha = 0f; b.scaleX = .2f; b.scaleY = .2f
            b.translationX = cx - x; b.translationY = cy - y
            b.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                .setStartDelay(i * 22L).setDuration(200).setInterpolator(OvershootInterpolator(1.2f)).start()
            b.onHold = { down -> if (down) showLabel(b, it.label) else label.visibility = GONE }
            b.onClick = { onClose(); it.run() }
            buttons.add(b)
        }
        addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    private fun showLabel(b: View, t: String) {
        label.text = t
        label.visibility = VISIBLE
        label.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val w = label.measuredWidth
        // Label di sisi tombol yang menjauh dari tepi layar.
        val lx = if (toLeft) b.x - w - 8 * d else b.x + btn + 8 * d
        label.x = lx.coerceAtLeast(4 * d)
        label.y = b.y + (btn - label.measuredHeight) / 2f
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) onClose()
        return true
    }

    private class FanButton(ctx: Context, val item: FanItem) : View(ctx) {
        var onClick: () -> Unit = {}
        var onHold: (Boolean) -> Unit = {}
        private val d = ctx.resources.displayMetrics.density
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d }
        private val ic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.2f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }

        init { contentDescription = item.label }

        override fun onDraw(c: Canvas) {
            val s = width.toFloat()
            val primary = item.primary
            bg.color = if (primary) 0xFFD6FF3D.toInt() else 0xFF000000.toInt()
            ring.color = if (item.danger) 0xFFFF6B4A.toInt() else 0xFFF4F1E8.toInt()
            ic.color = when { primary -> 0xFF000000.toInt(); item.danger -> 0xFFFF9C7F.toInt(); else -> 0xFFF4F1E8.toInt() }
            c.drawCircle(s / 2, s / 2, s / 2 - ring.strokeWidth / 2, bg)
            c.drawCircle(s / 2, s / 2, s / 2 - ring.strokeWidth / 2, ring)
            // Ikon digambar pada kisi 24x24, diskalakan ke 22dp di tengah tombol.
            val k = 22 * d / 24f
            val save = c.save()
            c.translate((s - 22 * d) / 2, (s - 22 * d) / 2)
            c.scale(k, k)
            ic.strokeWidth = 2.2f
            drawIcon(c)
            c.restoreToCount(save)
        }

        private fun drawIcon(c: Canvas) {
            val p = Path()
            when (item.kind) {
                FanItem.Kind.CAPTURE -> { c.drawRoundRect(RectF(5f, 2f, 19f, 22f), 3f, 3f, ic); c.drawLine(9f, 18f, 15f, 18f, ic) }
                FanItem.Kind.LONG -> {
                    c.drawRoundRect(RectF(7f, 2f, 17f, 22f), 2f, 2f, ic)
                    c.drawLine(12f, 7f, 12f, 17f, ic)
                    p.moveTo(9f, 14f); p.lineTo(12f, 17f); p.lineTo(15f, 14f); c.drawPath(p, ic)
                }
                FanItem.Kind.AREA -> {
                    p.moveTo(4f, 8f); p.lineTo(4f, 4f); p.lineTo(8f, 4f)
                    p.moveTo(20f, 8f); p.lineTo(20f, 4f); p.lineTo(16f, 4f)
                    p.moveTo(4f, 16f); p.lineTo(4f, 20f); p.lineTo(8f, 20f)
                    p.moveTo(20f, 16f); p.lineTo(20f, 20f); p.lineTo(16f, 20f)
                    c.drawPath(p, ic)
                }
                FanItem.Kind.OPEN -> {
                    p.moveTo(3f, 11f); p.lineTo(12f, 4f); p.lineTo(21f, 11f); p.lineTo(21f, 20f)
                    p.lineTo(15f, 20f); p.lineTo(15f, 14f); p.lineTo(9f, 14f); p.lineTo(9f, 20f); p.lineTo(3f, 20f); p.close()
                    c.drawPath(p, ic)
                }
                FanItem.Kind.OFF -> { c.drawLine(12f, 3f, 12f, 12f, ic); c.drawArc(RectF(4f, 5f, 20f, 21f), -55f, 290f, false, ic) }
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { onHold(true); animate().scaleX(.92f).scaleY(.92f).setDuration(70).start() }
                MotionEvent.ACTION_UP -> {
                    onHold(false); animate().scaleX(1f).scaleY(1f).setDuration(70).start()
                    if (e.x in 0f..width.toFloat() && e.y in 0f..height.toFloat()) onClick()
                }
                MotionEvent.ACTION_CANCEL -> { onHold(false); animate().scaleX(1f).scaleY(1f).setDuration(70).start() }
            }
            return true
        }
    }

    companion object {
        fun layoutParams(): android.view.WindowManager.LayoutParams = android.view.WindowManager.LayoutParams(
            android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
    }
}
