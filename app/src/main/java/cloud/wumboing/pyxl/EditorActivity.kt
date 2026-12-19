package cloud.wumboing.pyxl

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/**
 * Editor hasil tangkapan: potong (rasio, putar, balik, ukuran) dan beri coretan
 * (pena, sorot, panah, teks, sensor), lalu simpan ke folder simpan.
 * Coretan dikunci (digabung ke gambar) sebelum kembali ke Potong.
 */
class EditorActivity : Activity() {
    private lateinit var crop: CropView
    private lateinit var annot: AnnotView
    private lateinit var info: TextView
    private lateinit var store: TangkapStore
    private lateinit var optCrop: View
    private lateinit var optDraw: View
    private lateinit var optRedact: View
    private lateinit var optOcr: LinearLayout
    private lateinit var optAuto: LinearLayout
    private var scanBase: android.graphics.Bitmap? = null
    private var scanLines: List<ScanLine>? = null
    private var scanBusy = false
    private var autoMode = 1
    private var found: List<Found> = emptyList()
    private val groupOn = hashMapOf("phone" to true, "email" to true, "account" to false)
    private lateinit var undoBtn: IconView
    private lateinit var redoBtn: IconView
    private val toolBtns = HashMap<String, LinearLayout>()
    private var mode = "crop"
    private var outScale = 1f
    private var saving = false
    private var recreating = false
    private val ratioChips = ArrayList<TextView>()
    private val colorDots = ArrayList<View>()
    private val sizeChips = ArrayList<TextView>()
    private val redactChips = ArrayList<TextView>()
    private var d = 1f

    private fun dp(v: Int) = (v * d).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = TangkapStore(this)
        d = resources.displayMetrics.density

        val bmp = PendingShot.take()
        if (bmp == null) { Toast.makeText(this, "Tangkapan tidak ditemukan", Toast.LENGTH_SHORT).show(); finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }

