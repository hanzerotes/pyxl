package cloud.wumboing.pyxl

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast

/**
 * Layanan rekam layar. Punya MediaProjection sendiri (token hanya bisa dipakai sekali,
 * jadi tidak berbagi dengan CaptureService). Kontrol utama lewat notifikasi.
 */
class RecordService : Service() {
    companion object {
        const val ACTION_START = "pyxl.rec.start"
        const val ACTION_STOP = "pyxl.rec.stop"
        const val ACTION_PAUSE = "pyxl.rec.pause"
        private const val CH = "rekam"
        private const val NID = 41

        /** 0 diam, 1 hitung mundur, 2 merekam, 3 dijeda */
        @Volatile var state = 0
        @Volatile var instance: RecordService? = null

        fun start(ctx: Context, code: Int, data: Intent) {
            val i = Intent(ctx, RecordService::class.java).setAction(ACTION_START).putExtra("code", code).putExtra("data", data)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            if (state == 0) return
            ctx.startService(Intent(ctx, RecordService::class.java).setAction(ACTION_STOP))
        }

        fun elapsedMs(): Long = instance?.rec?.elapsedMs() ?: 0L
    }

    private val h = Handler(Looper.getMainLooper())
    private var mp: MediaProjection? = null
    private var mpCallback: MediaProjection.Callback? = null
    private var rec: ScreenRecorder? = null
    private var out: RecSaver.Out? = null
    private lateinit var st: RecStore
    private var countdownView: TextView? = null
    private var pill: TextView? = null
    private var offReceiver: BroadcastReceiver? = null
    private var finishing = false
    private var info = ""

    private val tick = object : Runnable {
        override fun run() {
            val ms = rec?.elapsedMs() ?: 0
            pill?.text = "● " + fmt(ms) + "  ■"
            h.postDelayed(this, 500)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        st = RecStore(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> onStartRequest(intent)
            ACTION_PAUSE -> {
                // startForeground harus tetap dipanggil bila layanan dimulai lewat startForegroundService.
                togglePause()
            }
            ACTION_STOP -> { if (state == 0) { stopSelf() } else finish() }
            else -> if (state == 0) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun micAllowed() = Build.VERSION.SDK_INT < 23 || checkSelfPermission("android.permission.RECORD_AUDIO") == PackageManager.PERMISSION_GRANTED

    private fun startFg(text: String) {
        val n = buildNotification(text)
        if (Build.VERSION.SDK_INT >= 29) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (RecStore(this).audio != "none" && micAllowed()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(NID, n, type)
        } else startForeground(NID, n)
    }

    private fun onStartRequest(intent: Intent) {
        if (state != 0) { startFg("Merekam…"); return }
        finishing = false
        st = RecStore(this)
        startFg("Bersiap…")
        val code = intent.getIntExtra("code", 0)
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra("data", Intent::class.java) else intent.getParcelableExtra("data")
        if (data == null) { toast("Izin rekam layar tidak lengkap"); shutdown(); return }
        if (st.audio != "none" && !micAllowed()) { toast("Izin mikrofon belum diberikan, merekam tanpa suara") }
        try {
            val m = (getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(code, data)
            if (m == null) { toast("Izin rekam layar ditolak"); shutdown(); return }
            mp = m
            val cb = object : MediaProjection.Callback() {
                override fun onStop() { h.post { if (state == 1) shutdown() else finish() } }
            }
            mpCallback = cb
            m.registerCallback(cb, h)
        } catch (e: Throwable) { toast("Gagal memulai: " + (e.message ?: "galat")); shutdown(); return }
        state = 1
        countdown(st.delay)
    }

    // ---- hitung mundur ----

    private fun countdown(n: Int) {
        if (state != 1) return
        if (n <= 0 || !Settings.canDrawOverlays(this)) { hideCountdown(); begin(); return }
        showCountdown(n.toString())
        h.postDelayed({ countdown(n - 1) }, 1000)
    }

    private fun overlayParams(gravity: Int, y: Int, touchable: Boolean): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        var f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) f = f or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type, f, PixelFormat.TRANSLUCENT).apply {
            this.gravity = gravity; this.y = y
        }
    }

    private fun showCountdown(text: String) {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try {
            val v = countdownView ?: TextView(this).apply {
                textSize = 96f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER; setShadowLayer(12f, 0f, 0f, Color.BLACK)
            }.also { wm.addView(it, overlayParams(Gravity.CENTER, 0, false)); countdownView = it }
            v.text = text
        } catch (e: Throwable) { countdownView = null }
    }

    private fun hideCountdown() {
        countdownView?.let { try { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(it) } catch (e: Throwable) { } }
        countdownView = null
    }

    // ---- mulai merekam ----

    private fun begin() {
        if (state != 1) return
        val m = mp ?: return shutdown()
        val o = RecSaver.open(this, st)
        if (o == null) { toast("Tidak bisa membuat file rekaman. Cek folder penyimpanan."); shutdown(); return }
        out = o
        val r = ScreenRecorder(this, m, st, o)
        r.onFail = { msg -> h.post { toast(msg); finish() } }
        val err = r.start()
        if (err != null) {
            toast(err); RecSaver.discard(this, o); out = null; shutdown(); return
        }
        rec = r
        info = "${r.width}×${r.height} · ${st.fps} fps"
        state = 2
        r.warning?.let { toast(it) }
        buzz()
        update()
        if (st.stopOnOff) {
            val rc = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { finish() } }
            offReceiver = rc
            registerReceiver(rc, IntentFilter(Intent.ACTION_SCREEN_OFF))
        }
        if (st.pill) showPill()
        if (st.touches) Touches.turnOn(this)
    }

