package cloud.wumboing.pyxl.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import cloud.wumboing.pyxl.HomeActivity
import cloud.wumboing.pyxl.ShotSaver
import cloud.wumboing.pyxl.TangkapStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Label(t: String) {
    T(t.uppercase(), 13.sp, Mark, FontWeight.ExtraBold, Modifier.padding(start = 2.dp, top = 18.dp, bottom = 8.dp))
}

@Composable
private fun InfoRow(title: String, sub: String, end: @Composable () -> Unit, onClick: (() -> Unit)? = null) {
    var m = Modifier.fillMaxWidth().clip(Sh).background(CardBg).border(Hair, Line, Sh)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, 15.sp, Paper, FontWeight.Bold)
            T(sub, 12.sp, Dim)
        }
        end()
    }
}

@Composable
private fun Status(ok: Boolean) {
    T(if (ok) "Aktif" else "Belum", 12.sp, if (ok) Mark else Coral, FontWeight.ExtraBold)
}

@Composable
fun TangkapScreen(act: HomeActivity, onGallery: () -> Unit, onClose: () -> Unit) {
    val tick = act.tick.intValue // setiap perubahan memaksa baca ulang status di bawah
    val st = act.store
    val overlay = act.overlayOk(); val notif = act.notifOk(); val running = tick >= 0 && cloud.wumboing.pyxl.CaptureService.running
    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Tangkap Layar", 26.sp, Paper, FontWeight.Black)
                T("Simbol melayang saat kamu keluar dari PYXL", 12.sp, Dim)
            }
            CloseButton(onClose)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Column(
                Modifier.fillMaxWidth().clip(Sh).background(if (running) Lime else CardBg)
                    .border(Hair, if (running) Lime else Line, Sh).padding(18.dp),
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 0.dp, bottomEnd = 22.dp, bottomStart = 22.dp)).background(Lime).border(3.dp, Color.Black, RoundedCornerShape(topStart = 22.dp, topEnd = 0.dp, bottomEnd = 22.dp, bottomStart = 22.dp)), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(Coral))
                }
                Spacer(Modifier.height(8.dp))
                T(if (running) "Simbol aktif" else "Simbol mati", 20.sp, if (running) Color.Black else Paper, FontWeight.Bold)
                T(
                    if (running) "Keluar dari PYXL, simbol muncul di tepi layar. Ketuk untuk menangkap, tahan untuk menu." else "Aktifkan, lalu keluar dari PYXL untuk memakainya.",
                    13.sp, if (running) Color(0xAA000000) else Dim,
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(Sh).background(if (running) Color.Black else Paper)
                        .clickable { if (running) act.tkStop() else act.tkStart() },
                    contentAlignment = Alignment.Center,
                ) { T(if (running) "Matikan" else "Aktifkan", 16.sp, if (running) Lime else Ink, FontWeight.ExtraBold) }
            }

            Label("Folder simpan")
            InfoRow(st.label(), if (st.folder.isBlank()) "Bawaan. Ketuk untuk memilih folder atau kartu SD" else "Satu-satunya tempat simpan", { T("Ganti", 14.sp, Mark, FontWeight.ExtraBold) }) { act.tkPickFolder() }

            Label("Setelah menangkap")
            ChipRow {
                Chip("Buka editor", st.after == "edit") { st.after = "edit"; act.refresh() }
                Chip("Langsung simpan", st.after == "save") { st.after = "save"; act.refresh() }
            }
            Label("Format")
            ChipRow {
                Chip("PNG", st.format == "png") { st.format = "png"; act.refresh() }
                Chip("JPG", st.format == "jpg") { st.format = "jpg"; act.refresh() }
            }
            if (st.format == "jpg") {
                Label("Kualitas JPG")
                ChipRow { for (q in listOf(70, 85, 92, 100)) Chip(q.toString(), st.quality == q) { st.quality = q; act.refresh() } }
            }
            Label("Nama file")
            ChipRow { for (p in listOf("PYXL", "Layar", "Shot")) Chip(p + "_2026-12-18_09-30-00", st.prefix == p) { st.prefix = p; act.refresh() } }
            Spacer(Modifier.height(10.dp))
            InfoRow("Folder per bulan", "Contoh: Pictures/PYXL/2026-12", { Toggle(st.monthFolder) { st.monthFolder = it; act.refresh() } })
            Label("Jeda sebelum menangkap")
            ChipRow { for (d in listOf(0, 3, 5)) Chip(if (d == 0) "Tanpa jeda" else "$d detik", st.delay == d) { st.delay = d; act.refresh() } }
            Spacer(Modifier.height(10.dp))
            InfoRow("Getar saat menangkap", "Penanda singkat", { Toggle(st.vibrate) { st.vibrate = it; act.refresh() } })
            Spacer(Modifier.height(8.dp))
            InfoRow("Simbol bersembunyi di tepi", "Setengah masuk saat diam. Berlaku saat simbol diaktifkan lagi", { Toggle(st.autoHide) { st.autoHide = it; act.refresh() } })

            Label("Agar tidak mati di latar (Vivo)")
            InfoRow("Mulai otomatis", "Buka pengaturan aplikasi, aktifkan Mulai otomatis", { Toggle(st.vivoAuto) { st.vivoAuto = it; act.refresh() } }) { act.tkOpenAppSettings() }
            Spacer(Modifier.height(8.dp))
            InfoRow("Konsumsi daya tinggi di latar", "Ketuk untuk membuka pengaturan baterai", { Toggle(st.vivoBattery) { st.vivoBattery = it; act.refresh() } }) { act.tkOpenBatterySettings() }
            Spacer(Modifier.height(8.dp))
            InfoRow("Pop-up saat di latar belakang", "Ketuk untuk membuka pengaturan aplikasi", { Toggle(st.vivoPopup) { st.vivoPopup = it; act.refresh() } }) { act.tkOpenAppSettings() }
            Spacer(Modifier.height(8.dp))
            T("Status izin Vivo tidak bisa dibaca aplikasi. Centang sendiri setelah kamu mengaturnya. Aplikasi yang melarang tangkap layar (misalnya perbankan) menghasilkan layar hitam, dan PYXL tidak menyimpannya.", 12.sp, Dim)

            Label("Izin")
            InfoRow("Tampil di atas aplikasi lain", "Untuk simbol melayang", { Status(overlay) })
            Spacer(Modifier.height(8.dp))
            InfoRow("Notifikasi", "Penanda saat simbol aktif", { Status(notif) })
            Spacer(Modifier.height(10.dp))
            T("Izin rekam layar diminta setiap kali kamu mengaktifkan. Gambar hanya disimpan di HP, tidak dikirim ke mana pun.", 12.sp, Dim)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(Sh).border(Hair, Line, Sh).clickable(onClick = onGallery),
                contentAlignment = Alignment.Center,
            ) { T("Lihat hasil tangkapan", 16.sp, Paper, FontWeight.ExtraBold) }
        }
    }
}
