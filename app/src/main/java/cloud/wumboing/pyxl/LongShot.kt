package cloud.wumboing.pyxl

import android.graphics.Bitmap
import android.graphics.Canvas

/**
 * Tangkapan panjang: dijahit bertahap dari bingkai yang diambil sambil pengguna menggulir ke bawah.
 * Hanya satu bingkai sebelumnya plus potongan-potongan hasil yang disimpan di memori.
 * Dipanggil dari satu thread latar saja.
 */
class LongShot(first: Bitmap, private val maxHeight: Int = 8000) {
    private val w = first.width
    private val h = first.height
    private val strips = ArrayList<Bitmap>()
    private var prev: Bitmap = first
    private var prevGray = gray(first)
    private var total = 0
    private var foot = -1 // tinggi bilah tetap di bawah, ditentukan dari pasangan bingkai pertama yang cocok
    private var lastFooter: Bitmap? = null
    var frames = 1; private set
    var full = false; private set

    init { strips.add(first.copy(Bitmap.Config.ARGB_8888, false)); total = h }

    val height get() = total

    private fun gray(b: Bitmap): Stitch.Gray {
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val d = ByteArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            d[i] = ((((c shr 16) and 0xff) * 77 + ((c shr 8) and 0xff) * 150 + (c and 0xff) * 29) shr 8).toByte()
        }
        return Stitch.Gray(w, h, d)
    }

    /** Memberi bingkai baru. Mengembalikan true kalau bingkai itu menambah isi. Bitmap [cur] tidak disimpan. */
    fun add(cur: Bitmap): Boolean {
        if (full || cur.width != w || cur.height != h) return false
        val g = gray(cur)
        val dy = Stitch.shift(prevGray, g)
        if (dy <= 0) return false
        if (foot < 0) {
            foot = Stitch.staticBottom(prevGray, g)
            if (foot > 0) {
                // Bilah bawah pada bingkai pertama jangan ikut dijahit di tengah.
                val s0 = strips[0]
                strips[0] = Bitmap.createBitmap(s0, 0, 0, w, h - foot)
                total -= foot
            }
        }
        val f = foot.coerceAtLeast(0)
        val take = minOf(dy, h - f)
        if (take <= 0) return false
        strips.add(Bitmap.createBitmap(cur, 0, h - f - take, w, take))
        total += take
        lastFooter?.recycle()
        lastFooter = if (f > 0) Bitmap.createBitmap(cur, 0, h - f, w, f) else null
        if (total >= maxHeight) full = true
        prev = cur; prevGray = g
        frames++
        return true
    }

    /** Menyatukan semua potongan. Null kalau tidak ada gulir sama sekali. */
    fun finish(): Bitmap? {
        if (strips.size < 2) { release(); return null }
        val extra = lastFooter?.height ?: 0
        val out = Bitmap.createBitmap(w, total + extra, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        var y = 0
        for (s in strips) { c.drawBitmap(s, 0f, y.toFloat(), null); y += s.height }
        lastFooter?.let { c.drawBitmap(it, 0f, y.toFloat(), null) }
        release()
        return out
    }

    fun release() {
        for (s in strips) if (!s.isRecycled) s.recycle()
        strips.clear()
        lastFooter?.recycle(); lastFooter = null
    }
}
