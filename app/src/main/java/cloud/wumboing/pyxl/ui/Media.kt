package cloud.wumboing.pyxl.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Satu berkas hasil: gambar tangkapan atau video rekaman. */
data class Item(val uri: String, val name: String, val time: Long, val video: Boolean)

fun itemsOf(arr: JSONArray, video: Boolean): List<Item> =
    (0 until arr.length()).map { val o = arr.getJSONObject(it); Item(o.getString("uri"), o.optString("name"), o.optLong("time"), video) }

private object ThumbCache {
    val c = object : LruCache<String, ImageBitmap>(80) {}
}

suspend fun loadThumb(ctx: Context, uri: String, video: Boolean, target: Int = 360): ImageBitmap? {
    ThumbCache.c.get(uri)?.let { return it }
    val r = withContext(Dispatchers.IO) {
        try {
            val u = Uri.parse(uri)
            val bmp: Bitmap? = if (video) {
                val m = MediaMetadataRetriever()
                try { m.setDataSource(ctx, u); m.getFrameAtTime(0) } finally { m.release() }
            } else {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
                var k = 1
                while (o.outWidth / (k * 2) >= target && o.outHeight / (k * 2) >= target) k *= 2
                ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) }
            }
            bmp?.asImageBitmap()
        } catch (e: Throwable) { null }
    }
    if (r != null) ThumbCache.c.put(uri, r)
    return r
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaThumb(item: Item, modifier: Modifier, selected: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, item.uri) { value = loadThumb(ctx, item.uri, item.video) }
    Box(modifier.clip(Sh).background(CardBg).combinedClickable(onClick = onClick, onLongClick = onLong)) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (item.video) Box(Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 2.dp)) {
            T("▶ VIDEO", 10.sp, Color.White, FontWeight.Bold)
        }
        if (selected) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(Sh).background(Lime).padding(horizontal = 7.dp, vertical = 1.dp)) {
                T("✓", 14.sp, Ink, FontWeight.Black)
            }
        }
    }
}
