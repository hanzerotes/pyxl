package cloud.wumboing.pyxl

/** Menghitung activity PYXL yang sedang tampil. Nol berarti pengguna sudah keluar dari aplikasi. */
object AppVisibility {
    @Volatile var started = 0
    @Volatile var listener: (() -> Unit)? = null
    fun onStart() { started++; listener?.invoke() }
    fun onStop() { if (started > 0) started--; listener?.invoke() }
}
