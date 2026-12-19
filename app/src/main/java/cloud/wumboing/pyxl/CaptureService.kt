package cloud.wumboing.pyxl

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast

/**
 * Menjaga satu MediaProjection + satu VirtualDisplay (Android 14 melarang membuat ulang dari token yang sama)
 * dan menyimpan frame terbaru. Simbol melayang hanya tampil saat tidak ada layar PYXL di depan.
 */
class CaptureService : Service() {
    companion object {
        const val ACTION_START = "pyxl.tk.start"
        const val ACTION_STOP = "pyxl.tk.stop"
        const val CHANNEL = "tangkap"
        const val NOTIF = 4401
        @Volatile var running = false
        @Volatile var instance: CaptureService? = null

        fun start(ctx: Context, code: Int, data: Intent) {
            val i = Intent(ctx, CaptureService::class.java).setAction(ACTION_START)
                .putExtra("code", code).putExtra("data", data)
            ctx.startForegroundService(i)
        }
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, CaptureService::class.java).setAction(ACTION_STOP)) }
        const val ACTION_LONG_DONE = "pyxl.tk.longdone"
        const val ACTION_LONG_CANCEL = "pyxl.tk.longcancel"
        /** Dipakai Quick Settings Tile: tangkap sekarang kalau layanan aktif. */
        /** Dipakai tombol di beranda: 0 = penuh, 1 = area, 2 = panjang. */
        fun run(kind: Int): Boolean {
            val s = instance ?: return false
            s.main.post { when (kind) { 1 -> s.capture(true, 700L); 2 -> s.startLong(); else -> s.capture(false, 700L) } }
            return true
        }
        fun captureFromTile(): Boolean { val s = instance ?: return false; s.main.post { s.capture(false, 700L) }; return true }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var ht: HandlerThread
    private lateinit var bg: Handler
    private lateinit var wm: WindowManager
    private lateinit var store: TangkapStore
    private var mp: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var last: Image? = null
    private var bubble: BubbleView? = null
    private var menu: FanMenu? = null
    private var sw = 0; private var sh = 0; private var dpi = 0
    private var busy = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        store = TangkapStore(this)
        ht = HandlerThread("tk-frames").also { it.start() }
        bg = Handler(ht.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { shutdown(); return START_NOT_STICKY }
        if (intent?.action == ACTION_LONG_DONE) { finishLong(true); return START_NOT_STICKY }
        if (intent?.action == ACTION_LONG_CANCEL) { finishLong(false); return START_NOT_STICKY }
        if (intent?.action != ACTION_START) return START_NOT_STICKY
        // startForegroundService() selalu menuntut startForeground() dalam 5 detik, termasuk kalau sudah jalan.
        startForegroundNow()
        if (running) return START_NOT_STICKY
        @Suppress("DEPRECATION")
        val data = intent.getParcelableExtra<Intent>("data")
        val code = intent.getIntExtra("code", 0)
        if (data == null) { shutdown(); return START_NOT_STICKY }
        try {
            val m = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p = m.getMediaProjection(code, data)
            mp = p
            // Android 14: wajib mendaftarkan callback sebelum membuat VirtualDisplay.
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { main.post { shutdown() } }
            }, main)
            measure()
            buildDisplay()
        } catch (e: Throwable) { shutdown(); return START_NOT_STICKY }
        running = true; instance = this
        AppVisibility.listener = { main.post { syncBubble() } }
        syncBubble()
        return START_NOT_STICKY
    }

    private fun buildNotification(long: Boolean): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Tangkap Layar", NotificationManager.IMPORTANCE_LOW))
        val fl = PendingIntent.FLAG_IMMUTABLE
        val stop = PendingIntent.getService(this, 1, Intent(this, CaptureService::class.java).setAction(ACTION_STOP), fl)
        val open = PendingIntent.getActivity(this, 2, Intent(this, HomeActivity::class.java), fl)
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentIntent(open)
            .setOngoing(true)
        if (long) {
            val done = PendingIntent.getService(this, 3, Intent(this, CaptureService::class.java).setAction(ACTION_LONG_DONE), fl)
            val cancel = PendingIntent.getService(this, 4, Intent(this, CaptureService::class.java).setAction(ACTION_LONG_CANCEL), fl)
            b.setContentTitle("Tangkap panjang").setContentText("Gulir ke bawah pelan-pelan, lalu tekan Selesai")
                .addAction(Notification.Action.Builder(null, "Selesai", done).build())
                .addAction(Notification.Action.Builder(null, "Batal", cancel).build())
        } else {
            b.setContentTitle("Tangkap Layar aktif").setContentText("Ketuk simbol untuk menangkap layar")
                .addAction(Notification.Action.Builder(null, "Matikan", stop).build())
        }
        return b.build()
    }

    private fun showNotification(long: Boolean) {
        try { getSystemService(NotificationManager::class.java).notify(NOTIF, buildNotification(long)) } catch (e: Throwable) { }
    }

    private fun startForegroundNow() {
        val n = buildNotification(false)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(NOTIF, n)
    }

    private fun measure() {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds; sw = b.width(); sh = b.height()
        } else {
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m); sw = m.widthPixels; sh = m.heightPixels
        }
        dpi = resources.displayMetrics.densityDpi
    }

    private fun buildDisplay() {
        val r = ImageReader.newInstance(sw, sh, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ rd ->
            val img = try { rd.acquireLatestImage() } catch (e: Throwable) { null } ?: return@setOnImageAvailableListener
            synchronized(this) { last?.close(); last = img }
        }, bg)
        reader = r
        val cur = vd
        if (cur == null) {
            vd = mp!!.createVirtualDisplay("pyxl-tangkap", sw, sh, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, bg)
        } else {
            cur.resize(sw, sh, dpi); cur.surface = r.surface
        }
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (!running) return
        val old = reader
        measure()
        synchronized(this) { last?.close(); last = null }
        buildDisplay()
        old?.close()
        bubble?.snap()
    }

    // ---------- simbol melayang ----------
    private fun syncBubble() {
        if (!running) return
        if (AppVisibility.started > 0 || busy) { removeBubble(); return }
        if (bubble != null) return
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        val v = BubbleView(this, lp, wm)
        lp.x = if (store.bubbleRight) resources.displayMetrics.widthPixels - v.size else 0
        lp.y = store.bubbleY
        v.tipRight = store.bubbleRight
        v.autoHide = store.autoHide
        v.onTap = { if (menu != null) closeMenu() else showFan(lp, v) }
        v.onLong = { capture(false) } // tahan = tangkap langsung
        v.onMoved = { y, right -> store.bubbleY = y; store.bubbleRight = right }
        try { wm.addView(v, lp); bubble = v; v.scheduleIdle() } catch (e: Throwable) { Toast.makeText(this, "Izin tampil di atas aplikasi lain belum aktif", Toast.LENGTH_LONG).show() }
    }

    private fun removeBubble() {
        closeMenu()
        bubble?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        bubble = null
    }

    /** Menu kipas: ikon-ikon bulat mengipas dari simbol. Ketuk simbol lagi atau di luar tombol untuk menutup. */
    private fun showFan(at: WindowManager.LayoutParams, v: BubbleView) {
        closeMenu()
        val cx = at.x + v.size / 2f
        val cy = at.y + v.size / 2f
        val sw = resources.displayMetrics.widthPixels
        val toLeft = cx > sw / 2f
        val items = ArrayList<FanItem>()
        items.add(FanItem(FanItem.Kind.OPEN, "Buka PYXL") { startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
        items.add(FanItem(FanItem.Kind.LONG, "Tangkap panjang") { startLong() })
        items.add(FanItem(FanItem.Kind.CAPTURE, "Tangkap layar", primary = true) { capture(false) })
        items.add(FanItem(FanItem.Kind.AREA, "Pilih area") { capture(true) })
        items.add(FanItem(FanItem.Kind.OFF, "Matikan", danger = true) { shutdown() })
        val m = FanMenu(this, items, cx, cy, toLeft) { closeMenu() }
        try {
            wm.addView(m, FanMenu.layoutParams())
            menu = m
            v.holdOpen = true
        } catch (e: Exception) { }
    }

    private fun closeMenu() {
        menu?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        menu = null
        bubble?.holdOpen = false
    }

    // ---------- tangkap ----------
    private fun capture(forceEdit: Boolean, extraWait: Long = 0L) {
        if (busy || !running) return
        busy = true
        removeBubble()
        // Beri waktu simbol hilang dari layar dan frame baru masuk.
        val wait = store.delay * 1000L + 320L + extraWait
        main.postDelayed({
            val bmp = grab()
            if (bmp == null) {
                busy = false; syncBubble()
                Toast.makeText(this, "Gagal menangkap layar", Toast.LENGTH_SHORT).show()
                return@postDelayed
            }
            if (looksBlocked(bmp)) {
                bmp.recycle(); busy = false; syncBubble()
                Toast.makeText(this, "Layar ini tampak hitam. Aplikasinya mungkin memblokir tangkap layar", Toast.LENGTH_LONG).show()
                return@postDelayed
            }
            if (store.vibrate) buzz()
            deliver(bmp, forceEdit)
        }, wait)
    }

    /** Hasil tangkapan (biasa atau panjang) masuk ke editor atau langsung disimpan. */
    private fun deliver(bmp: Bitmap, forceEdit: Boolean) {
        if (forceEdit || store.after == "edit") {
            PendingShot.bmp = bmp // dioper lewat memori, tanpa menulis PNG dulu
            startActivity(Intent(this, EditorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // busy dilepas oleh editorClosed()
        } else {
            Thread {
                val size = "${bmp.width}×${bmp.height}"
                val uri = ShotSaver.save(this, bmp, store)
                bmp.recycle()
                main.post {
                    busy = false; syncBubble()
                    if (uri != null) {
                        Toast.makeText(this, "Tersimpan di " + store.label(), Toast.LENGTH_SHORT).show()
                        ResultNotifier.showImage(this, uri, size, store.label())
                    } else Toast.makeText(this, "Gagal menyimpan", Toast.LENGTH_SHORT).show()
                }
            }.start()
        }
    }

    // ---------- tangkap panjang ----------
    private var longShot: LongShot? = null
    private var longTick: Runnable? = null
    private var longStarted = 0L

    private fun startLong() {
        if (busy || !running) return
        busy = true
        removeBubble()
        Toast.makeText(this, "Tangkap panjang: gulir layar ke bawah pelan-pelan, lalu tekan Selesai di notifikasi", Toast.LENGTH_LONG).show()
        main.postDelayed({
            val first = grab()
            if (first == null || looksBlocked(first)) {
                first?.recycle()
                busy = false; syncBubble()
                Toast.makeText(this, "Gagal menangkap layar", Toast.LENGTH_SHORT).show()
                return@postDelayed
            }
            longShot = LongShot(first)
            longStarted = System.currentTimeMillis()
            showNotification(true)
            val t = object : Runnable {
                override fun run() {
                    val ls = longShot ?: return
                    if (System.currentTimeMillis() - longStarted > 120_000L) { finishLong(true); return }
                    bg.post {
                        val f = grab()
                        if (f != null) {
                            val added = try { ls.add(f) } catch (e: Throwable) { false }
                            f.recycle()
                            if (ls.full) main.post { finishLong(true) }
                        }
                    }
                    main.postDelayed(this, 280)
                }
            }
            longTick = t
            main.postDelayed(t, 600)
        }, 1500)
    }

    private fun finishLong(save: Boolean) {
        val ls = longShot ?: return
        longShot = null
        longTick?.let { main.removeCallbacks(it) }; longTick = null
        showNotification(false)
        if (!save) { ls.release(); busy = false; syncBubble(); return }
        Thread {
            val out = try { ls.finish() } catch (e: Throwable) { null }
            main.post {
                if (out == null) {
                    busy = false; syncBubble()
                    Toast.makeText(this, "Tidak ada gulir yang terdeteksi. Gulir lebih pelan, jangan menyentuh notifikasi sambil menggulir", Toast.LENGTH_LONG).show()
                } else {
                    if (store.vibrate) buzz()
                    deliver(out, false)
                }
            }
        }.start()
    }

    private fun grab(): Bitmap? {
        // Salin piksel sambil memegang kunci yang sama dengan listener frame,
        // supaya frame tidak ditutup di tengah penyalinan.
        return try {
            synchronized(this) {
                val img = last ?: return null
                val pl = img.planes[0]
                val w = pl.rowStride / pl.pixelStride
                val full = Bitmap.createBitmap(w, img.height, Bitmap.Config.ARGB_8888)
                full.copyPixelsFromBuffer(pl.buffer)
                if (w == img.width) full
                else Bitmap.createBitmap(full, 0, 0, img.width, img.height).also { full.recycle() }
            }
        } catch (e: Throwable) { null }
    }

    /** Aplikasi dengan FLAG_SECURE menghasilkan bingkai hitam polos. Cek kisi titik; hitam di semua titik berarti diblokir. */
    private fun looksBlocked(b: Bitmap): Boolean {
        return try {
            val n = 20
            for (i in 1 until n) for (j in 1 until n) {
                val c = b.getPixel(b.width * i / n, b.height * j / n)
                if ((c and 0xFFFFFF) > 0x060606) return false
            }
            true
        } catch (e: Throwable) { false }
    }

    @Suppress("DEPRECATION")
    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) else v.vibrate(40)
        } catch (e: Exception) { }
    }

    private fun shutdown() {
        running = false; instance = null
        longTick?.let { main.removeCallbacks(it) }; longTick = null
        longShot?.release(); longShot = null
        AppVisibility.listener = null
        removeBubble()
        try { vd?.release() } catch (e: Exception) { }
        vd = null
        try { mp?.stop() } catch (e: Exception) { }
        mp = null
        synchronized(this) { last?.close(); last = null }
        try { reader?.close() } catch (e: Exception) { }
        reader = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Dipanggil EditorActivity setelah selesai, supaya simbol muncul lagi. */
    fun editorClosed() { busy = false; main.post { syncBubble() } }

    override fun onDestroy() {
        if (running) shutdown()
        ht.quitSafely()
        super.onDestroy()
    }
}