        // Bar atas
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(28), dp(8), dp(8)) }
        top.addView(button("Batal", Color.TRANSPARENT, 0xFFF4F1E8.toInt()) { finish() })
        info = TextView(this).apply { setTextColor(0xFF9A9CA3.toInt()); textSize = 12f; gravity = Gravity.CENTER; maxLines = 2 }
        top.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(button("Salin", 0xFF26282E.toInt(), 0xFFF4F1E8.toInt()) { save(true) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        top.addView(button("Simpan", 0xFFD6FF3D.toInt(), Color.BLACK) { save(false) })
        root.addView(top)

        // Kanvas
        val stage = FrameLayout(this)
        crop = CropView(this).apply { setBitmap(bmp) }
        annot = AnnotView(this).apply { visibility = View.GONE }
        annot.onChange = { updateUndo() }
        annot.onText = { x, y -> askText(x, y) }
        stage.addView(crop, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        stage.addView(annot, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Pilihan sesuai alat
        optCrop = buildCropOptions()
        optDraw = buildDrawOptions()
        optRedact = buildRedactOptions()
        optOcr = panel(); optAuto = panel()
        root.addView(optCrop); root.addView(optDraw); root.addView(optRedact); root.addView(optOcr); root.addView(optAuto)

        // Baris alat
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(2), dp(4), dp(14)) }
        val tabs = LinearLayout(this)
        for ((id, label) in listOf("crop" to "Potong", "pen" to "Coret", "arrow" to "Panah", "text" to "Teks", "marker" to "Sorot", "redact" to "Sensor", "ocr" to "OCR", "auto" to "Otomatis")) {
            val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(10), dp(6), dp(10), dp(6)) }
            t.addView(IconView(this, id).apply { color = 0xFFF4F1E8.toInt() }, LinearLayout.LayoutParams(dp(28), dp(28)))
            t.addView(TextView(this).apply { text = label; textSize = 11f; setTextColor(0xFFF4F1E8.toInt()); gravity = Gravity.CENTER })
            t.setOnClickListener { setMode(id) }
            toolBtns[id] = t
            tabs.addView(t)
        }
        bar.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tabs) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        undoBtn = IconView(this, "undo"); redoBtn = IconView(this, "redo")
        undoBtn.setOnClickListener { annot.undo() }
        redoBtn.setOnClickListener { annot.redo() }
        bar.addView(undoBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(redoBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(bar)

        setContentView(root)
        crop.setOnTouchListener { v, e -> v.onTouchEvent(e).also { refresh() } }
        applyMode()
        updateUndo()
        refresh()
    }

    // ---------- komponen kecil ----------
    private fun button(t: String, bg: Int, fg: Int, run: () -> Unit) = TextView(this).apply {
        text = t; setTextColor(fg); setTypeface(null, Typeface.BOLD); textSize = 15f; gravity = Gravity.CENTER
        setBackgroundColor(bg); setPadding(dp(16), dp(10), dp(16), dp(10)); setOnClickListener { run() }
    }

    private fun chip(t: String, on: Boolean, run: () -> Unit) = TextView(this).apply {
        text = t; textSize = 14f; gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8))
        setOnClickListener { run() }
        mark(this, on)
    }

    private fun mark(t: TextView, on: Boolean) {
        t.setBackgroundColor(if (on) 0xFFD6FF3D.toInt() else 0xFF15161A.toInt())
        t.setTextColor(if (on) Color.BLACK else 0xFFF4F1E8.toInt())
        t.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun scroller(row: LinearLayout): View = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        setPadding(dp(8), dp(6), dp(8), dp(6))
        addView(row)
    }

    private fun gap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) }

    private fun buildCropOptions(): View {
        val screenRatio = resources.displayMetrics.widthPixels.toFloat() / resources.displayMetrics.heightPixels
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val opts = listOf<Pair<String, Float?>>("Bebas" to null, "1:1" to 1f, "4:5" to 0.8f, "16:9" to 16f / 9f, "Layar" to screenRatio)
        opts.forEachIndexed { i, o ->
            val c = chip(o.first, i == 0) { crop.ratio = o.second; ratioChips.forEachIndexed { j, t -> mark(t, j == i) }; refresh() }
            ratioChips.add(c); row.addView(c, gap())
        }
        row.addView(chip("Putar", false) { crop.rotate(); refresh() }, gap())
        row.addView(chip("Balik", false) { crop.flip(); refresh() }, gap())
        val sc = chip("Ukuran 100%", false) { }
        sc.setOnClickListener { outScale = when (outScale) { 1f -> .75f; .75f -> .5f; else -> 1f }; sc.text = "Ukuran ${(outScale * 100).toInt()}%"; refresh() }
        row.addView(sc, gap())
        return scroller(row)
    }

    private fun buildDrawOptions(): View {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val colors = intArrayOf(0xFFFF6B4A.toInt(), 0xFFD6FF3D.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFD60A.toInt(), 0xFF0A84FF.toInt(), 0xFFFF3B30.toInt())
        colors.forEachIndexed { i, c ->
            val v = View(this)
            v.setOnClickListener { annot.color = c; colorDots.forEachIndexed { j, dv -> dotStyle(dv, colors[j], j == i) } }
            colorDots.add(v)
            dotStyle(v, c, i == 0)
            row.addView(v, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(8) })
        }
        row.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        listOf("S", "M", "L").forEachIndexed { i, s ->
            val c = chip(s, i == 1) { annot.sizeIdx = i; sizeChips.forEachIndexed { j, t -> mark(t, j == i) } }
            sizeChips.add(c); row.addView(c, gap())
        }
        return scroller(row)
    }

    private fun dotStyle(v: View, c: Int, on: Boolean) {
        v.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(c)
            setStroke(if (on) dp(3) else dp(1), if (on) 0xFFF4F1E8.toInt() else 0xFF55575E.toInt())
        }
    }

    private fun buildRedactOptions(): View {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        listOf("Blur", "Pixel", "Hitam").forEachIndexed { i, s ->
            val c = chip(s, i == 0) { annot.redactMode = i; redactChips.forEachIndexed { j, t -> mark(t, j == i) } }
            redactChips.add(c); row.addView(c, gap())
        }
        row.addView(TextView(this).apply { text = "Kuat"; textSize = 12f; setTextColor(0xFF9A9CA3.toInt()); setPadding(dp(8), 0, dp(4), 0) })
        row.addView(SeekBar(this).apply {
            max = 9; progress = 5
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { annot.strength = p + 1 }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(dp(140), ViewGroup.LayoutParams.WRAP_CONTENT))
        return scroller(row)
    }

    // ---------- OCR dan sensor otomatis ----------
    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(10)); setBackgroundColor(0xFF18191C.toInt()); visibility = View.GONE
    }
    private fun label(t: String, color: Int = 0xFF9A9A96.toInt(), sp: Float = 11f) = TextView(this).apply { text = t; textSize = sp; setTextColor(color); setTypeface(null, Typeface.BOLD) }

    private fun runScan() {
        val b = annot.baseBitmap() ?: return
        if (scanBase === b && scanLines != null) { showScanResult(); return }
        if (scanBusy) return
        scanBusy = true
        optOcr.removeAllViews(); optAuto.removeAllViews()
        val wait = "Memindai teks di ponsel…"
        optOcr.addView(label(wait)); optAuto.addView(label(wait))
        TextScan.recognize(b, { lines ->
            scanBusy = false; scanBase = b; scanLines = lines
            if (!isDestroyed) showScanResult()
        }, {
            scanBusy = false
            if (!isDestroyed) { optOcr.removeAllViews(); optAuto.removeAllViews(); optOcr.addView(label("Pemindaian gagal. Coba lagi.")); optAuto.addView(label("Pemindaian gagal. Coba lagi.")) }
        })
    }

    private fun showScanResult() {
        val lines = scanLines ?: return
        if (mode == "ocr") buildOcr(lines) else if (mode == "auto") buildAuto(lines)
    }

    private fun buildOcr(lines: List<ScanLine>) {
        optOcr.removeAllViews()
        annot.marks = lines.map { AnnotView.Mark(it.box, "") }
        val head = LinearLayout(this)
        head.addView(label("TEKS TERDETEKSI"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(label("${lines.size} baris"))
        optOcr.addView(head)
        if (lines.isEmpty()) { optOcr.addView(label("Tidak ada teks yang terbaca.", 0xFFF4F1E8.toInt(), 14f)); return }
        val all = lines.joinToString("\n") { it.text }
        val sv = android.widget.ScrollView(this)
        sv.addView(TextView(this).apply { text = all; textSize = 14f; setTextColor(0xFFF4F1E8.toInt()); setPadding(0, dp(8), 0, dp(8)) })
        optOcr.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)))
        val row = LinearLayout(this)
        row.addView(button("Salin semua", 0xFFD6FF3D.toInt(), Color.BLACK) { copyText(all) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        row.addView(button("Pilih baris", 0xFF26282E.toInt(), 0xFFF4F1E8.toInt()) { pickLines(lines) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        optOcr.addView(row)
        optOcr.addView(label("Diproses di ponsel. Tidak ada data dikirim."), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
    }

    private fun copyText(t: String) {
        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("OCR", t))
        Toast.makeText(this, "Teks disalin", Toast.LENGTH_SHORT).show()
    }

    private fun pickLines(lines: List<ScanLine>) {
        val chosen = BooleanArray(lines.size)
        AlertDialog.Builder(this).setTitle("Pilih baris")
            .setMultiChoiceItems(lines.map { it.text }.toTypedArray(), chosen) { _, i, c -> chosen[i] = c }
            .setPositiveButton("Salin") { _, _ ->
                val t = lines.filterIndexed { i, _ -> chosen[i] }.joinToString("\n") { it.text }
                if (t.isNotEmpty()) copyText(t)
            }.setNegativeButton("Batal", null).show()
    }

    private val kindName = linkedMapOf("phone" to "No. telepon", "email" to "Email", "account" to "Rekening / kartu")

    private fun buildAuto(lines: List<ScanLine>) {
        optAuto.removeAllViews()
        found = TextScan.findPersonal(lines)
        applyMarks()
        optAuto.addView(label("DITEMUKAN ${found.size} DATA PRIBADI"))
        if (found.isEmpty()) {
            optAuto.addView(label("Tidak ada nomor telepon, email, atau rekening yang terdeteksi. Nama orang tidak dikenali otomatis, sensor manual lewat alat Sensor.", 0xFFF4F1E8.toInt(), 13f), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
            return
        }
        val btn = button("", 0xFFD6FF3D.toInt(), Color.BLACK) { applyAuto() }
        fun updateBtn() { val n = found.count { groupOn[it.kind] == true }; btn.text = "Sensor $n item"; btn.alpha = if (n == 0) 0.4f else 1f }
        for ((k, name) in kindName) {
            val n = found.count { it.kind == k }
            if (n == 0) continue
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
            val box = TextView(this).apply { gravity = Gravity.CENTER; textSize = 14f; setTypeface(null, Typeface.BOLD) }
            fun paintBox() { val on = groupOn[k] == true; box.text = if (on) "✓" else ""; box.setTextColor(Color.BLACK); box.setBackgroundColor(if (on) 0xFFD6FF3D.toInt() else 0xFF2A2C31.toInt()) }
            paintBox()
            r.addView(box, LinearLayout.LayoutParams(dp(26), dp(26)).apply { rightMargin = dp(12) })
            r.addView(TextView(this).apply { text = name; textSize = 15f; setTextColor(0xFFF4F1E8.toInt()); setTypeface(null, Typeface.BOLD) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(label("$n item"))
            r.setOnClickListener { groupOn[k] = groupOn[k] != true; paintBox(); applyMarks(); updateBtn() }
            optAuto.addView(r)
        }
        val modes = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
        val chips = ArrayList<TextView>()
        listOf("Blur", "Pixel", "Hitam").forEachIndexed { i, n ->
            val c = chip(n, i == autoMode) { autoMode = i; chips.forEachIndexed { j, t -> mark(t, j == i) } }
            chips.add(c); modes.addView(c, gap())
        }
        optAuto.addView(modes)
        updateBtn()
        optAuto.addView(btn)
        optAuto.addView(label("Selalu periksa hasilnya sebelum dibagikan."), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
    }

    private fun applyMarks() { annot.marks = found.map { AnnotView.Mark(it.box, kindName[it.kind] ?: "", groupOn[it.kind] == true) } }

    private fun applyAuto() {
        val rects = found.filter { groupOn[it.kind] == true }.map { it.box }
        if (rects.isEmpty()) return
        annot.redactMode = autoMode
        val n = annot.redactRects(rects, autoMode)
        annot.marks = emptyList()
        found = emptyList(); optAuto.removeAllViews()
        optAuto.addView(label(if (n > 0) "$n area disensor. Pakai Undo kalau salah." else "Tidak ada area yang bisa disensor.", 0xFFF4F1E8.toInt(), 14f))
        Toast.makeText(this, "$n area disensor", Toast.LENGTH_SHORT).show()
    }

    // ---------- alat ----------
    private fun setMode(m: String) {
        if (m == mode) return
        val was = mode
        if (m == "crop") {
            if (annot.hasItems()) {
                val b = annot.render(1f)
                if (b != null) {
                    crop.setBitmap(b)
                    Toast.makeText(this, "Coretan dikunci sebelum memotong", Toast.LENGTH_SHORT).show()
                }
            }
        } else if (was == "crop") {
            val b = crop.result(1f)
            if (b != null) annot.setBase(b)
        }
        mode = m
        if (m != "crop") annot.tool = m
        applyMode()
        refresh()
    }

    private fun applyMode() {
        val crop_ = mode == "crop"
        crop.visibility = if (crop_) View.VISIBLE else View.GONE
        annot.visibility = if (crop_) View.GONE else View.VISIBLE
        optCrop.visibility = if (crop_) View.VISIBLE else View.GONE
        optRedact.visibility = if (mode == "redact") View.VISIBLE else View.GONE
        optOcr.visibility = if (mode == "ocr") View.VISIBLE else View.GONE
        optAuto.visibility = if (mode == "auto") View.VISIBLE else View.GONE
        optDraw.visibility = if (crop_ || mode == "redact" || mode == "ocr" || mode == "auto") View.GONE else View.VISIBLE
        if (mode == "ocr" || mode == "auto") runScan() else annot.marks = emptyList()
        for ((id, v) in toolBtns) v.setBackgroundColor(if (id == mode) 0xFF26282E.toInt() else Color.TRANSPARENT)
        updateUndo()
    }

    private fun updateUndo() {
        undoBtn.alpha = if (annot.canUndo()) 1f else 0.3f
        redoBtn.alpha = if (annot.canRedo()) 1f else 0.3f
    }

    private fun askText(x: Float, y: Float) {
        val et = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; hint = "Tulis teks"; setPadding(dp(20), dp(16), dp(20), dp(16)) }
        AlertDialog.Builder(this).setTitle("Teks").setView(et)
            .setPositiveButton("Tambah") { _, _ -> annot.addText(et.text.toString(), x, y) }
            .setNegativeButton("Batal", null).show()
    }

    private fun refresh() {
        info.text = (if (mode == "crop") crop.cropSize() else "Coret") + "  ·  " + store.label()
    }

    private fun save(copyToo: Boolean) {
        if (saving) return
        saving = true
        val out = if (mode == "crop") crop.result(outScale) else annot.render(outScale)
        if (out == null) { saving = false; return }
        Thread {
            val size = "${out.width}×${out.height}"
            val uri = ShotSaver.save(this, out, store)
            out.recycle()
            runOnUiThread {
                saving = false
                if (uri != null) {
                    val copied = copyToo && Share.copy(this, listOf(uri))
                    Toast.makeText(this, if (copied) "Tersimpan dan disalin" else "Tersimpan di " + store.label(), Toast.LENGTH_SHORT).show()
                    ResultNotifier.showImage(this, uri, size, store.label())
                    finish()
                } else Toast.makeText(this, "Gagal menyimpan. Cek folder simpan di PYXL.", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreating = true
        recreate() // ambil tangkapan baru dari PendingShot
    }

    override fun onStart() { super.onStart(); AppVisibility.onStart() }
    override fun onStop() { super.onStop(); AppVisibility.onStop() }
    override fun onDestroy() {
        if (!recreating) CaptureService.instance?.editorClosed()
        super.onDestroy()
    }
}
