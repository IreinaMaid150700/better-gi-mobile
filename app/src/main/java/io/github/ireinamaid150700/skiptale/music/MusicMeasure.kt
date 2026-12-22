package io.github.ireinamaid150700.skiptale.music

import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.annotation.MainThread
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.BuildConfig
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.capture.ScreenCaptureService
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import io.github.ireinamaid150700.skiptale.core.music.FrameSample
import io.github.ireinamaid150700.skiptale.core.music.FrameTiming
import io.github.ireinamaid150700.skiptale.core.music.LaneGeometry
import io.github.ireinamaid150700.skiptale.core.music.LaneLayout
import io.github.ireinamaid150700.skiptale.core.music.MeasureAction
import io.github.ireinamaid150700.skiptale.core.music.MeasurePhase
import io.github.ireinamaid150700.skiptale.core.music.MeasureSession
import io.github.ireinamaid150700.skiptale.core.music.MeasureStopReason
import io.github.ireinamaid150700.skiptale.core.music.MeasureSummary
import io.github.ireinamaid150700.skiptale.core.music.ProfileFrame
import io.github.ireinamaid150700.skiptale.core.music.RgbaFrame
import io.github.ireinamaid150700.skiptale.core.music.estimateFallSpeed
import io.github.ireinamaid150700.skiptale.core.music.frameTiming
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Nối công cụ Đo 千音雅集 (PR A, issue #14) với nút nổi, phần chụp và phần chạm. Logic nằm ở [MeasureSession] trong
 * `core`; ở đây chỉ có vòng đời và việc của Android.
 *
 * Khi chủ chạm nút nổi lúc công cụ đang bật: nếu chưa chia sẻ màn hình thì mở SkipTale để xin quyền; nếu đang đo thì
 * dừng; còn lại thì bắt đầu một lần đo. Mỗi lần đo có luồng riêng, bộ nhận khung riêng (màn ảo của phần chụp được chuyển
 * sang bộ này trong lúc đo, xem [ScreenCaptureService.redirectFrames]) và thư mục log riêng.
 */
object MusicMeasure {

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Lần đo đang chạy; chỉ đọc và gán trên main thread. */
    private var current: MeasureRun? = null

    /** Nút nổi được chạm trong lúc công cụ Đo đang bật. */
    @MainThread
    fun onBubbleClick(context: Context) {
        current?.let {
            it.requestStop(MeasureStopReason.USER)
            return
        }
        if (AppState.exclusiveTool.value != ExclusiveTool.MUSIC_MEASURE) return
        val capture = ScreenCaptureService.instance
        val size = capture?.frameSize
        if (capture == null || size == null || !AppState.captureActive.value) {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_REQUEST_CAPTURE, true),
            )
            return
        }
        try {
            current = MeasureRun(context.applicationContext, capture, size.first, size.second).also { it.start() }
        } catch (e: Exception) {
            AppLog.e("music measure start failed", e)
            current = null
        }
    }

    /** Phần chụp sắp dừng: đóng bộ nhận khung của lần đo ngay, trước khi màn ảo và bộ của AutoSkip bị đóng. */
    @MainThread
    fun onCaptureStopping() {
        current?.stopForCaptureShutdown()
    }

    @MainThread
    private fun onRunFinished(run: MeasureRun) {
        if (current === run) current = null
    }

    /**
     * Một lần đo. Khung được xử lý trên luồng [thread]; [MeasureSession] chỉ được gọi trên luồng đó.
     * Đóng bộ nhận khung luôn đi qua [frameLock], để không đóng khi đang đọc một ảnh.
     */
    private class MeasureRun(
        private val context: Context,
        private val capture: ScreenCaptureService,
        private val frameWidth: Int,
        private val frameHeight: Int,
    ) {
        private val thread = HandlerThread("music-measure").apply { start() }
        private val handler = Handler(thread.looper)
        private val reader = ImageReader.newInstance(frameWidth, frameHeight, PixelFormat.RGBA_8888, MAX_IMAGES)
        private val frameLock = Any()
        private var readerClosed = false

        private val session = MeasureSession(System::nanoTime)
        private val readings = AndroidDeviceReadings(context)
        private val startedAtMillis = System.currentTimeMillis()
        private val dir = newRunDir(context)
        private val recorder = MeasureRecorder(dir, frameWidth, frameHeight)
        private val watchers = CoroutineScope(Dispatchers.Main)

        // Chỉ dùng trên luồng đo.
        private var geometry: LaneGeometry? = null
        private var frameIndex = 0
        private var timestamps = LongArray(INITIAL_FRAMES)
        private var processing = LongArray(INITIAL_FRAMES)
        private val profiles = ArrayList<ProfileFrame>()
        private var recordingStartedAt = 0L
        private val refresh = ArrayList<Float?>()
        private val temperature = ArrayList<Float?>()
        private var finished = false

        fun start() {
            reader.setOnImageAvailableListener({ onImage() }, handler)
            if (!capture.redirectFrames(reader.surface)) {
                reader.close()
                thread.quitSafely()
                throw IllegalStateException("capture has no virtual display")
            }
            AppState.measureStatus.value = MeasureStatus.Running(startedAtMillis, MeasurePhase.FINDING_LANES)
            AppLog.i("music measure start dir=${dir.name} frame=${frameWidth}x$frameHeight")
            handler.post {
                session.start()
                recorder.event(System.nanoTime(), "start")
                takeReading()
            }
            handler.postDelayed(::tick, TICK_MS)
            watchStops()
        }

        /** Dừng từ bất kỳ luồng nào; việc dừng chạy trên luồng đo. */
        fun requestStop(reason: MeasureStopReason) {
            handler.post { handle(session.stop(reason), frame = null) }
        }

        /** Phần chụp đang dừng (main thread): trả màn ảo về AutoSkip và đóng bộ nhận khung ngay, rồi mới kết thúc. */
        @MainThread
        fun stopForCaptureShutdown() {
            capture.redirectFrames(null)
            closeReader()
            requestStop(MeasureStopReason.CAPTURE_STOPPED)
        }

        /** Tắt công cụ, mất Trợ năng hay mất chia sẻ màn hình giữa chừng thì dừng với lý do tương ứng. */
        private fun watchStops() {
            watchers.launch {
                AppState.exclusiveTool.first { it != ExclusiveTool.MUSIC_MEASURE }
                requestStop(MeasureStopReason.TOOL_OFF)
            }
            watchers.launch {
                AppState.accessibilityConnected.first { !it }
                requestStop(MeasureStopReason.ACCESSIBILITY_OFF)
            }
            watchers.launch {
                AppState.captureActive.first { !it }
                requestStop(MeasureStopReason.CAPTURE_STOPPED)
            }
        }

        private fun onImage() {
            synchronized(frameLock) {
                if (readerClosed || finished) return
                val image = try {
                    reader.acquireLatestImage()
                } catch (e: IllegalStateException) {
                    AppLog.w("music measure acquire failed: ${e.message}")
                    null
                } ?: return
                try {
                    val started = System.nanoTime()
                    val plane = image.planes[0]
                    check(plane.pixelStride == 4) { "pixelStride ${plane.pixelStride}" }
                    val frame = RgbaFrame(image.width, image.height, plane.rowStride, plane.buffer, image.timestamp)
                    val actions = session.onFrame(frame)
                    handle(actions, frame)
                    val sample = actions.filterIsInstance<MeasureAction.Sample>().firstOrNull()
                    val spent = System.nanoTime() - started
                    record(frame.timestampNanos, spent)
                    if (sample != null) {
                        recorder.frameRow(frameIndex, sample.sample, started, spent, session.phase)
                        keepProfile(sample.sample)
                    }
                    frameIndex++
                } catch (e: Exception) {
                    AppLog.e("music measure frame failed", e)
                    handle(session.stop(MeasureStopReason.ERROR), frame = null)
                } finally {
                    image.close()
                }
            }
        }

        private fun tick() {
            if (finished) return
            handle(session.onTick(), frame = null)
            if (!finished) {
                if (System.currentTimeMillis() - lastReadingAt >= READING_EVERY_MS) takeReading()
                handler.postDelayed(::tick, TICK_MS)
            }
        }

        private var lastReadingAt = 0L

        private fun takeReading() {
            lastReadingAt = System.currentTimeMillis()
            val hz = readings.refreshRateHz()
            val temp = readings.temperatureC()
            refresh += hz
            temperature += temp
            recorder.reading(System.nanoTime(), hz, temp)
        }

        /** Làm các việc [MeasureSession] trả về. [frame] là khung vừa xử lý (còn mở), hoặc `null` khi không có khung. */
        private fun handle(actions: List<MeasureAction>, frame: RgbaFrame?) {
            for (action in actions) {
                when (action) {
                    is MeasureAction.LanesFound -> {
                        val g = LaneGeometry(action.layout, frameWidth, frameHeight)
                        geometry = g
                        if (frame != null) recorder.lanesFound(g, frame)
                        recorder.event(System.nanoTime(), "lanes ${action.layout.xs} y=${action.layout.y}")
                        AppLog.i("music measure lanes=${action.layout.xs} y=${action.layout.y}")
                    }
                    is MeasureAction.PhaseChanged -> {
                        if (action.phase == MeasurePhase.RECORDING) recordingStartedAt = System.nanoTime()
                        recorder.event(System.nanoTime(), "phase ${action.phase}")
                        AppState.measureStatus.value = MeasureStatus.Running(startedAtMillis, action.phase)
                    }
                    is MeasureAction.Tap -> tap(action)
                    is MeasureAction.ProbeDone -> recorder.probeDone(lastProbeId, action.results)
                    is MeasureAction.Sample -> Unit // ghi sau khi đo xong thời gian xử lý, xem onImage
                    is MeasureAction.SaveColumns -> {
                        val g = geometry
                        if (frame != null && g != null) recorder.columns(frame, g, frameIndex, action.burst)
                    }
                    is MeasureAction.SaveFullFrame -> if (frame != null) recorder.fullFrame(frame, action.tag, png = false)
                    is MeasureAction.Stopped -> finish(action)
                }
            }
        }

        private var lastProbeId = 0

        /** Gửi cử chỉ chạm thử: mỗi làn một nét tại tâm chấm, bắt đầu 0 ms, dài [MeasureAction.Tap.holdMs]. */
        private fun tap(action: MeasureAction.Tap) {
            lastProbeId = action.probeId
            val layout = session.layout
            val screen = AppState.geometry
            val service = SkipTaleAccessibilityService.instance
            val sentAt = System.nanoTime()
            val dispatched = if (layout == null || screen == null || service == null || action.lanes.isEmpty()) {
                false
            } else {
                try {
                    val builder = GestureDescription.Builder()
                    for (lane in action.lanes) {
                        val p = screen.toScreen(FramePoint(layout.xs[lane], layout.y))
                        val path = Path().apply { moveTo(p.x, p.y) }
                        builder.addStroke(GestureDescription.StrokeDescription(path, 0, action.holdMs))
                    }
                    service.dispatchLaneGesture(builder.build(), handler) { completed ->
                        recorder.tapResult(action.probeId, System.nanoTime(), completed)
                        session.onTapResult(action.probeId, completed)
                    }
                } catch (e: RuntimeException) {
                    AppLog.e("music measure probe ${action.probeId} failed", e)
                    false
                }
            }
            recorder.tap(action.probeId, action.lanes, action.holdMs, sentAt, dispatched)
            if (!dispatched) session.onTapResult(action.probeId, false)
        }

        private fun record(timestampNanos: Long, spentNanos: Long) {
            if (frameIndex >= timestamps.size) {
                timestamps = timestamps.copyOf(timestamps.size * 2)
                processing = processing.copyOf(processing.size * 2)
            }
            timestamps[frameIndex] = timestampNanos
            processing[frameIndex] = spentNanos
        }

        /** Giữ độ sáng dải giữa của 60 giây ghi đầu tiên để ước tốc độ rơi lúc kết thúc. */
        private fun keepProfile(sample: FrameSample) {
            if (session.phase != MeasurePhase.RECORDING) return
            if (System.nanoTime() - recordingStartedAt > PROFILE_KEEP_MS * NS_PER_MS) return
            val lanes = session.layout?.xs?.size ?: return
            profiles += ProfileFrame(sample.timestampNanos, List(lanes) { sample.coreLuma(it) })
        }

        private fun finish(stopped: MeasureAction.Stopped) {
            if (finished) return
            finished = true
            handler.removeCallbacksAndMessages(null)
            watchers.cancel()
            reader.setOnImageAvailableListener(null, null)
            takeReading()
            val layout = session.layout
            val timing: FrameTiming? = frameTiming(timestamps.copyOf(frameIndex), processing.copyOf(frameIndex))
            val blockPx = geometry?.let { it.columnHeight / LaneGeometry.PROFILE_BLOCKS } ?: 0
            val fall = if (blockPx > 0) runCatching { estimateFallSpeed(profiles, blockPx) }.getOrNull() else null
            val summary = MeasureSummary(
                startedAtMillis = startedAtMillis,
                stopReason = stopped.reason,
                lanes = layout,
                timing = timing,
                refreshHz = pickStartMiddleEnd(refresh),
                temperatureC = listOf(temperature.firstOrNull(), temperature.lastOrNull()),
                fallSpeedPxPerMs = fall,
                probes = session.probes.toList(),
                touchPattern = null,
            )
            recorder.event(System.nanoTime(), "stop ${stopped.reason}${stopped.miss?.let { " $it" } ?: ""}")
            AppLog.i("music measure stop reason=${stopped.reason} miss=${stopped.miss} frames=$frameIndex fps=${timing?.fps}")
            // Trả màn ảo về AutoSkip trên main thread, rồi mới đóng bộ nhận khung và ghi tổng kết trên luồng đo.
            mainHandler.post {
                if (!readerClosedOnMain()) capture.redirectFrames(null)
                handler.post {
                    closeReader()
                    recorder.finish(summary, extraSummary(stopped, layout))
                    mainHandler.post {
                        AppState.measureStatus.value = MeasureStatus.Finished(summary)
                        onRunFinished(this)
                    }
                    thread.quitSafely()
                }
            }
        }

        private fun readerClosedOnMain(): Boolean = synchronized(frameLock) { readerClosed }

        private fun closeReader() {
            synchronized(frameLock) {
                if (readerClosed) return
                readerClosed = true
                reader.setOnImageAvailableListener(null, null)
                reader.close()
            }
        }

        private fun extraSummary(stopped: MeasureAction.Stopped, layout: LaneLayout?): Map<String, String> = mapOf(
            "stop.miss" to (stopped.miss?.name ?: ""),
            "frame.size" to "${frameWidth}x$frameHeight",
            "lanes.spacing" to (layout?.spacing?.let { String.format(Locale.ROOT, "%.2f", it) } ?: ""),
            "profile.frames.for.speed" to profiles.size.toString(),
            "app.versionName" to BuildConfig.VERSION_NAME,
        )

        private companion object {
            const val MAX_IMAGES = 3
            const val TICK_MS = 500L
            const val READING_EVERY_MS = 10_000L
            const val PROFILE_KEEP_MS = 60_000L
            const val INITIAL_FRAMES = 4096
            const val NS_PER_MS = 1_000_000L
        }
    }

    /** Thư mục cho lần đo mới; xóa các lần đo cũ (chỉ giữ lần gần nhất). */
    private fun newRunDir(context: Context): File {
        val root = MeasureFiles.root(context)
        root.listFiles()?.forEach { it.deleteRecursively() }
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).format(LocalDateTime.now())
        return File(root, stamp)
    }

    /** Lần đọc đầu, lần đọc ở giữa danh sách và lần đọc cuối. */
    internal fun <T> pickStartMiddleEnd(values: List<T?>): List<T?> =
        if (values.isEmpty()) listOf(null, null, null) else listOf(values.first(), values[values.size / 2], values.last())
}
