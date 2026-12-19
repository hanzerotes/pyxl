package cloud.wumboing.pyxl

import android.graphics.Bitmap
import android.graphics.RectF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Satu baris teks hasil OCR beserta kata-katanya (koordinat bitmap). */
class ScanLine(val text: String, val box: RectF, val words: List<Pair<String, RectF>>)

/** Data pribadi yang ditemukan. [kind]: phone, email, account. */
class Found(val kind: String, val box: RectF)

/**
 * OCR dan pencarian data pribadi. Semua berjalan di HP: model Latin ikut di dalam APK
 * dan tidak ada gambar yang dikirim ke mana pun.
 */
object TextScan {
    private val phone = Regex("""(?:\+62|62|0)\s?8\d{1,3}[\s.-]?\d{3,4}[\s.-]?\d{2,5}""")
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val digits = Regex("""\d(?:[ -]?\d){9,17}""")

    fun recognize(bmp: Bitmap, ok: (List<ScanLine>) -> Unit, fail: () -> Unit) {
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        rec.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { t ->
                val out = ArrayList<ScanLine>()
                for (b in t.textBlocks) for (l in b.lines) {
                    val lb = l.boundingBox ?: continue
                    val words = l.elements.mapNotNull { e -> e.boundingBox?.let { e.text to RectF(it) } }
                    out.add(ScanLine(l.text, RectF(lb), words))
                }
                rec.close(); ok(out)
            }
            .addOnFailureListener { rec.close(); fail() }
    }

    /** Cari nomor telepon, email, dan nomor panjang (rekening, kartu, NIK). Nama orang tidak dikenali. */
    fun findPersonal(lines: List<ScanLine>): List<Found> {
        val res = ArrayList<Found>()
        for (ln in lines) {
            if (ln.words.isEmpty()) continue
            // Gabung kata dengan spasi sambil mencatat rentang tiap kata.
            val sb = StringBuilder(); val spans = ArrayList<IntRange>()
            for ((i, w) in ln.words.withIndex()) { if (i > 0) sb.append(' '); val s = sb.length; sb.append(w.first); spans.add(s until sb.length) }
            val s = sb.toString()
            val taken = BooleanArray(s.length)
            fun add(kind: String, m: MatchResult) {
                if (m.range.any { taken[it] }) return
                for (i in m.range) taken[i] = true
                var box: RectF? = null
                for ((i, sp) in spans.withIndex()) if (sp.first <= m.range.last && sp.last >= m.range.first) {
                    val r = ln.words[i].second
                    box = if (box == null) RectF(r) else box.also { it.union(r) }
                }
                if (box != null) res.add(Found(kind, box))
            }
            email.findAll(s).forEach { add("email", it) }
            phone.findAll(s).forEach { add("phone", it) }
            digits.findAll(s).forEach { add("account", it) }
        }
        return res
    }
}
