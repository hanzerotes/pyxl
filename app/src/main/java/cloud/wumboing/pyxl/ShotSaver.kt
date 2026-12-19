package cloud.wumboing.pyxl

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Simpan hasil ke SATU folder pilihan (bisa langsung kartu SD lewat folder yang dipilih pengguna).
 * Kalau belum memilih: Pictures/PYXL di memori internal lewat MediaStore.
 */
object ShotSaver {
    private val stamp = Regex(".+_\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}\\.(png|jpg)")

    fun name(ext: String, prefix: String = "PYXL") = prefix + "_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date()) + "." + ext

    private fun month() = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

    /** Cari subfolder bernama [name] di dalam [parent]; buat kalau belum ada. */
    private fun childDir(ctx: Context, tree: Uri, parentDocId: String, name: String): Uri? {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getString(1) == name && c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
        }
        return DocumentsContract.createDocument(ctx.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, parentDocId), DocumentsContract.Document.MIME_TYPE_DIR, name)
    }

    /** Mengembalikan Uri hasil, atau null kalau gagal. */
    fun save(ctx: Context, bmp: Bitmap, st: TangkapStore): Uri? {
        val jpg = st.format == "jpg"
        val ext = if (jpg) "jpg" else "png"
        val mime = if (jpg) "image/jpeg" else "image/png"
        val fmt = if (jpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        val fname = name(ext, st.prefix)
        return try {
            if (st.folder.isNotBlank()) {
                val tree = Uri.parse(st.folder)
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                val parent = if (st.monthFolder) (childDir(ctx, tree, rootId, month()) ?: return null)
                else DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
                val doc = DocumentsContract.createDocument(ctx.contentResolver, parent, mime, fname) ?: return null
                ctx.contentResolver.openOutputStream(doc)?.use { bmp.compress(fmt, st.quality, it) } ?: return null
                doc
            } else {
                val v = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fname)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, if (st.monthFolder) "Pictures/PYXL/" + month() else "Pictures/PYXL")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return null
                ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(fmt, st.quality, it) } ?: return null
                uri
            }
        } catch (e: Throwable) { null }
    }

    /** Daftar gambar PYXL di folder simpan, terbaru dulu (maks 300). */
    fun list(ctx: Context, st: TangkapStore): JSONArray {
        val out = JSONArray()
        try {
            if (st.folder.isNotBlank()) {
                val tree = Uri.parse(st.folder)
                val rows = ArrayList<Triple<String, String, Long>>()
                fun scan(docId: String, depth: Int) {
                    val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
                    val dirs = ArrayList<String>()
                    ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                        DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                        while (c.moveToNext()) {
                            val n = c.getString(1) ?: continue
                            if (c.getString(3) == DocumentsContract.Document.MIME_TYPE_DIR) { if (depth == 0 && Regex("\\d{4}-\\d{2}").matches(n)) dirs.add(c.getString(0)) }
                            else if (stamp.matches(n)) rows.add(Triple(c.getString(0), n, c.getLong(2)))
                        }
                    }
                    for (d in dirs) scan(d, 1)
                }
                scan(DocumentsContract.getTreeDocumentId(tree), 0)
                rows.sortedByDescending { it.third }.take(300).forEach { (id, n, t) ->
                    out.put(JSONObject().put("uri", DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()).put("name", n).put("time", t))
                }
            } else {
                @Suppress("DEPRECATION")
                val sel = if (Build.VERSION.SDK_INT >= 29) "${MediaStore.Images.Media.RELATIVE_PATH} LIKE 'Pictures/PYXL%'"
                else "${MediaStore.Images.Media.DATA} LIKE '%/Pictures/PYXL/%'"
                ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED),
                    sel, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n++ < 300) {
                        val uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0).toString())
                        out.put(JSONObject().put("uri", uri.toString()).put("name", c.getString(1)).put("time", c.getLong(2) * 1000))
                    }
                }
            }
        } catch (e: Throwable) { }
        return out
    }

    /** Uri hanya boleh dari folder simpan atau MediaStore gambar. */
    fun allowed(st: TangkapStore, uri: Uri): Boolean {
        val s = uri.toString()
        if (s.startsWith("content://media/")) return true
        val f = st.folder
        return f.isNotBlank() && s.startsWith(f)
    }

    fun delete(ctx: Context, st: TangkapStore, uri: Uri): Boolean {
        if (!allowed(st, uri)) return false
        return try {
            if (uri.authority == "media") ctx.contentResolver.delete(uri, null, null) > 0
            else DocumentsContract.deleteDocument(ctx.contentResolver, uri)
        } catch (e: Throwable) { false }
    }
}
