package cloud.wumboing.pyxl

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tempat rekaman: SAF folder pilihan, atau Movies/PYXL lewat MediaStore (IS_PENDING selama menulis). */
object RecSaver {
    class Out(val uri: Uri, val pfd: ParcelFileDescriptor, val pending: Boolean)

    fun name() = "PYXL_REC_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date()) + ".mp4"

    fun open(ctx: Context, st: RecStore): Out? {
        val fname = name()
        return try {
            if (st.folder.isNotBlank()) {
                val tree = Uri.parse(st.folder)
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                val doc = DocumentsContract.createDocument(ctx.contentResolver, parent, "video/mp4", fname) ?: return null
                val pfd = ctx.contentResolver.openFileDescriptor(doc, "rw") ?: return null
                Out(doc, pfd, false)
            } else {
                val v = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fname)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= 29) {
                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/PYXL")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                }
                val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: return null
                val pfd = ctx.contentResolver.openFileDescriptor(uri, "rw")
                if (pfd == null) { ctx.contentResolver.delete(uri, null, null); return null }
                Out(uri, pfd, Build.VERSION.SDK_INT >= 29)
            }
        } catch (e: Throwable) { null }
    }

    fun finish(ctx: Context, o: Out) {
        try { o.pfd.close() } catch (e: Throwable) { }
        if (o.pending) try {
            ctx.contentResolver.update(o.uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) { }
    }

    fun discard(ctx: Context, o: Out) {
        try { o.pfd.close() } catch (e: Throwable) { }
        try {
            if (o.uri.authority == "media") ctx.contentResolver.delete(o.uri, null, null)
            else DocumentsContract.deleteDocument(ctx.contentResolver, o.uri)
        } catch (e: Throwable) { }
    }

    fun list(ctx: Context, st: RecStore): JSONArray {
        val out = JSONArray()
        try {
            if (st.folder.isNotBlank()) {
                val tree = Uri.parse(st.folder)
                val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                val rows = ArrayList<Triple<String, String, Long>>()
                ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val n = c.getString(1) ?: continue
                        if (n.startsWith("PYXL_REC_") && n.endsWith(".mp4")) rows.add(Triple(c.getString(0), n, c.getLong(2)))
                    }
                }
                rows.sortedByDescending { it.third }.take(100).forEach { (id, n, t) ->
                    out.put(JSONObject().put("uri", DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()).put("name", n).put("time", t))
                }
            } else {
                val sel = if (Build.VERSION.SDK_INT >= 29) "${MediaStore.Video.Media.DISPLAY_NAME} LIKE 'PYXL_REC_%' AND ${MediaStore.Video.Media.RELATIVE_PATH} LIKE 'Movies/PYXL%'"
                else "${MediaStore.Video.Media.DISPLAY_NAME} LIKE 'PYXL_REC_%'"
                ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATE_ADDED),
                    sel, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n++ < 100) {
                        val uri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0).toString())
                        out.put(JSONObject().put("uri", uri.toString()).put("name", c.getString(1)).put("time", c.getLong(2) * 1000))
                    }
                }
            }
        } catch (e: Throwable) { }
        return out
    }

    fun delete(ctx: Context, st: RecStore, uri: Uri): Boolean {
        val s = uri.toString()
        if (!(s.startsWith("content://media/") || (st.folder.isNotBlank() && s.startsWith(st.folder)))) return false
        return try {
            if (uri.authority == "media") ctx.contentResolver.delete(uri, null, null) > 0
            else DocumentsContract.deleteDocument(ctx.contentResolver, uri)
        } catch (e: Throwable) { false }
    }

    /** Durasi dalam milidetik, 0 kalau tak terbaca. */
    fun duration(ctx: Context, uri: Uri): Long = try {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(ctx, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L } finally { r.release() }
    } catch (e: Throwable) { 0L }
}
