package cloud.wumboing.pyxl.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cloud.wumboing.pyxl.R

/** Tema: 0 = ikuti sistem, 1 = terang, 2 = gelap. Warna sorot: 0..3. Disimpan di HP. */
object Th {
    private var p: android.content.SharedPreferences? = null
    private var _mode by mutableIntStateOf(0)
    private var _accentIdx by mutableIntStateOf(0)
    val mode: Int get() = _mode
    val accentIdx: Int get() = _accentIdx
    var sysDark by mutableStateOf(true)

    fun init(ctx: Context) {
        if (p != null) return
        val sp = ctx.getSharedPreferences("tampilan", Context.MODE_PRIVATE); p = sp
        _mode = sp.getInt("mode", 0).coerceIn(0, 2)
        _accentIdx = sp.getInt("accent", 0).coerceIn(0, 3)
    }
    fun setMode(v: Int) { _mode = v; p?.edit()?.putInt("mode", v)?.apply() }
    fun setAccent(v: Int) { _accentIdx = v; p?.edit()?.putInt("accent", v)?.apply() }
    val dark: Boolean get() = when (mode) { 1 -> false; 2 -> true; else -> sysDark }
}

val Accents = listOf(Color(0xFFD6FF3D), Color(0xFFFF6B4A), Color(0xFF568CFF), Color(0xFFFFC430))

/** Warna sorot pilihan pengguna. Teks di atasnya selalu hitam. */
val Lime: Color get() = Accents[Th.accentIdx]
val Coral = Color(0xFFFF6B4A)
/** Teks dan garis utama. */
val Paper: Color get() = if (Th.dark) Color(0xFFF2EFE6) else Color(0xFF0E0F11)
/** Latar halaman. */
val Ink: Color get() = if (Th.dark) Color(0xFF0E0F11) else Color(0xFFF2EFE6)
val CardBg: Color get() = if (Th.dark) Color(0xFF18191C) else Color(0xFFFAF8F2)
val Line: Color get() = Paper
val Soft: Color get() = if (Th.dark) Color(0xFF303136) else Color(0xFFDCD8CB)
val Dim: Color get() = if (Th.dark) Color(0xFF9A9A96) else Color(0xFF706D64)
/** Warna teks penekanan (di tema terang sorot lime tidak terbaca, jadi hitam). */
val Mark: Color get() = if (Th.dark) Lime else Paper

val Sh = RoundedCornerShape(6.dp)
val Hair = 1.5.dp

@Composable
fun PyxlTheme(content: @Composable () -> Unit) {
    val sys = isSystemInDarkTheme()
    SideEffect { Th.sysDark = sys }
    content()
}

private val Head = FontFamily(Font(R.font.archivo_black, FontWeight.Normal))
private val Bold = FontFamily(Font(R.font.poppins_bold, FontWeight.Normal))
private val Med = FontFamily(Font(R.font.poppins_medium, FontWeight.Normal))

@Composable
fun T(text: String, size: TextUnit = 15.sp, color: Color = Paper, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val fam = when { weight >= FontWeight.Black -> Head; weight >= FontWeight.SemiBold -> Bold; else -> Med }
    BasicText(text, modifier, TextStyle(color = color, fontSize = size, fontFamily = fam, fontWeight = FontWeight.Normal), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Tombol bergaris tebal dengan bayangan keras, seperti di desain. */
@Composable
fun HardButton(text: String, bg: Color, fg: Color = Color.Black, modifier: Modifier = Modifier, dot: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.height(54.dp).drawBehind { drawRoundRect(Paper, Offset(4.dp.toPx(), 4.dp.toPx()), size, CornerRadius(6.dp.toPx())) }
            .clip(Sh).background(bg).border(BorderStroke(Hair, Paper), Sh).clickable(onClick = onClick).padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dot) { Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(fg)); Box(Modifier.width(10.dp)) }
            T(text, 15.sp, fg, FontWeight.Bold)
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(38.dp).clip(Sh).background(if (on) Lime else Color.Transparent)
            .border(BorderStroke(Hair, Paper), Sh).clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, 13.sp, if (on) Color.Black else Paper, FontWeight.Bold) }
}

@Composable
fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.size(width = 44.dp, height = 24.dp).clip(RoundedCornerShape(5.dp)).background(if (on) Lime else Color.Transparent)
            .border(BorderStroke(Hair, Paper), RoundedCornerShape(5.dp)).clickable { onChange(!on) },
    ) {
        Box(Modifier.offset(x = if (on) 22.dp else 2.dp, y = 2.dp).size(width = 18.dp, height = 18.dp).clip(RoundedCornerShape(3.dp)).background(if (on) Color.Black else Paper))
    }
}

@Composable
fun CloseButton(onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(Sh).border(BorderStroke(Hair, Paper), Sh).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        T("✕", 15.sp, Paper, FontWeight.Bold)
    }
}

/** Judul bagian bernomor: "01  TANGKAP" dengan garis di bawahnya. */
@Composable
fun SecHead(n: String, title: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(n, 11.sp, Dim, FontWeight.Bold); Box(Modifier.width(10.dp))
            T(title.uppercase(), 11.sp, Paper, FontWeight.Bold)
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(Hair).background(Paper))
    }
}

/** Judul halaman: besar, rata kiri. */
@Composable
fun PageTitle(title: String, sub: String? = null, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, 30.sp, Paper, FontWeight.Black)
            if (sub != null) T(sub, 11.sp, Dim)
        }
        end()
    }
}

/** Bilah tab bawah, hanya teks. */
@Composable
fun TabBar(sel: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink)) {
        Box(Modifier.fillMaxWidth().height(Hair).background(Paper))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("Beranda", "Hasil", "Rekam", "Atur").forEachIndexed { i, n ->
                val on = i == sel
                Box(Modifier.height(36.dp).clip(Sh).background(if (on) Paper else Color.Transparent).clickable { onSelect(i) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    T(n, 13.sp, if (on) Ink else Dim, FontWeight.Bold)
                }
            }
        }
    }
}

/** Baris pengaturan bergaris, dipakai di semua layar. */
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    var m = modifier.fillMaxWidth().clip(Sh).background(CardBg).border(BorderStroke(Hair, Paper), Sh)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Box(m.padding(horizontal = 14.dp, vertical = 12.dp)) { content() }
}

@Composable
fun CardShell(bg: Color, height: Dp, border: Color? = null, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    var m = Modifier.fillMaxWidth().height(height).clip(Sh).background(bg)
    if (border != null) m = m.border(Hair, border, Sh)
    Box(m.clickable(onClick = onClick), content = content)
}
