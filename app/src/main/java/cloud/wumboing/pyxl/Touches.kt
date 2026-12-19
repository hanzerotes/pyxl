package cloud.wumboing.pyxl

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Sentuhan jari di video memakai pengaturan sistem "Tampilkan ketukan".
 * Aplikasi biasa tidak bisa melihat sentuhan di aplikasi lain, jadi satu-satunya cara yang bersih adalah
 * menyalakan fitur bawaan Android selama merekam, lalu mengembalikannya. Butuh izin sekali lewat ADB.
 */
object Touches {
    const val PERM = "android.permission.WRITE_SECURE_SETTINGS"
    const val COMMAND = "adb shell pm grant cloud.wumboing.pyxl android.permission.WRITE_SECURE_SETTINGS"
    private const val KEY = "show_touches"

    fun granted(ctx: Context) = ctx.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("touch_state", Context.MODE_PRIVATE)

    /** Nyalakan selama merekam. Nilai asli disimpan supaya bisa dikembalikan, bahkan setelah aplikasi mati mendadak. */
    fun turnOn(ctx: Context) {
        if (!granted(ctx)) return
        try {
            val p = prefs(ctx)
            if (!p.contains("prev")) p.edit().putInt("prev", Settings.System.getInt(ctx.contentResolver, KEY, 0)).apply()
            Settings.System.putInt(ctx.contentResolver, KEY, 1)
        } catch (e: Throwable) { }
    }

    /** Kembalikan ke nilai sebelum merekam. Aman dipanggil berkali-kali. */
    fun restore(ctx: Context) {
        val p = prefs(ctx)
        if (!p.contains("prev")) return
        try {
            if (granted(ctx)) Settings.System.putInt(ctx.contentResolver, KEY, p.getInt("prev", 0))
        } catch (e: Throwable) { }
        p.edit().remove("prev").apply()
    }
}
