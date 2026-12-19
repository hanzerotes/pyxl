package cloud.wumboing.pyxl.ui

import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.window.Dialog
import cloud.wumboing.pyxl.HomeActivity
import cloud.wumboing.pyxl.RecSaver
import cloud.wumboing.pyxl.RecordService
import cloud.wumboing.pyxl.ScreenRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Red = Color(0xFFFF3B30)

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

@Composable
private fun Label(t: String) {
    T(t.uppercase(), 13.sp, Mark, FontWeight.ExtraBold, Modifier.padding(start = 2.dp, top = 18.dp, bottom = 8.dp))
}

@Composable
private fun Row2(title: String, sub: String, end: @Composable () -> Unit, onClick: (() -> Unit)? = null) {
    var m = Modifier.fillMaxWidth().clip(Sh).background(CardBg).border(Hair, Line, Sh)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(title, 15.sp, Paper, FontWeight.Bold); T(sub, 12.sp, Dim) }
        end()
    }
}

@Composable
private fun Btn(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, border: Boolean = false, onClick: () -> Unit) {
    var m = modifier.height(52.dp).clip(Sh).background(bg)
    if (border) m = m.border(Hair, Line, Sh)
    Box(m.clickable(onClick = onClick), contentAlignment = Alignment.Center) { T(text, 16.sp, fg, FontWeight.ExtraBold) }
}

@Composable
fun RekamScreen(act: HomeActivity, onSetelan: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val tick = act.tick.intValue
    val rs = act.rstore
    var state by remember { mutableIntStateOf(RecordService.state) }
    var ms by remember { mutableLongStateOf(0L) }
    var files by remember { mutableStateOf<List<Item>>(emptyList()) }
    var confirmDel by remember { mutableStateOf<Item?>(null) }

    LaunchedEffect(Unit) {
        var last = RecordService.state
        while (true) {
            val s = RecordService.state
            state = s; ms = RecordService.elapsedMs()
            if (last != 0 && s == 0) { delay(700); act.refresh() }
            last = s
            delay(500)
        }
    }
    LaunchedEffect(tick) {
        files = withContext(Dispatchers.IO) { itemsOf(RecSaver.list(ctx, rs), true).take(30) }
    }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Rekam Layar", 26.sp, Paper, FontWeight.Black)
                T("Kontrol utama ada di notifikasi", 12.sp, Dim)
            }
            CloseButton(onClose)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Column(
                Modifier.fillMaxWidth().clip(Sh).background(if (state == 2) Lime else CardBg)
                    .border(Hair, if (state == 2) Lime else Line, Sh).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (state) {
                    0 -> {
                        Box(Modifier.size(88.dp).clip(CircleShape).border(4.dp, Paper, CircleShape).padding(8.dp).clip(CircleShape).background(Red).clickable { act.recStart() })
                        Spacer(Modifier.height(10.dp))
                        T("Mulai merekam", 20.sp, Paper, FontWeight.Bold)
                        T("${rs.resLabel()} · ${rs.fps} fps · ${rs.audioLabel()}", 13.sp, Dim)
                    }
                    1 -> {
                        T("Bersiap…", 24.sp, Paper, FontWeight.Black)
                        Spacer(Modifier.height(4.dp))
                        T("Pindah ke layar yang mau direkam", 13.sp, Dim)
                        Spacer(Modifier.height(14.dp))
                        Btn("Batal", Paper, Ink, Modifier.fillMaxWidth()) { act.recStop() }
                    }
                    else -> {
                        T(clock(ms), 44.sp, Color.Black, FontWeight.Black)
                        T(if (state == 3) "Dijeda" else "Sedang merekam", 13.sp, Color(0xAA000000))
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Btn(if (state == 3) "Lanjut" else "Jeda", Color.Black, Lime, Modifier.weight(1f)) { act.recPause() }
                            Btn("Berhenti", Red, Color.White, Modifier.weight(1f)) { act.recStop() }
                        }
                    }
                }
            }

            if (state == 0) {
                Spacer(Modifier.height(14.dp))
                Btn("Atur resolusi, FPS, suara, folder", Ink, Paper, Modifier.fillMaxWidth(), true, onSetelan)
            }

            Label("Rekaman terakhir")
            if (files.isEmpty()) {
                T("Belum ada rekaman.", 13.sp, Dim)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (f in files) FileRow(act, f) { confirmDel = f }
                }
            }
        }
    }

    val cd = confirmDel
    if (cd != null) {
        Dialog(onDismissRequest = { confirmDel = null }) {
            Column(Modifier.fillMaxWidth().clip(Sh).background(CardBg).border(Hair, Line, Sh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                T("Hapus rekaman ini?", 18.sp, Paper, FontWeight.ExtraBold)
                T("${cd.name} dihapus dan tidak bisa dikembalikan.", 13.sp, Dim)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Batal", CardBg, Paper, Modifier.weight(1f), true) { confirmDel = null }
                    Btn("Hapus", Coral, Color.Black, Modifier.weight(1f)) { confirmDel = null; act.recDelete(cd.uri) }
                }
            }
        }
    }
}

