package cloud.wumboing.pyxl.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cloud.wumboing.pyxl.BuildConfig
import cloud.wumboing.pyxl.CaptureService
import cloud.wumboing.pyxl.HomeActivity
import cloud.wumboing.pyxl.RecSaver
import cloud.wumboing.pyxl.RecordService
import cloud.wumboing.pyxl.ShotSaver
import cloud.wumboing.pyxl.Touches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun whenLabel(ms: Long): String {
    val now = Calendar.getInstance(); val t = Calendar.getInstance().apply { timeInMillis = ms }
    val dayDiff = (now.get(Calendar.YEAR) * 366 + now.get(Calendar.DAY_OF_YEAR)) - (t.get(Calendar.YEAR) * 366 + t.get(Calendar.DAY_OF_YEAR))
    return when {
        dayDiff == 0 -> SimpleDateFormat("HH:mm", Locale("id")).format(Date(ms))
        dayDiff == 1 -> "Kemarin"
        else -> SimpleDateFormat("d MMM", Locale("id")).format(Date(ms))
    }
}

@Composable
fun HomeScreen(act: HomeActivity, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val tick = act.tick.intValue
    val capOn = tick >= 0 && CaptureService.running
    val recState = tick.let { RecordService.state }
    var recent by remember { mutableStateOf<List<Item>>(emptyList()) }
    LaunchedEffect(tick) {
        recent = withContext(Dispatchers.IO) {
            (itemsOf(ShotSaver.list(ctx, act.store), false) + itemsOf(RecSaver.list(ctx, act.rstore), true))
                .sortedByDescending { it.time }.take(10)
        }
    }
    Column(Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 22.dp, bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            T("PYXL", 36.sp, Paper, FontWeight.Black, Modifier.weight(1f))
            T("v" + BuildConfig.VERSION_NAME, 11.sp, Dim)
        }
        Spacer(Modifier.height(16.dp))
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Simbol melayang", 14.sp, Paper, FontWeight.Bold, Modifier.weight(1f))
                Toggle(capOn) { if (it) act.tkStart() else act.tkStop() }
            }
        }

        SecHead("01", "Tangkap")
        T("Tangkap layar", 22.sp, Paper, FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        T("Layar penuh, area, atau panjang.", 12.sp, Dim)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Penuh", true) { act.tkShot(0) }
            Chip("Area", false) { act.tkShot(1) }
            Chip("Panjang", false) { act.tkShot(2) }
            Box(Modifier.weight(1f))
            T("Atur", 12.sp, Paper, FontWeight.Bold, Modifier.align(Alignment.CenterVertically).clickable { onOpen("tangkap") }.padding(6.dp))
        }

        SecHead("02", "Rekam")
        T("Rekam layar", 22.sp, Paper, FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        T(act.rstore.resLabel() + " · " + act.rstore.fps + " fps · " + act.rstore.audioLabel(), 12.sp, Dim)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (recState == 0) HardButton("Mulai rekam", Coral, dot = true) { act.recStart() }
            else HardButton(if (recState == 2) "Sedang merekam" else "Lihat rekaman", Coral) { onOpen("rekam") }
            Spacer(Modifier.width(18.dp))
            T("Ubah pengaturan", 12.sp, Paper, FontWeight.Bold, Modifier.clickable { onOpen("rekam_setelan") }.padding(vertical = 8.dp))
        }

        SecHead("03", "Terakhir")
        if (recent.isEmpty()) {
            T("Belum ada hasil. Tangkapan dan rekaman muncul di sini.", 12.sp, Dim)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(recent, key = { it.uri }) { it2 ->
                    Column(Modifier.width(78.dp)) {
                        MediaThumb(it2, Modifier.fillMaxWidth().aspectRatio(9f / 16f)) {
                            if (it2.video) act.open(it2.uri, true) else act.tkOpen(it2.uri)
                        }
                        Spacer(Modifier.height(5.dp))
                        T(whenLabel(it2.time), 10.sp, Dim)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeOption(label: String, mode: Int, on: Boolean, modifier: Modifier) {
    val light = Color(0xFFF2EFE6); val dark = Color(0xFF0E0F11)
    Column(modifier.clickable { Th.setMode(mode) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(96.dp).clip(Sh).border(if (on) 3.dp else Hair, Paper, Sh)) {
            when (mode) {
                1 -> Box(Modifier.fillMaxSize().background(light))
                2 -> Box(Modifier.fillMaxSize().background(dark))
                else -> Row(Modifier.fillMaxSize()) { Box(Modifier.weight(1f).fillMaxSize().background(light)); Box(Modifier.weight(1f).fillMaxSize().background(dark)) }
            }
            val bar1 = if (mode == 2) light else dark
            Box(Modifier.padding(start = 10.dp, top = 12.dp).size(width = 40.dp, height = 6.dp).background(bar1))
            Box(Modifier.padding(start = 10.dp, top = 50.dp).size(width = 30.dp, height = 14.dp).clip(RoundedCornerShapeSmall).background(Lime))
        }
        Spacer(Modifier.height(7.dp))
        T(label, 12.sp, Paper, FontWeight.Bold)
        Box(Modifier.padding(top = 4.dp).size(width = 28.dp, height = 4.dp).background(if (on) Lime else Color.Transparent))
    }
}

private val RoundedCornerShapeSmall = androidx.compose.foundation.shape.RoundedCornerShape(2.dp)

@Composable
fun AturScreen(act: HomeActivity, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val tick = act.tick.intValue
    val ov = tick >= 0 && act.overlayOk(); val nf = act.notifOk(); val mic = act.micOk()
    val canTouch = tick >= 0 && Touches.granted(ctx)
    val rs = act.rstore
    Column(Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 22.dp, bottom = 24.dp)) {
        T("Atur", 32.sp, Paper, FontWeight.Black)

        SecHead("01", "Tampilan")
        T("Tema", 14.sp, Paper, FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeOption("Terang", 1, Th.mode == 1, Modifier.weight(1f))
            ThemeOption("Gelap", 2, Th.mode == 2, Modifier.weight(1f))
            ThemeOption("Ikuti sistem", 0, Th.mode == 0, Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.dp))
        T("Warna sorot", 14.sp, Paper, FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Accents.forEachIndexed { i, c ->
                Box(Modifier.size(40.dp).clip(Sh).background(c).border(if (i == Th.accentIdx) 3.dp else Hair, Paper, Sh).clickable { Th.setAccent(i) })
            }
        }

        SecHead("02", "Sentuhan saat rekam")
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Tampilkan sentuhan di video", 14.sp, Paper, FontWeight.Bold)
                    T(if (canTouch) "Mati secara bawaan" else "Perlu izin sekali, lihat di bawah", 11.sp, Dim)
                }
                Toggle(rs.touches && canTouch) { if (canTouch) { rs.touches = it; act.refresh() } else act.toast("Beri izin lewat ADB dulu") }
            }
        }
        if (!canTouch) {
            Spacer(Modifier.height(10.dp))
            T("Android tidak mengizinkan aplikasi biasa melihat sentuhan di aplikasi lain. PYXL memakai fitur bawaan \"Tampilkan ketukan\" hanya selama merekam, lalu mengembalikannya. Jalankan perintah ini sekali dari komputer:", 11.sp, Dim)
            Spacer(Modifier.height(8.dp))
            Panel(onClick = {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("adb", Touches.COMMAND))
                act.toast("Perintah disalin")
            }) { T(Touches.COMMAND, 11.sp, Paper, FontWeight.Bold) }
            Spacer(Modifier.height(6.dp))
            T("Ketuk kotak di atas untuk menyalin.", 11.sp, Dim)
        }

        SecHead("03", "Pengaturan")
        Panel(onClick = { onOpen("tangkap") }) {
            Row(verticalAlignment = Alignment.CenterVertically) { T("Pengaturan tangkap", 14.sp, Paper, FontWeight.Bold, Modifier.weight(1f)); T("Buka", 12.sp, Mark, FontWeight.Bold) }
        }
        Spacer(Modifier.height(8.dp))
        Panel(onClick = { onOpen("rekam_setelan") }) {
            Row(verticalAlignment = Alignment.CenterVertically) { T("Pengaturan rekam", 14.sp, Paper, FontWeight.Bold, Modifier.weight(1f)); T("Buka", 12.sp, Mark, FontWeight.Bold) }
        }

        SecHead("04", "Izin")
        PermRow("Tampil di atas aplikasi lain", "Simbol melayang dan hitung mundur", ov)
        Spacer(Modifier.height(8.dp))
        PermRow("Notifikasi", "Kontrol rekam dan notifikasi hasil", nf)
        Spacer(Modifier.height(8.dp))
        PermRow("Mikrofon", "Hanya dipakai kalau kamu memilih suara mikrofon", mic)
        Spacer(Modifier.height(12.dp))
        HardButton("Buka pengaturan aplikasi", Paper, Ink, Modifier.fillMaxWidth()) { act.tkOpenAppSettings() }

        SecHead("05", "Tentang")
        T("PYXL tidak meminta internet. Semua gambar dan video hanya disimpan di HP-mu, di folder yang kamu pilih.", 12.sp, Dim)
    }
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(title, 14.sp, Paper, FontWeight.Bold); T(sub, 11.sp, Dim) }
            T(if (ok) "Aktif" else "Belum", 12.sp, if (ok) Mark else Coral, FontWeight.Bold)
        }
    }
}
