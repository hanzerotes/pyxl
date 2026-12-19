package cloud.wumboing.pyxl

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract

/** Pengaturan Rekam Layar. Hanya disimpan di HP ini. */
class RecStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("rekam", Context.MODE_PRIVATE)

    /** Tinggi sisi pendek: 480, 720, 1080, atau 0 = ukuran asli layar. */
    var res: Int
        get() = p.getInt("res", 720)
        set(v) = p.edit().putInt("res", if (v == 480 || v == 1080 || v == 0) v else 720).apply()
    var fps: Int
        get() = p.getInt("fps", 30)
        set(v) = p.edit().putInt("fps", if (v == 24 || v == 60) v else 30).apply()
    /** Mbps pada 1080p; dikalikan rasio piksel untuk resolusi lain. */
    var mbps: Int
        get() = p.getInt("mbps", 6)
        set(v) = p.edit().putInt("mbps", if (v == 3 || v == 12) v else 6).apply()
    /** none | device | mic | both */
    var audio: String
        get() {
            val a = p.getString("audio", "none") ?: "none"
            return if (Build.VERSION.SDK_INT < 29 && (a == "device" || a == "both")) "mic" else a
        }
        set(v) = p.edit().putString("audio", if (v in listOf("device", "mic", "both")) v else "none").apply()
    var folder: String
        get() = p.getString("folder", "") ?: ""
        set(v) = p.edit().putString("folder", v).apply()
    var delay: Int
        get() = p.getInt("delay", 3)
        set(v) = p.edit().putInt("delay", if (v == 0 || v == 5) v else 3).apply()
    var vibrate: Boolean
        get() = p.getBoolean("vibrate", true)
        set(v) = p.edit().putBoolean("vibrate", v).apply()
    var stopOnOff: Boolean
        get() = p.getBoolean("stopoff", true)
        set(v) = p.edit().putBoolean("stopoff", v).apply()
    /** Simbol melayang saat merekam. Default mati: simbol IKUT terekam di video. */
    var pill: Boolean
        get() = p.getBoolean("pill", false)
        set(v) = p.edit().putBoolean("pill", v).apply()

    /** Tampilkan sentuhan jari di video lewat pengaturan sistem "Tampilkan ketukan". Default mati. */
    var touches: Boolean
        get() = p.getBoolean("touches", false)
        set(v) = p.edit().putBoolean("touches", v).apply()

    fun label(): String {
        val f = folder
        if (f.isBlank()) return "Memori internal · Movies/PYXL"
        return try {
            val id = DocumentsContract.getTreeDocumentId(Uri.parse(f))
            val v = if (id.substringBefore(':') == "primary") "Memori internal" else "Kartu SD"
            val path = id.substringAfter(':', "")
            if (path.isBlank()) v else "$v · $path"
        } catch (e: Exception) { "Folder pilihan" }
    }

    fun resLabel() = if (res == 0) "Asli" else "${res}p"
    fun audioLabel() = when (audio) { "device" -> "Suara device"; "mic" -> "Mikrofon"; "both" -> "Device + mik"; else -> "Tanpa suara" }

    /** Perkiraan MB per menit untuk ditampilkan di pengaturan. */
    fun mbPerMinute(w: Int, h: Int): Int {
        val (ew, eh) = ScreenRecorder.fit(w, h, res)
        return (ScreenRecorder.bitrate(ew, eh, mbps, fps) / 8.0 * 60 / 1_000_000 + (if (audio == "none") 0 else 1)).toInt().coerceAtLeast(1)
    }
}
