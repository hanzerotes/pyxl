package cloud.wumboing.pyxl

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

private fun TileService.openAndCollapse(i: Intent) {
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT >= 34) {
        startActivityAndCollapse(PendingIntent.getActivity(this, i.hashCode() and 0xffff, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    } else {
        @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }
}

/** Ubin Pengaturan Cepat: tangkap layar. Kalau simbol belum aktif, membuka PYXL untuk meminta izin. */
class TangkapTile : TileService() {
    override fun onStartListening() = paint()

    private fun paint() {
        val t = qsTile ?: return
        t.state = if (CaptureService.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Tangkap layar"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = if (CaptureService.running) "Siap" else "Aktifkan dulu"
        t.updateTile()
    }

    override fun onClick() {
        if (CaptureService.running) openAndCollapse(Intent(this, TileTrampoline::class.java).putExtra("tk_capture", true))
        else openAndCollapse(Intent(this, HomeActivity::class.java).putExtra("tk_start", true))
    }
}

/** Ubin Pengaturan Cepat: mulai atau hentikan rekam layar. */
class RekamTile : TileService() {
    override fun onStartListening() = paint()

    private fun paint() {
        val t = qsTile ?: return
        t.state = if (RecordService.state != 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Rekam layar"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = if (RecordService.state != 0) "Ketuk untuk berhenti" else "Siap"
        t.updateTile()
    }

    override fun onClick() {
        if (RecordService.state != 0) { RecordService.stop(this); paint() }
        else openAndCollapse(Intent(this, HomeActivity::class.java).putExtra("rec_start", true))
    }
}

/** Activity bening sekali lewat: menutup panel Pengaturan Cepat lalu memicu tangkapan. */
class TileTrampoline : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (intent.getBooleanExtra("tk_capture", false)) CaptureService.captureFromTile()
        finish()
    }
}
