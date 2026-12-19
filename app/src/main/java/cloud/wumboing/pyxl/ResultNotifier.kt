package cloud.wumboing.pyxl

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build

/** Notifikasi hasil: thumbnail plus tombol Bagikan, Edit (gambar saja), dan Hapus. */
object ResultNotifier {
    private const val CH = "hasil"

    private fun canPost(ctx: Context) =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED

    fun showImage(ctx: Context, uri: Uri, size: String, where: String) =
        show(ctx, uri, false, "Tangkapan tersimpan", "$where · $size")

    fun showVideo(ctx: Context, uri: Uri, info: String, where: String) =
        show(ctx, uri, true, "Rekaman tersimpan", "$where · $info")

    private fun show(ctx: Context, uri: Uri, video: Boolean, title: String, text: String) {
        if (!canPost(ctx)) return
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH, "Hasil", NotificationManager.IMPORTANCE_DEFAULT))
            val id = 6000 + (uri.hashCode() and 0xfff)
            val mime = if (video) "video/*" else "image/*"
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

            val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri("", uri)
            val chooser = Intent.createChooser(send, "Bagikan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val del = Intent(ctx, ResultReceiver::class.java).setAction(ResultReceiver.DELETE)
                .putExtra("uri", uri.toString()).putExtra("video", video).putExtra("id", id)

            val b = Notification.Builder(ctx, CH)
                .setSmallIcon(android.R.drawable.ic_menu_gallery)
                .setContentTitle(title).setContentText(text)
                .setContentIntent(PendingIntent.getActivity(ctx, id, view, flags))
                .setAutoCancel(true)
                .addAction(Notification.Action.Builder(null, "Bagikan", PendingIntent.getActivity(ctx, id + 1, chooser, flags)).build())
            if (!video) {
                val edit = Intent(ctx, HomeActivity::class.java).putExtra("edit_uri", uri.toString())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                b.addAction(Notification.Action.Builder(null, "Edit", PendingIntent.getActivity(ctx, id + 2, edit, flags)).build())
            }
            b.addAction(Notification.Action.Builder(null, "Hapus", PendingIntent.getBroadcast(ctx, id + 3, del, flags)).build())
            thumb(ctx, uri, video)?.let { b.setLargeIcon(it) }
            nm.notify(id, b.build())
        } catch (e: Throwable) { }
    }

    private fun thumb(ctx: Context, uri: Uri, video: Boolean): Bitmap? = try {
        if (video) {
            val r = MediaMetadataRetriever()
            try { r.setDataSource(ctx, uri); r.getFrameAtTime(0) } finally { r.release() }
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var k = 1
            while (o.outWidth / (k * 2) >= 256 && o.outHeight / (k * 2) >= 256) k *= 2
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) }
        }
    } catch (e: Throwable) { null }
}

/** Menerima tombol Hapus dari notifikasi hasil. */
class ResultReceiver : BroadcastReceiver() {
    companion object { const val DELETE = "pyxl.result.delete" }

    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != DELETE) return
        val uri = Uri.parse(i.getStringExtra("uri") ?: return)
        val ok = if (i.getBooleanExtra("video", false)) RecSaver.delete(ctx, RecStore(ctx), uri)
        else ShotSaver.delete(ctx, TangkapStore(ctx), uri)
        ctx.getSystemService(NotificationManager::class.java).cancel(i.getIntExtra("id", 0))
        android.widget.Toast.makeText(ctx, if (ok) "Dihapus" else "Gagal menghapus", android.widget.Toast.LENGTH_SHORT).show()
    }
}