@Composable
private fun FileRow(act: HomeActivity, f: Item, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var dur by remember(f.uri) { mutableLongStateOf(-1L) }
    LaunchedEffect(f.uri) { dur = withContext(Dispatchers.IO) { RecSaver.duration(ctx, android.net.Uri.parse(f.uri)) } }
    Row(
        Modifier.fillMaxWidth().clip(Sh).background(CardBg).border(Hair, Line, Sh).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MediaThumb(f, Modifier.size(width = 56.dp, height = 74.dp)) { act.open(f.uri, true) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(SimpleDateFormat("d MMM yyyy, HH:mm", Locale("id")).format(Date(f.time)), 14.sp, Paper, FontWeight.Bold, maxLines = 1)
            T(if (dur >= 0) clock(dur) else "…", 12.sp, Dim)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                T("Putar", 13.sp, Mark, FontWeight.ExtraBold, Modifier.clickable { act.open(f.uri, true) })
                T("Bagikan", 13.sp, Paper, FontWeight.ExtraBold, Modifier.clickable { act.share(listOf(f.uri), true) })
                T("Hapus", 13.sp, Color(0xFFFF9C7F), FontWeight.ExtraBold, Modifier.clickable(onClick = onDelete))
            }
        }
    }
}

@Composable
fun RekamSetelanScreen(act: HomeActivity, onClose: () -> Unit) {
    val tick = act.tick.intValue
    val rs = act.rstore
    val (sw, sh) = remember { ScreenRecorder.screen(act).let { it.first to it.second } }
    val perMin = if (tick >= 0) rs.mbPerMinute(sw, sh) else 0
    val free = remember(tick) { freeBytes() }
    val minutes = if (perMin > 0) (free / 1_000_000 / perMin).toInt() else 0
    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Pengaturan Rekam", 26.sp, Paper, FontWeight.Black)
                T("Berlaku untuk rekaman berikutnya", 12.sp, Dim)
            }
            CloseButton(onClose)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Label("Sentuhan")
            val canTouch = tick >= 0 && cloud.wumboing.pyxl.Touches.granted(act)
            Row2("Tampilkan sentuhan", if (canTouch) "Titik jari ikut terlihat di video" else "Perlu izin sekali lewat ADB. Lihat di Atur", { Toggle(rs.touches && canTouch) { if (canTouch) { rs.touches = it; act.refresh() } else act.toast("Beri izin lewat ADB dulu, lihat di Atur") } })
            Label("Resolusi")
            ChipRow { for (r in listOf(480, 720, 1080, 0)) Chip(if (r == 0) "Asli" else "${r}p", rs.res == r) { rs.res = r; act.refresh() } }
            Label("FPS")
            ChipRow { for (f in listOf(24, 30, 60)) Chip("$f", rs.fps == f) { rs.fps = f; act.refresh() } }
            Label("Kualitas")
            ChipRow { for ((m, n) in listOf(3 to "Hemat", 6 to "Seimbang", 12 to "Tinggi")) Chip("$n · $m Mbps", rs.mbps == m) { rs.mbps = m; act.refresh() } }
            Label("Suara")
            ChipRow {
                Chip("Tanpa suara", rs.audio == "none") { rs.audio = "none"; act.refresh() }
                if (Build.VERSION.SDK_INT >= 29) Chip("Suara device", rs.audio == "device") { rs.audio = "device"; act.refresh() }
                Chip("Mikrofon", rs.audio == "mic") { rs.audio = "mic"; act.refresh() }
                if (Build.VERSION.SDK_INT >= 29) Chip("Device + mik", rs.audio == "both") { rs.audio = "both"; act.refresh() }
            }
            Spacer(Modifier.height(6.dp))
            T(
                if (Build.VERSION.SDK_INT >= 29) "Suara device merekam audio yang keluar dari HP. Aplikasi yang melarangnya (misalnya panggilan atau beberapa aplikasi streaming) tetap senyap."
                else "Suara device butuh Android 10 ke atas, jadi di HP ini hanya mikrofon.",
                12.sp, Dim,
            )

            Label("Penyimpanan")
            Row2(rs.label(), if (rs.folder.isBlank()) "Bawaan. Ketuk untuk memilih folder atau kartu SD" else "Folder pilihan", { T("Ganti", 14.sp, Mark, FontWeight.ExtraBold) }) { act.recPickFolder() }
            Spacer(Modifier.height(6.dp))
            T("Perkiraan ±$perMin MB per menit. Ruang kosong di memori internal cukup untuk ±${minutes} menit.", 12.sp, Dim)

            Label("Hitung mundur")
            ChipRow { for (d in listOf(0, 3, 5)) Chip(if (d == 0) "Langsung" else "$d detik", rs.delay == d) { rs.delay = d; act.refresh() } }

            Spacer(Modifier.height(14.dp))
            Row2("Getar saat mulai dan selesai", "Penanda singkat", { Toggle(rs.vibrate) { rs.vibrate = it; act.refresh() } })
            Spacer(Modifier.height(8.dp))
            Row2("Berhenti saat layar mati", "Rekaman disimpan otomatis", { Toggle(rs.stopOnOff) { rs.stopOnOff = it; act.refresh() } })
            Spacer(Modifier.height(8.dp))
            Row2("Simbol timer melayang", "Simbolnya IKUT terlihat di video. Biarkan mati kalau tak mau", { Toggle(rs.pill) { rs.pill = it; act.refresh() } })
            Spacer(Modifier.height(10.dp))
            T("Arah layar (tegak atau miring) dikunci saat rekaman dimulai. Putar HP sebelum hitung mundur selesai.", 12.sp, Dim)
        }
    }
}

private fun freeBytes(): Long = try { StatFs(Environment.getExternalStorageDirectory().path).availableBytes } catch (e: Throwable) { 0L }
