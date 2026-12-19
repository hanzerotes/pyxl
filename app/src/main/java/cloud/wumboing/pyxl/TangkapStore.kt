package cloud.wumboing.pyxl

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONObject

/** Pengaturan Tangkap Layar. Hanya disimpan di HP ini. */
class TangkapStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("tangkap", Context.MODE_PRIVATE)

    var folder: String
        get() = p.getString("folder", "") ?: ""
        set(v) = p.edit().putString("folder", v).apply()
    var format: String // png | jpg
        get() = p.getString("format", "png") ?: "png"
        set(v) = p.edit().putString("format", if (v == "jpg") "jpg" else "png").apply()
    var quality: Int
        get() = p.getInt("quality", 92)
        set(v) = p.edit().putInt("quality", v.coerceIn(40, 100)).apply()
    var after: String // edit | save
        get() = p.getString("after", "edit") ?: "edit"
        set(v) = p.edit().putString("after", if (v == "save") "save" else "edit").apply()
    var delay: Int
        get() = p.getInt("delay", 0)
        set(v) = p.edit().putInt("delay", if (v == 3 || v == 5) v else 0).apply()
    var vibrate: Boolean
        get() = p.getBoolean("vibrate", true)
        set(v) = p.edit().putBoolean("vibrate", v).apply()
    var autoHide: Boolean // simbol setengah masuk ke tepi saat diam
        get() = p.getBoolean("autohide", true)
        set(v) = p.edit().putBoolean("autohide", v).apply()
    // Tanda centang panduan Vivo (diisi sendiri oleh pengguna; statusnya tidak bisa dibaca aplikasi).
    var vivoAuto: Boolean
        get() = p.getBoolean("vivo_auto", false)
        set(v) = p.edit().putBoolean("vivo_auto", v).apply()
    var vivoBattery: Boolean
        get() = p.getBoolean("vivo_batt", false)
        set(v) = p.edit().putBoolean("vivo_batt", v).apply()
    var vivoPopup: Boolean
        get() = p.getBoolean("vivo_popup", false)
        set(v) = p.edit().putBoolean("vivo_popup", v).apply()
    /** Awalan nama file: PYXL, Layar, atau Shot. */
    var prefix: String
        get() = p.getString("prefix", "PYXL") ?: "PYXL"
        set(v) = p.edit().putString("prefix", if (v in listOf("PYXL", "Layar", "Shot")) v else "PYXL").apply()
    /** Simpan ke subfolder per bulan, misalnya Pictures/PYXL/2026-12. */
    var monthFolder: Boolean
        get() = p.getBoolean("month", false)
        set(v) = p.edit().putBoolean("month", v).apply()
    var bubbleY: Int
        get() = p.getInt("by", 400)
        set(v) = p.edit().putInt("by", v).apply()
    var bubbleRight: Boolean
        get() = p.getBoolean("br", true)
        set(v) = p.edit().putBoolean("br", v).apply()

    /** Nama folder yang enak dibaca: "Memori internal · Pictures/PYXL". */
    fun label(): String {
        val f = folder
        if (f.isBlank()) return "Memori internal · Pictures/PYXL"
        return try {
            val id = DocumentsContract.getTreeDocumentId(Uri.parse(f))
            val vol = id.substringBefore(':')
            val path = id.substringAfter(':', "")
            val v = if (vol == "primary") "Memori internal" else "Kartu SD"
            if (path.isBlank()) v else "$v · $path"
        } catch (e: Exception) { "Folder pilihan" }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("folderLabel", label()).put("hasFolder", folder.isNotBlank())
        .put("format", format).put("quality", quality).put("after", after)
        .put("delay", delay).put("vibrate", vibrate)
}
