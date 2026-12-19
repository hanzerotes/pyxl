package cloud.wumboing.pyxl

import kotlin.math.abs

/**
 * Inti penjahit tangkapan panjang. Murni hitungan di atas larik abu-abu (tanpa Android)
 * supaya bisa diuji di JVM biasa.
 */
object Stitch {
    class Gray(val w: Int, val h: Int, val d: ByteArray) {
        fun at(x: Int, y: Int) = d[y * w + x].toInt() and 0xff
    }

    /** Rata-rata blok 4x4. */
    fun down4(g: Gray): Gray {
        val w = g.w / 4; val h = g.h / 4
        val o = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0
            for (j in 0 until 4) for (i in 0 until 4) s += g.at(x * 4 + i, y * 4 + j)
            o[y * w + x] = (s / 16).toByte()
        }
        return Gray(w, h, o)
    }

    private fun meanDiff(a: Gray, b: Gray): Double {
        var s = 0L; var n = 0
        var y = 0
        while (y < a.h) { var x = 0; while (x < a.w) { s += abs(a.at(x, y) - b.at(x, y)); n++; x += 4 }; y += 4 }
        return if (n == 0) 0.0 else s.toDouble() / n
    }

    /**
     * Seberapa jauh isi bergeser ke atas dari [prev] ke [cur] (dalam baris, skala penuh).
     * 0 = layar diam, -1 = tak ketemu yang cocok.
     */
    fun shift(prev: Gray, cur: Gray): Int {
        if (prev.w != cur.w || prev.h != cur.h) return -1
        if (meanDiff(prev, cur) < 0.8) return 0
        val p4 = down4(prev); val c4 = down4(cur)
        val h4 = c4.h; val w4 = c4.w
        val y0 = h4 / 4; val y1 = h4 / 2
        if (y1 - y0 < 8) return -1

        // Pita harus punya isi; pita polos cocok di mana saja.
        var sum = 0L; var sq = 0L; var n = 0
        for (y in y0 until y1) { var x = 0; while (x < w4) { val v = c4.at(x, y); sum += v; sq += v * v; n++; x += 2 } }
        val mean = sum.toDouble() / n
        val variance = sq.toDouble() / n - mean * mean
        if (variance < 64.0) return -1

        val maxDy = h4 - 1 - y1
        var best = -1; var bestSum = Long.MAX_VALUE
        val count = (y1 - y0) * ((w4 + 1) / 2)
        for (dy in 1..maxDy) {
            var s = 0L
            var y = y0
            while (y < y1 && s < bestSum) {
                var x = 0
                while (x < w4) { s += abs(c4.at(x, y) - p4.at(x, y + dy)); x += 2 }
                y++
            }
            if (s < bestSum) { bestSum = s; best = dy }
        }
        if (best < 0 || bestSum.toDouble() / count > 40.0) return -1

        // Haluskan di skala penuh.
        val fy0 = y0 * 4; val fy1 = y1 * 4
        var bestF = -1; var bestE = Double.MAX_VALUE
        for (dy in (best * 4 - 4)..(best * 4 + 4)) {
            if (dy < 1 || fy1 + dy >= cur.h) continue
            var s = 0L; var c = 0
            var y = fy0
            while (y < fy1) { var x = 0; while (x < cur.w) { s += abs(cur.at(x, y) - prev.at(x, y + dy)); c++; x += 2 }; y += 3 }
            val e = s.toDouble() / c
            if (e < bestE) { bestE = e; bestF = dy }
        }
        return if (bestF > 0 && bestE <= 10.0) bestF else -1
    }

    /** Berapa baris paling bawah yang sama persis di kedua bingkai (bilah tetap di bawah layar). */
    fun staticBottom(prev: Gray, cur: Gray): Int {
        val cap = cur.h / 4
        var r = 0
        while (r < cap) {
            val y = cur.h - 1 - r
            var s = 0L; var n = 0
            var x = 0
            while (x < cur.w) { s += abs(cur.at(x, y) - prev.at(x, y)); n++; x += 4 }
            if (s.toDouble() / n > 1.5) break
            r++
        }
        return r
    }
}
