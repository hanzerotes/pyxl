package cloud.wumboing.pyxl

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cloud.wumboing.pyxl.ui.GalleryScreen
import cloud.wumboing.pyxl.ui.HomeScreen
import cloud.wumboing.pyxl.ui.RekamScreen
import cloud.wumboing.pyxl.ui.RekamSetelanScreen
import cloud.wumboing.pyxl.ui.TangkapScreen
import cloud.wumboing.pyxl.ui.AturScreen
import cloud.wumboing.pyxl.ui.PyxlTheme
import cloud.wumboing.pyxl.ui.TabBar
import cloud.wumboing.pyxl.ui.Th
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb

/** Beranda PYXL: dua kartu, Tangkap layar dan Rekam layar. Semua layar ditulis dengan Compose. */
class HomeActivity : ComponentActivity() {
    val store by lazy { TangkapStore(this) }
    val rstore by lazy { RecStore(this) }
    val tick = mutableIntStateOf(0)

    private var flow = "" // "tk" atau "rec": alur izin yang sedang berjalan
    private var askedNotif = false
    private var askedMic = false
    private var pickFor = "tk"

    fun refresh() { tick.intValue++ }
    fun overlayOk() = Settings.canDrawOverlays(this)
    fun notifOk() = Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED
    fun micOk() = Build.VERSION.SDK_INT < 23 || checkSelfPermission("android.permission.RECORD_AUDIO") == PackageManager.PERMISSION_GRANTED

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---- pemilih folder (dipakai Tangkap dan Rekam) ----
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                if (pickFor == "rec") rstore.folder = uri.toString() else store.folder = uri.toString()
            } catch (e: Exception) { toast("Folder ini tidak bisa dipakai") }
        }
        refresh()
    }
    fun tkPickFolder() { pickFor = "tk"; folderPicker.launch(null) }
    fun recPickFolder() { pickFor = "rec"; folderPicker.launch(null) }

    // ---- alur izin ----
    private val overlayAsk = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { step() }
    private val notifAsk = registerForActivityResult(ActivityResultContracts.RequestPermission()) { step() }
    private val micAsk = registerForActivityResult(ActivityResultContracts.RequestPermission()) { step() }
    private val projectionAsk = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        val f = flow; flow = ""
        if (r.resultCode == Activity.RESULT_OK && d != null) {
            if (f == "rec") RecordService.start(this, r.resultCode, d) else CaptureService.start(this, r.resultCode, d)
        } else toast(if (f == "rec") "Izin rekam layar ditolak" else "Izin tangkap layar ditolak")
        window.decorView.postDelayed({ refresh() }, 600)
    }

    fun tkStart() { flow = "tk"; step() }
    fun recStart() {
        if (RecordService.state != 0) return
        flow = "rec"; step()
    }

    /** Urutan izin: di atas aplikasi lain, notifikasi, mikrofon (kalau perlu), lalu izin layar. */
    private fun step() {
        refresh()
        if (flow.isEmpty()) return
        if (!Settings.canDrawOverlays(this)) {
            overlayAsk.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (!notifOk() && !askedNotif) {
            askedNotif = true
            notifAsk.launch("android.permission.POST_NOTIFICATIONS")
            return
        }
        if (flow == "rec" && rstore.audio != "none" && !micOk() && !askedMic) {
            askedMic = true
            micAsk.launch("android.permission.RECORD_AUDIO")
            return
        }
        askedNotif = false; askedMic = false
        if (flow == "tk" && CaptureService.running) { flow = ""; return }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionAsk.launch(mpm.createScreenCaptureIntent())
    }

    /** Tombol di beranda: 0 penuh, 1 area, 2 panjang. Layanan harus aktif; PYXL disembunyikan dulu supaya tidak ikut tertangkap. */
    fun tkShot(kind: Int) {
        if (!CaptureService.running) { toast("Aktifkan simbol dulu, lalu pilih lagi"); tkStart(); return }
        moveTaskToBack(true)
        window.decorView.postDelayed({ CaptureService.run(kind) }, 500)
    }

    fun tkStop() { CaptureService.stop(this); window.decorView.postDelayed({ refresh() }, 500) }
    fun recStop() { RecordService.stop(this); window.decorView.postDelayed({ refresh() }, 1500) }
    fun recPause() {
        if (RecordService.state == 0) return
        startService(Intent(this, RecordService::class.java).setAction(RecordService.ACTION_PAUSE))
        window.decorView.postDelayed({ refresh() }, 400)
    }

    // ---- berkas hasil ----
    fun open(uri: String, video: Boolean) {
        val u = Uri.parse(uri)
        val ok = if (video) allowedVideo(u) else ShotSaver.allowed(store, u)
        if (!ok) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, if (video) "video/*" else "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) { toast("Tidak ada aplikasi untuk membukanya") }
    }

    private fun allowedVideo(u: Uri): Boolean {
        val s = u.toString()
        return s.startsWith("content://media/") || (rstore.folder.isNotBlank() && s.startsWith(rstore.folder))
    }

    fun tkOpen(uri: String) = open(uri, false)

    fun share(uris: List<String>, video: Boolean) {
        val list = uris.map { Uri.parse(it) }.filter { if (video) allowedVideo(it) else ShotSaver.allowed(store, it) }
        Share.send(this, list, if (video) "video/*" else "image/*")
    }

    fun copy(uris: List<String>) {
        val list = uris.map { Uri.parse(it) }.filter { ShotSaver.allowed(store, it) }
        toast(if (Share.copy(this, list)) "Disalin" else "Gagal menyalin")
    }

    fun tkEdit(uri: String) {
        val u = Uri.parse(uri)
        if (!ShotSaver.allowed(store, u)) return
        Thread {
            try {
                val bmp = contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) } ?: throw IllegalStateException()
                PendingShot.bmp = bmp
                runOnUiThread { startActivity(Intent(this, EditorActivity::class.java).putExtra("source", uri)) }
            } catch (e: Throwable) { runOnUiThread { toast("Gagal membuka editor") } }
        }.start()
    }

    fun tkDelete(uri: String) {
        Thread {
            val ok = ShotSaver.delete(this, store, Uri.parse(uri))
            runOnUiThread { toast(if (ok) "Dihapus" else "Gagal menghapus"); refresh() }
        }.start()
    }

    fun tkDeleteMany(uris: List<String>) {
        Thread {
            var ok = 0
            for (u in uris) if (ShotSaver.delete(this, store, Uri.parse(u))) ok++
            runOnUiThread { toast(if (ok == uris.size) "$ok dihapus" else "$ok dari ${uris.size} dihapus"); refresh() }
        }.start()
    }

    fun recDelete(uri: String) {
        Thread {
            val ok = RecSaver.delete(this, rstore, Uri.parse(uri))
            runOnUiThread { toast(if (ok) "Dihapus" else "Gagal menghapus"); refresh() }
        }.start()
    }

    fun tkOpenAppSettings() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        catch (e: Exception) { toast("Pengaturan tidak bisa dibuka") }
    }

    fun tkOpenBatterySettings() {
        try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        catch (e: Exception) { tkOpenAppSettings() }
    }

    // ---- layar ----
    private var screen by mutableStateOf("home")

    private fun handle(i: Intent?) {
        i ?: return
        when {
            i.getBooleanExtra("tk_start", false) -> { i.removeExtra("tk_start"); screen = "tangkap"; if (!CaptureService.running) tkStart() }
            i.getBooleanExtra("rec_start", false) -> { i.removeExtra("rec_start"); screen = "rekam"; recStart() }
            i.hasExtra("edit_uri") -> { val u = i.getStringExtra("edit_uri"); i.removeExtra("edit_uri"); if (u != null) tkEdit(u) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Th.init(this)
        if (savedInstanceState == null) handle(intent)
        setContent {
            BackHandler(enabled = screen != "home") {
                screen = when (screen) {
                    "rekam_setelan" -> "rekam"
                    else -> "home"
                }
            }
            PyxlTheme {
                val barColor = cloud.wumboing.pyxl.ui.Ink.toArgb()
                val darkBars = Th.dark
                androidx.compose.runtime.SideEffect {
                    window.statusBarColor = barColor; window.navigationBarColor = barColor
                    val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                    c.isAppearanceLightStatusBars = !darkBars; c.isAppearanceLightNavigationBars = !darkBars
                }
                val tab = when (screen) { "home", "tangkap" -> 0; "tk_hasil" -> 1; "rekam", "rekam_setelan" -> 2; else -> 3 }
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        when (screen) {
                            "tangkap" -> TangkapScreen(this@HomeActivity, onGallery = { screen = "tk_hasil" }, onClose = { screen = "home" })
                            "tk_hasil" -> GalleryScreen(this@HomeActivity, onClose = { screen = "home" })
                            "rekam" -> RekamScreen(this@HomeActivity, onSetelan = { screen = "rekam_setelan" }, onClose = { screen = "home" })
                            "rekam_setelan" -> RekamSetelanScreen(this@HomeActivity, onClose = { screen = "rekam" })
                            "umum" -> AturScreen(this@HomeActivity) { screen = it }
                            else -> HomeScreen(this@HomeActivity) { screen = it }
                        }
                    }
                    TabBar(tab) { screen = when (it) { 0 -> "home"; 1 -> "tk_hasil"; 2 -> "rekam"; else -> "umum" } }
                }
            }
        }
    }

    override fun onStart() { super.onStart(); AppVisibility.onStart() }
    override fun onStop() { super.onStop(); AppVisibility.onStop() }
    override fun onResume() { super.onResume(); refresh() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }
}
