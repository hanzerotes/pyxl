package cloud.wumboing.pyxl

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Mesin rekam layar: H.264 dari Surface + (opsional) AAC dari mikrofon dan/atau suara device,
 * ditulis ke MP4 lewat MediaMuxer. Jeda memakai PARAMETER_KEY_SUSPEND dan menggeser timestamp.
 */
class ScreenRecorder(
    private val ctx: Context,
    private val mp: MediaProjection,
    private val st: RecStore,
    private val out: RecSaver.Out,
) {
    companion object {
        private const val VIDEO = 0
        private const val AUDIO = 1
        private const val RATE = 44100

        /** Ukuran layar nyata: lebar, tinggi, dpi. */
        fun screen(ctx: Context): Triple<Int, Int, Int> {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val dpi = ctx.resources.displayMetrics.densityDpi
            return if (Build.VERSION.SDK_INT >= 30) {
                val b = wm.currentWindowMetrics.bounds
                Triple(b.width(), b.height(), dpi)
            } else {
                val m = DisplayMetrics()
                @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
                Triple(m.widthPixels, m.heightPixels, m.densityDpi)
            }
        }

        /** Skala sisi pendek ke [res] (0 = asli), genap. */
        fun fit(w: Int, h: Int, res: Int): Pair<Int, Int> {
            val short = minOf(w, h)
            val k = if (res <= 0 || res >= short) 1.0 else res.toDouble() / short
            return Pair(Math.round(w * k).toInt() / 2 * 2, Math.round(h * k).toInt() / 2 * 2)
        }

        fun bitrate(w: Int, h: Int, mbps: Int, fps: Int = 30): Int {
            val px = w.toDouble() * h / (1920.0 * 1080.0)
            val f = when (fps) { 60 -> 1.5; 24 -> 0.85; else -> 1.0 }
            return (mbps * 1_000_000 * px * f).toInt().coerceIn(500_000, 40_000_000)
        }
    }

    var onFail: ((String) -> Unit)? = null

    private val lock = Object()
    private var venc: MediaCodec? = null
    private var aenc: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var vd: VirtualDisplay? = null
    private var surface: Surface? = null
    private var mic: AudioRecord? = null
    private var dev: AudioRecord? = null
    private var vThread: Thread? = null
    private var aThread: Thread? = null

    private val track = intArrayOf(-1, -1)
    private val lastPts = longArrayOf(-1, -1)
    private var need = 1
    private var added = 0
    private var started = false
    private class Queued(val kind: Int, val data: ByteArray, val flags: Int, val pts: Long)
    private val queue = ArrayList<Queued>()

    @Volatile private var stopping = false
    @Volatile private var paused = false
    @Volatile private var pauseStartUs = Long.MAX_VALUE
    private val pauses = CopyOnWriteArrayList<LongArray>()
    private var t0Us = 0L
    var width = 0; private set
    var height = 0; private set
    /** Peringatan non-fatal untuk ditampilkan, misalnya suara device tidak bisa dipakai. */
    var warning: String? = null; private set
    var hasAudio = false; private set

    private fun nowUs() = System.nanoTime() / 1000

    /** Mengembalikan pesan galat, atau null kalau berhasil mulai. */
    fun start(): String? {
        try {
            val (sw, sh, dpi) = screen(ctx)
            var (w, h) = fit(sw, sh, st.res)
            val fps = st.fps
            val mime = MediaFormat.MIMETYPE_VIDEO_AVC

            // Pastikan ukuran didukung encoder; kalau tidak, kecilkan bertahap.
            val caps = try {
                val name = MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(MediaFormat.createVideoFormat(mime, w, h))
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { it.name == name }?.getCapabilitiesForType(mime)?.videoCapabilities
            } catch (e: Throwable) { null }

            var enc: MediaCodec? = null
            var tries = 0
            while (enc == null && tries < 6) {
                tries++
                if (caps != null) {
                    val wa = maxOf(2, caps.widthAlignment); val ha = maxOf(2, caps.heightAlignment)
                    w = w / wa * wa; h = h / ha * ha
                    if (!caps.isSizeSupported(w, h)) { w = (w * 3 / 4) / wa * wa; h = (h * 3 / 4) / ha * ha; continue }
                }
                try {
                    val f = MediaFormat.createVideoFormat(mime, w, h).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                        setInteger(MediaFormat.KEY_BIT_RATE, bitrate(w, h, st.mbps, fps))
                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                        setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 500_000L)
                        setInteger("max-fps-to-encoder", fps)
                        if (Build.VERSION.SDK_INT >= 23) setInteger(MediaFormat.KEY_PRIORITY, 0)
                    }
                    val c = MediaCodec.createEncoderByType(mime)
                    try { c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) } catch (e: Throwable) { c.release(); throw e }
                    enc = c
                } catch (e: Throwable) {
                    w = (w * 3 / 4) / 2 * 2; h = (h * 3 / 4) / 2 * 2
                }
            }
            if (enc == null) return "Perangkat tidak bisa menyandikan video dengan pengaturan ini. Coba resolusi lebih kecil."
            venc = enc
            width = w; height = h
            surface = enc.createInputSurface()

            // Audio
            val wantMic = st.audio == "mic" || st.audio == "both"
            val wantDev = (st.audio == "device" || st.audio == "both") && Build.VERSION.SDK_INT >= 29
            if (wantMic) mic = makeMic()
            if (wantDev) dev = makeDevice()
            if (wantMic && mic == null) warning = "Mikrofon tidak bisa dipakai"
            if (wantDev && dev == null) warning = "Suara device tidak bisa direkam"
            hasAudio = mic != null || dev != null
            if (hasAudio) {
                val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                val a = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                a.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                aenc = a
            }
            need = if (hasAudio) 2 else 1

            muxer = MediaMuxer(out.pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            enc.start()
            aenc?.start()
            vd = mp.createVirtualDisplay("pyxl-rekam", w, h, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null)
                ?: return "Gagal membuat layar virtual"
            t0Us = nowUs()

            vThread = Thread({ videoLoop() }, "pyxl-venc").also { it.start() }
            if (hasAudio) aThread = Thread({ audioLoop() }, "pyxl-aenc").also { it.start() }
            return null
        } catch (e: Throwable) {
            cleanup()
            return "Gagal mulai merekam: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    private fun bufSize(): Int = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 8192) * 2

    private fun makeMic(): AudioRecord? = try {
        val r = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize())
        if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null }
    } catch (e: Throwable) { null }

    private fun makeDevice(): AudioRecord? = try {
        if (Build.VERSION.SDK_INT < 29) null else {
            val cfg = AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val r = AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(cfg)
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(bufSize())
                .build()
            if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null }
        }
    } catch (e: Throwable) { null }

    // ---- timestamp dan jeda ----

    private fun adjust(ptsUs: Long): Long {
        var off = 0L
        for (p in pauses) { if (ptsUs >= p[1]) off += p[1] - p[0] else if (ptsUs > p[0]) off += ptsUs - p[0] }
        val ps = pauseStartUs
        if (ps != Long.MAX_VALUE && ptsUs > ps) off += ptsUs - ps
        return (ptsUs - off - t0Us).coerceAtLeast(0)
    }

    fun isPaused() = paused

    fun pause() {
        if (paused || stopping) return
        pauseStartUs = nowUs(); paused = true
        suspendVideo(true)
    }

    fun resume() {
        if (!paused) return
        pauses.add(longArrayOf(pauseStartUs, nowUs()))
        pauseStartUs = Long.MAX_VALUE; paused = false
        suspendVideo(false)
    }

    private fun suspendVideo(on: Boolean) {
        try {
            venc?.setParameters(Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_SUSPEND, if (on) 1 else 0)
                if (!on) putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
        } catch (e: Throwable) { }
    }

    /** Lama rekaman bersih (tanpa jeda), ms. */
    fun elapsedMs(): Long {
        val end = if (paused) pauseStartUs else nowUs()
        var gone = 0L
        for (p in pauses) gone += p[1] - p[0]
        return ((end - t0Us - gone) / 1000).coerceAtLeast(0)
    }

    // ---- muxer ----

    private fun addTrack(kind: Int, f: MediaFormat) {
        synchronized(lock) {
            if (track[kind] >= 0) return
            track[kind] = muxer!!.addTrack(f)
            added++
            if (added == need) beginMux()
        }
    }

    /** Dipanggil di dalam lock: mulai menulis dan kosongkan antrean. */
    private fun beginMux() {
        muxer!!.start(); started = true
        for (q in queue) if (track[q.kind] >= 0) writeNow(q.kind, ByteBuffer.wrap(q.data), q.flags, q.pts)
        queue.clear()
    }

    private fun writeNow(kind: Int, data: ByteBuffer, flags: Int, pts: Long) {
        val info = MediaCodec.BufferInfo()
        val p = if (pts <= lastPts[kind]) lastPts[kind] + 1 else pts
        lastPts[kind] = p
        info.set(0, data.remaining(), p, flags)
        muxer!!.writeSampleData(track[kind], data, info)
    }

    private fun sample(kind: Int, buf: ByteBuffer, info: MediaCodec.BufferInfo, pts: Long) {
        buf.position(info.offset); buf.limit(info.offset + info.size)
        synchronized(lock) {
            if (started) writeNow(kind, buf, info.flags, pts)
            else {
                val b = ByteArray(info.size); buf.get(b)
                queue.add(Queued(kind, b, info.flags, pts))
                // Suara tak kunjung siap: lanjut tanpa suara supaya video tidak menumpuk di memori.
                if (queue.size > 400 && track[VIDEO] >= 0 && added < need) { need = added; beginMux() }
            }
        }
    }

    // ---- video ----

    private fun videoLoop() {
        val c = venc ?: return
        val info = MediaCodec.BufferInfo()
        try {
            while (true) {
                val i = c.dequeueOutputBuffer(info, 10_000)
                when {
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> addTrack(VIDEO, c.outputFormat)
                    i >= 0 -> {
                        val b = c.getOutputBuffer(i)
                        val skip = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0 || info.size <= 0
                        if (b != null && !skip && !(paused && info.presentationTimeUs > pauseStartUs)) {
                            sample(VIDEO, b, info, adjust(info.presentationTimeUs))
                        }
                        c.releaseOutputBuffer(i, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
                if (stopping && i == MediaCodec.INFO_TRY_AGAIN_LATER && eosWait()) return
            }
        } catch (e: Throwable) { if (!stopping) onFail?.invoke("Perekam video berhenti: " + (e.message ?: "galat")) }
    }

    private var eosSince = 0L
    private fun eosWait(): Boolean {
        if (eosSince == 0L) eosSince = System.currentTimeMillis()
        return System.currentTimeMillis() - eosSince > 3000
    }

    // ---- audio ----

    private fun audioLoop() {
        val c = aenc ?: return
        val info = MediaCodec.BufferInfo()
        val a = ShortArray(1024); val b = ShortArray(1024)
        val bytes = ByteArray(2048)
        try {
            mic?.startRecording(); dev?.startRecording()
            var base = (nowUs() - t0Us).coerceAtLeast(0)
            var samples = 0L
            while (!stopping) {
                var n = 1024
                var ra = 0; var rb = 0
                if (mic != null) { ra = mic!!.read(a, 0, 1024); if (ra < 0) break }
                if (dev != null) { rb = dev!!.read(b, 0, 1024); if (rb < 0) break }
                n = when { mic != null && dev != null -> minOf(ra, rb); mic != null -> ra; else -> rb }
                if (n <= 0) continue
                if (paused) continue
                // Kalau pembacaan sempat macet (misalnya suara device senyap), geser jam audio mengikuti jam dinding.
                val chunkUs = n * 1_000_000L / RATE
                val drift = adjust(nowUs()) - (base + samples * 1_000_000L / RATE + chunkUs)
                if (drift > 150_000L) base += drift
                for (k in 0 until n) {
                    var v = 0
                    if (mic != null) v += a[k]
                    if (dev != null) v += b[k]
                    val s = v.coerceIn(-32768, 32767)
                    bytes[2 * k] = (s and 0xff).toByte()
                    bytes[2 * k + 1] = ((s shr 8) and 0xff).toByte()
                }
                feed(c, bytes, n * 2, base + samples * 1_000_000L / RATE, false)
                samples += n
                drainAudio(c, info)
            }
            feed(c, bytes, 0, base + samples * 1_000_000L / RATE, true)
            val end = System.currentTimeMillis() + 2500
            while (System.currentTimeMillis() < end) { if (drainAudio(c, info)) break; Thread.sleep(5) }
        } catch (e: Throwable) {
            if (!stopping) onFail?.invoke("Perekam suara berhenti: " + (e.message ?: "galat"))
        } finally {
            try { mic?.stop() } catch (e: Throwable) { }
            try { dev?.stop() } catch (e: Throwable) { }
        }
    }

    private fun feed(c: MediaCodec, data: ByteArray, len: Int, pts: Long, eos: Boolean) {
        val end = System.currentTimeMillis() + 2000
        while (System.currentTimeMillis() < end) {
            val i = c.dequeueInputBuffer(10_000)
            if (i >= 0) {
                val ib = c.getInputBuffer(i)!!
                ib.clear(); ib.put(data, 0, len)
                c.queueInputBuffer(i, 0, len, pts, if (eos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                return
            }
            drainAudio(c, MediaCodec.BufferInfo())
        }
    }

    /** Mengembalikan true kalau sudah mencapai akhir aliran. */
    private fun drainAudio(c: MediaCodec, info: MediaCodec.BufferInfo): Boolean {
        while (true) {
            val i = c.dequeueOutputBuffer(info, 0)
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) return false
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { addTrack(AUDIO, c.outputFormat); continue }
            if (i < 0) continue
            val b = c.getOutputBuffer(i)
            if (b != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) sample(AUDIO, b, info, info.presentationTimeUs)
            c.releaseOutputBuffer(i, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
        }
    }

    // ---- berhenti ----

    /** Mengembalikan lama rekaman (ms), atau -1 kalau file gagal dibuat. */
    fun stop(): Long {
        val dur = elapsedMs()
        if (paused) { pauses.add(longArrayOf(pauseStartUs, nowUs())); pauseStartUs = Long.MAX_VALUE; paused = false; suspendVideo(false) }
        stopping = true
        try { vd?.release() } catch (e: Throwable) { }
        vd = null
        try { venc?.signalEndOfInputStream() } catch (e: Throwable) { }
        try { vThread?.join(4000) } catch (e: Throwable) { }
        try { aThread?.join(4000) } catch (e: Throwable) { }
        var ok = false
        synchronized(lock) {
            try { if (started) { muxer?.stop(); ok = true } } catch (e: Throwable) { ok = false }
        }
        cleanup()
        return if (ok) dur else -1
    }

    private fun cleanup() {
        try { vd?.release() } catch (e: Throwable) { }
        try { surface?.release() } catch (e: Throwable) { }
        try { venc?.stop() } catch (e: Throwable) { }
        try { venc?.release() } catch (e: Throwable) { }
        try { aenc?.stop() } catch (e: Throwable) { }
        try { aenc?.release() } catch (e: Throwable) { }
        try { muxer?.release() } catch (e: Throwable) { }
        try { mic?.release() } catch (e: Throwable) { }
        try { dev?.release() } catch (e: Throwable) { }
        venc = null; aenc = null; muxer = null; mic = null; dev = null
    }
}