    private fun togglePause() {
        val r = rec ?: return
        if (state == 2) { r.pause(); state = 3 } else if (state == 3) { r.resume(); state = 2 }
        update()
    }

    // ---- berhenti ----

    private fun finish() {
        if (finishing || state == 0) return
        finishing = true
        h.removeCallbacksAndMessages(null)
        hideCountdown(); hidePill()
        Touches.restore(this)
        val r = rec; val o = out
        state = 0
        if (r == null || o == null) { shutdown(); return }
        update("Menyimpan…")
        Thread {
            val dur = r.stop()
            h.post {
                if (dur >= 0) {
                    RecSaver.finish(this, o)
                    ResultNotifier.showVideo(this, o.uri, fmt(dur) + " · " + info, st.label())
                    toast("Rekaman tersimpan")
                    buzz()
                } else {
                    RecSaver.discard(this, o)
                    toast("Rekaman gagal: tidak ada gambar yang terekam")
                }
                rec = null; out = null
                shutdown()
            }
        }.start()
    }

    private fun shutdown() {
        h.removeCallbacksAndMessages(null)
        Touches.restore(this)
        hideCountdown(); hidePill()
        offReceiver?.let { try { unregisterReceiver(it) } catch (e: Throwable) { } }
        offReceiver = null
        mpCallback?.let { try { mp?.unregisterCallback(it) } catch (e: Throwable) { } }
        try { mp?.stop() } catch (e: Throwable) { }
        mp = null; mpCallback = null
        state = 0
        if (Build.VERSION.SDK_INT >= 24) stopForeground(Service.STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        Touches.restore(this)
        if (instance === this) instance = null
        if (state != 0) { rec?.let { Thread { it.stop() }.start() }; out?.let { RecSaver.discard(this, it) } ; state = 0 }
        hideCountdown(); hidePill()
        super.onDestroy()
    }

    // ---- notifikasi ----

    private fun buildNotification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "Rekam layar", NotificationManager.IMPORTANCE_LOW))
        val fl = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), fl)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else @Suppress("DEPRECATION") Notification.Builder(this)
        b.setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("PYXL").setContentText(text)
            .setContentIntent(open).setOngoing(true)
        val r = rec
        if (state == 2 && r != null) b.setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - r.elapsedMs())
        else b.setShowWhen(false)
        if (state == 2 || state == 3) {
            val pause = PendingIntent.getService(this, 1, Intent(this, RecordService::class.java).setAction(ACTION_PAUSE), fl)
            b.addAction(Notification.Action.Builder(null, if (state == 3) "Lanjut" else "Jeda", pause).build())
        }
        val stop = PendingIntent.getService(this, 2, Intent(this, RecordService::class.java).setAction(ACTION_STOP), fl)
        b.addAction(Notification.Action.Builder(null, if (state == 1) "Batal" else "Berhenti", stop).build())
        return b.build()
    }

    private fun update(text: String? = null) {
        val t = text ?: when (state) { 1 -> "Bersiap…"; 3 -> "Dijeda"; else -> "Merekam layar" }
        try { getSystemService(NotificationManager::class.java).notify(NID, buildNotification(t)) } catch (e: Throwable) { }
    }

    // ---- simbol opsional (ikut terekam di video) ----

    private fun showPill() {
        if (!Settings.canDrawOverlays(this)) return
        try {
            val d = resources.displayMetrics.density
            val v = TextView(this).apply {
                textSize = 13f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
                background = GradientDrawable().apply { setColor(0xCCFF3B30.toInt()); cornerRadius = 40f * d }
                text = "● 00:00  ■"
                setOnClickListener { finish() }
            }
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(v, overlayParams(Gravity.TOP or Gravity.CENTER_HORIZONTAL, (36 * d).toInt(), true))
            pill = v
            h.post(tick)
        } catch (e: Throwable) { pill = null }
    }

    private fun hidePill() {
        h.removeCallbacks(tick)
        pill?.let { try { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(it) } catch (e: Throwable) { } }
        pill = null
    }

    private fun buzz() {
        if (!st.vibrate) return
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)) else @Suppress("DEPRECATION") v.vibrate(60)
        } catch (e: Throwable) { }
    }

    private fun toast(s: String) = Toast.makeText(applicationContext, s, Toast.LENGTH_LONG).show()

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }
}
