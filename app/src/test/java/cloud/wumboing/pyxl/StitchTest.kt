package cloud.wumboing.pyxl

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class StitchTest {
    private val w = 360
    private val h = 800

    private fun page(total: Int): ByteArray {
        val r = Random(7)
        val d = ByteArray(w * total)
        var y = 0
        while (y < total) {
            val bh = 6 + r.nextInt(18); val shade = r.nextInt(256)
            for (yy in y until minOf(total, y + bh)) for (x in 0 until w) {
                val on = ((x / (4 + (y % 7))) % 3 != 0)
                d[yy * w + x] = (if (on) shade else 255 - shade).toByte()
            }
            y += bh
        }
        return d
    }

    /** Bingkai layar: bilah atas [head] dan bawah [foot] tetap, isi di tengah bergeser sebesar [off]. */
    private fun frame(p: ByteArray, off: Int, head: Int = 70, foot: Int = 60): Stitch.Gray {
        val o = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            o[y * w + x] = when {
                y < head -> 30
                y >= h - foot -> 200.toByte()
                else -> p[(y + off) * w + x]
            }
        }
        return Stitch.Gray(w, h, o)
    }

    @Test fun findsShift() {
        val p = page(5000)
        for ((off, step) in listOf(0 to 130, 100 to 257, 700 to 300, 300 to 9)) {
            assertEquals(step, Stitch.shift(frame(p, off), frame(p, off + step)))
        }
    }

    @Test fun staticScreenIsZero() {
        val p = page(5000)
        assertEquals(0, Stitch.shift(frame(p, 0), frame(p, 0)))
    }

    @Test fun tooFarIsRejected() {
        val p = page(5000)
        assertEquals(-1, Stitch.shift(frame(p, 0), frame(p, 700)))
    }

    @Test fun flatPageIsRejected() {
        val a = Stitch.Gray(w, h, ByteArray(w * h) { 255.toByte() })
        val b = Stitch.Gray(w, h, ByteArray(w * h) { 254.toByte() })
        assertEquals(-1, Stitch.shift(a, b))
    }

    @Test fun detectsStickyFooter() {
        val p = page(5000)
        assertEquals(60, Stitch.staticBottom(frame(p, 0), frame(p, 150)))
    }

    @Test fun sizeFitIsEvenAndKeepsRatio() {
        val (w1, h1) = ScreenRecorder.fit(1080, 2400, 720)
        assertEquals(720, w1); assertEquals(1600, h1)
        val (w2, h2) = ScreenRecorder.fit(1080, 2400, 0)
        assertEquals(1080, w2); assertEquals(2400, h2)
        val (w3, h3) = ScreenRecorder.fit(721, 1601, 480)
        assertEquals(0, w3 % 2); assertEquals(0, h3 % 2)
    }
}
