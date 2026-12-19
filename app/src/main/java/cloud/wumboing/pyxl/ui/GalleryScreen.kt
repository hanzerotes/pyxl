package cloud.wumboing.pyxl.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import cloud.wumboing.pyxl.ShotSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Hasil tangkapan: tekan lama untuk memilih beberapa, lalu bagikan, salin, atau hapus. */
@Composable
fun GalleryScreen(act: HomeActivity, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val tick = act.tick.intValue
    var shots by remember { mutableStateOf<List<Item>?>(null) }
    val selected = remember { mutableStateListOf<String>() }
    var picked by remember { mutableStateOf<Item?>(null) }
    var confirmDel by remember { mutableStateOf<List<String>?>(null) }
    val selecting = selected.isNotEmpty()

    LaunchedEffect(tick) {
        shots = withContext(Dispatchers.IO) { itemsOf(ShotSaver.list(ctx, act.store), false) }
        selected.retainAll((shots ?: emptyList()).map { it.uri }.toSet())
    }
    BackHandler(enabled = selecting) { selected.clear() }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(if (selecting) "${selected.size} dipilih" else "Hasil", 26.sp, Paper, FontWeight.Black)
                T(if (selecting) "Tekan lama gambar lain untuk menambah" else "${shots?.size ?: 0} gambar · ${act.store.label()}", 12.sp, Dim)
            }
            CloseButton { if (selecting) selected.clear() else onClose() }
        }
        if (selecting) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("Semua", Modifier.weight(1f)) { selected.clear(); selected.addAll((shots ?: emptyList()).map { it.uri }) }
                Action("Bagikan", Modifier.weight(1f)) { act.share(selected.toList(), false) }
                Action("Salin", Modifier.weight(1f)) { act.copy(selected.toList()) }
                Action("Hapus", Modifier.weight(1f), Color(0xFFFF9C7F)) { confirmDel = selected.toList() }
            }
        }
        val list = shots
        if (list != null && list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("Belum ada tangkapan", 15.sp, Dim) }
        } else if (list != null) {
            LazyVerticalGrid(
                GridCells.Fixed(3), Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(list, key = { it.uri }) { s ->
                    val on = s.uri in selected
                    MediaThumb(
                        s, Modifier.fillMaxWidth().aspectRatio(9f / 16f), on,
                        onLong = { if (on) selected.remove(s.uri) else selected.add(s.uri) },
                    ) {
                        if (selecting) { if (on) selected.remove(s.uri) else selected.add(s.uri) } else picked = s
                    }
                }
            }
        }
    }

    val p = picked
    if (p != null) {
        Dialog(onDismissRequest = { picked = null }) {
            Column(Modifier.fillMaxWidth().clip(Sh).background(CardBg).border(Hair, Line, Sh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                T(p.name, 14.sp, Paper, FontWeight.Bold, maxLines = 1)
                DialogBtn("Buka", Paper, Ink) { picked = null; act.tkOpen(p.uri) }
                DialogBtn("Edit dan coret", CardBg, Paper, true) { picked = null; act.tkEdit(p.uri) }
                DialogBtn("Bagikan", CardBg, Paper, true) { picked = null; act.share(listOf(p.uri), false) }
                DialogBtn("Hapus", CardBg, Color(0xFFFF9C7F), true) { picked = null; confirmDel = listOf(p.uri) }
            }
        }
    }
    val cd = confirmDel
    if (cd != null) {
        Dialog(onDismissRequest = { confirmDel = null }) {
            Column(Modifier.fillMaxWidth().clip(Sh).background(CardBg).border(Hair, Line, Sh).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                T(if (cd.size == 1) "Hapus gambar ini?" else "Hapus ${cd.size} gambar?", 18.sp, Paper, FontWeight.ExtraBold)
                T("Dihapus dari folder simpan dan tidak bisa dikembalikan.", 13.sp, Dim)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { DialogBtn("Batal", CardBg, Paper, true) { confirmDel = null } }
                    Box(Modifier.weight(1f)) { DialogBtn("Hapus", Coral, Color.Black) { confirmDel = null; selected.clear(); act.tkDeleteMany(cd) } }
                }
            }
        }
    }
}

@Composable
private fun Action(text: String, modifier: Modifier, color: Color = Paper, onClick: () -> Unit) {
    Box(modifier.height(40.dp).clip(Sh).background(CardBg).border(Hair, Line, Sh).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        T(text, 13.sp, color, FontWeight.ExtraBold)
    }
}

@Composable
private fun DialogBtn(text: String, bg: Color, fg: Color, border: Boolean = false, onClick: () -> Unit) {
    var m = Modifier.fillMaxWidth().height(50.dp).clip(Sh).background(bg)
    if (border) m = m.border(Hair, Line, Sh)
    Box(m.clickable(onClick = onClick), contentAlignment = Alignment.Center) { T(text, 15.sp, fg, FontWeight.ExtraBold) }
}
