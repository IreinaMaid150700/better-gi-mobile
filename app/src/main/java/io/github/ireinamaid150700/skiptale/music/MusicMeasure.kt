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
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.MainThread
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.BuildConfig
import io.github.ireinamaid150700.skiptale.R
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
import io.github.ireinamaid150700.skiptale.core.music.ProbeSkipReason
import io.github.ireinamaid150700.skiptale.core.music.ProfileFrame
import io.github.ireinamaid150700.skiptale.core.music.RgbaFrame
import io.github.ireinamaid150700.skiptale.core.music.distinctFrameTiming
import io.github.ireinamaid150700.skiptale.core.music.estimateFallSpeed
import io.github.ireinamaid150700.skiptale.core.music.frameTiming
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Nối công cụ Đo 千音雅集 (PR A, issue #14) với nút nổi, phần chụp và phần chạm. Logic nằm ở [MeasureSession] trong
 * `core`; ở đây chỉ có vòng đời và việc của Android.
 *
 * Khi chủ chạm nút nổi lúc công cụ đang bật: nếu chưa chia sẻ màn hình thì mở SkipTale để xin quyền; nếu đang đo thì
 * dừng; còn lại thì bắt đầu một lần đo. Chạm dồn ngay sau khi bắt đầu hoặc dừng, và chạm lúc đang dừng, bị bỏ qua (xem
 * [MeasureTapGate]); nút đổi sang "đang dừng" ([MeasureStatus.Stopping]) ngay lúc có lệnh dừng. Mỗi lần đo có luồng
 * riêng, bộ nhận khung riêng (màn ảo của phần chụp được chuyển sang bộ này trong lúc đo, xem
 * [ScreenCaptureService.redirectFrames]) và thư mục log riêng ([MeasureFiles]).
 */
object MusicMeasure {

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Lần đo đang chạy hoặc đang dừng; chỉ đọc và gán trên main thread. */
    private var current: MeasureRun? = null

    /** Chỉ dùng trên main thread. */
    private val tapGate = MeasureTapGate()

    /** Nút nổi được chạm trong lúc công cụ Đo đang bật. */
    @MainThread
    fun onBubbleClick(context: Context) {
        val run = current
        val state = when {
            run == null -> MeasureTapGate.Run.NONE
            run.stopping -> MeasureTapGate.Run.STOPPING
            else -> MeasureTapGate.Run.RUNNING
        }
        when (tapGate.onTap(SystemClock.uptimeMillis(), state)) {
            MeasureTapGate.Action.IGNORE -> AppLog.i("music measure bubble tap ignored run=$state")
            MeasureTapGate.Action.STOP -> run?.requestStop(MeasureStopReason.USER)
            MeasureTapGate.Action.START -> start(context)
        }
    }

    @MainThread
    private fun start(context: Context) {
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
        tapGate.onRunFinished(SystemClock.uptimeMillis())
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
        private val watchers = CoroutineScope(Dispatchers.Main)

        /** Đã có lệnh dừng; đặt từ bất kỳ luồng nào, không bao giờ trở lại `false`. */
        @Volatile
        var stopping = false
            private set

        // Chỉ dùng trên luồng đo.
        /** Tạo trên luồng đo sau khi đã chuyển màn ảo; `null` trước đó, hoặc khi không tạo được thư mục log. */
        private var recorder: MeasureRecorder? = null
        private var geometry: LaneGeometry? = null
        private var frameIndex = 0
        private var timestamps = LongArray(INITIAL_FRAMES)
        private var processing = LongArray(INITIAL_FRAMES)
        private val profiles = ArrayList<ProfileFrame>()
        private var recordingStartedAt = 0L
        private val refresh = ArrayList<Float?>()
        private val temperature = ArrayList<Float?>()
        private var finished = false

        /**
         * Chuyển màn ảo sang bộ nhận khung của lần đo, rồi mới (trên luồng đo) dọn log cũ ([MeasureFiles.newRunDir]) và
         * tạo bộ ghi, để lần chuyển thất bại không đụng tới log cũ và không bỏ lại luồng ghi nào.
         */
        fun start() {
            reader.setOnImageAvailableListener({ onImage() }, handler)
            if (!capture.redirectFrames(reader.surface)) {
                reader.close()
                thread.quitSafely()
                throw IllegalStateException("capture has no virtual display")
            }
            AppState.measureStatus.value = MeasureStatus.Running(startedAtMillis, MeasurePhase.FINDING_LANES)
            AppLog.i("music measure start frame=${frameWidth}x$frameHeight")
            handler.post {
                val created = try {
                    MeasureRecorder(MeasureFiles.newRunDir(MeasureFiles.root(context)), frameWidth, frameHeight, session.columnPlan)
                } catch (e: Exception) {
                    AppLog.e("music measure cannot create its log", e)
                    null
                }
                session.start()
                recorder = created
                if (created == null) {
                    handle(session.stop(MeasureStopReason.ERROR), frame = null)
                } else {
                    created.event(System.nanoTime(), "start")
                    takeReading()
                }
            }
            handler.postDelayed(::tick, TICK_MS)
            watchStops()
        }

        /** Dừng từ bất kỳ luồng nào: nút đổi sang "đang dừng" ngay, còn việc dừng chạy trên luồng đo. */
        fun requestStop(reason: MeasureStopReason) {
            markStopping()
            handler.post { handle(session.stop(reason), frame = null) }
        }

        private fun markStopping() {
            stopping = true
            AppState.measureStatus.value = MeasureStatus.Stopping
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
                val recorder = recorder
                if (recorder == null) { // khung tới trước khi bộ ghi sẵn sàng: bỏ
                    image.close()
                    return
                }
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
            recorder?.reading(System.nanoTime(), hz, temp)
        }

        /** Làm các việc [MeasureSession] trả về. [frame] là khung vừa xử lý (còn mở), hoặc `null` khi không có khung. */
        private fun handle(actions: List<MeasureAction>, frame: RgbaFrame?) {
            val recorder = recorder
            for (action in actions) {
                if (recorder == null && action !is MeasureAction.Stopped) continue
                when (action) {
                    is MeasureAction.LanesFound -> {
                        val g = LaneGeometry(action.layout, frameWidth, frameHeight)
                        geometry = g
                        if (frame != null) recorder?.lanesFound(g, frame)
                        recorder?.event(System.nanoTime(), "lanes ${action.layout.xs} y=${action.layout.y}")
                        AppLog.i("music measure lanes=${action.layout.xs} y=${action.layout.y}")
                    }
                    is MeasureAction.PhaseChanged -> {
                        if (action.phase == MeasurePhase.RECORDING) recordingStartedAt = System.nanoTime()
                        recorder?.event(System.nanoTime(), "phase ${action.phase}")
                        // Lệnh dừng có thể tới giữa lúc đang xử lý khung: không đổi nút từ "đang dừng" về "đang đo".
                        AppState.measureStatus.update {
                            if (it is MeasureStatus.Stopping) it else MeasureStatus.Running(startedAtMillis, action.phase)
                        }
                    }
                    is MeasureAction.Tap -> tap(action)
                    is MeasureAction.ProbeDone -> {
                        recorder?.probeDone(lastProbeId, action.results)
                        action.results.firstNotNullOfOrNull { it.abortedBy }?.let {
                            recorder?.event(System.nanoTime(), "probe $lastProbeId aborted ${it.name}")
                        }
                    }
                    is MeasureAction.BaselineChecked -> recorder?.event(
                        System.nanoTime(),
                        String.format(Locale.ROOT, "baseline max_delta=%.1f moving=%b", action.maxDelta, action.moving),
                    )
                    is MeasureAction.ProbesSkipped -> {
                        val why = when (action.reason) {
                            ProbeSkipReason.NOTES_FALLING -> "notes falling in the columns"
                            ProbeSkipReason.COLUMNS_CHANGED -> "upper columns differ from the baseline, no falling note seen"
                            ProbeSkipReason.NEVER_STILL -> "columns never still long enough before probing time ran out"
                            ProbeSkipReason.NO_TIME_LEFT -> "columns still too late for a probe"
                            ProbeSkipReason.NOT_COUNTDOWN -> "combo did not read 0, not the countdown"
                        }
                        recorder?.event(System.nanoTime(), "probes skipped ${action.reason.name}: $why")
                        AppLog.i("music measure probes skipped ${action.reason.name}: $why")
                    }
                    is MeasureAction.ProbingEnded -> {
                        val end = action.end
                        recorder?.event(System.nanoTime(), "probes ended ${end.label} sent ${end.sent}/${end.planned}")
                        AppLog.i("music measure probes ended ${end.label} sent ${end.sent}/${end.planned}")
                    }
                    is MeasureAction.Sample -> Unit // ghi sau khi đo xong thời gian xử lý, xem onImage
                    is MeasureAction.OfferColumns -> {
                        val g = geometry
                        if (frame != null && g != null) recorder?.columns(frame, g, frameIndex, action.window, action.offsetMs, action.burst)
                    }
                    is MeasureAction.SaveFullFrame -> if (frame != null) recorder?.fullFrame(frame, action.tag, png = false)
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
                        recorder?.tapResult(action.probeId, System.nanoTime(), completed)
                        session.onTapResult(action.probeId, completed)
                    }
                } catch (e: RuntimeException) {
                    AppLog.e("music measure probe ${action.probeId} failed", e)
                    false
                }
            }
            recorder?.tap(action.probeId, action.lanes, action.holdMs, sentAt, dispatched)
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

        /**
         * Kết thúc trên luồng đo. Màn ảo luôn được trả về AutoSkip và bộ nhận khung luôn được đóng (trong `finally`), kể
         * cả khi tính tổng kết ném lỗi.
         */
        private fun finish(stopped: MeasureAction.Stopped) {
            if (finished) return
            finished = true
            markStopping()
            var summary: MeasureSummary? = null
            try {
                handler.removeCallbacksAndMessages(null)
                watchers.cancel()
                takeReading()
                summary = buildSummary(stopped)
                AppLog.i("music measure stop reason=${stopped.reason} miss=${stopped.miss} frames=$frameIndex fps=${summary.timing?.fps}")
            } catch (e: Exception) {
                AppLog.e("music measure summary failed", e)
                runCatching { recorder?.event(System.nanoTime(), "summary failed ${e.javaClass.simpleName}") }
            } finally {
                runCatching { recorder?.event(System.nanoTime(), "stop ${stopped.reason}${stopped.miss?.let { " $it" } ?: ""}") }
                release(summary ?: bareSummary(stopped), stopped)
            }
        }

        private fun buildSummary(stopped: MeasureAction.Stopped): MeasureSummary {
            val timing: FrameTiming? = runCatching {
                frameTiming(timestamps.copyOf(frameIndex), processing.copyOf(frameIndex))
            }.onFailure { AppLog.e("music measure frame timing failed", it) }.getOrNull()
            val blockPx = geometry?.let { it.columnHeight.toDouble() / LaneGeometry.PROFILE_BLOCKS } ?: 0.0
            val fall = if (blockPx > 0.0) {
                runCatching { estimateFallSpeed(profiles, blockPx) }
                    .onFailure { AppLog.e("music measure fall speed failed", it) }.getOrNull()
            } else {
                null
            }
            val distinct = runCatching { distinctFrameTiming(profiles) }
                .onFailure { AppLog.e("music measure distinct frame timing failed", it) }.getOrNull()
            return bareSummary(stopped).copy(
                timing = timing,
                refreshHz = pickStartMiddleEnd(refresh),
                temperatureC = listOf(temperature.firstOrNull(), temperature.lastOrNull()),
                fallSpeedPxPerMs = fall,
                distinctTiming = distinct,
            )
        }

        /** Tổng kết chỉ có những gì chắc chắn có, dùng khi tính tổng kết đầy đủ bị lỗi. */
        private fun bareSummary(stopped: MeasureAction.Stopped) = MeasureSummary(
            startedAtMillis = startedAtMillis,
            stopReason = stopped.reason,
            lanes = session.layout,
            timing = null,
            refreshHz = emptyList(),
            temperatureC = emptyList(),
            fallSpeedPxPerMs = null,
            probes = session.probes.toList(),
            touchPattern = null,
            probingEnd = session.probingEnd,
        )

        /**
         * Trả màn ảo về AutoSkip trên main thread, rồi mới đóng bộ nhận khung và ghi tổng kết trên luồng đo. Lỗi ở bước
         * nào cũng không chặn các bước sau.
         */
        private fun release(summary: MeasureSummary, stopped: MeasureAction.Stopped) {
            runCatching { reader.setOnImageAvailableListener(null, null) }
            mainHandler.post {
                try {
                    if (!readerClosedOnMain()) capture.redirectFrames(null)
                } catch (e: Exception) {
                    AppLog.e("music measure cannot give the screen back", e)
                } finally {
                    handler.post {
                        try {
                            closeReader()
                            recorder?.finish(summary, extraSummary(stopped, summary.lanes))
                        } catch (e: Exception) {
                            AppLog.e("music measure finish failed", e)
                        } finally {
                            mainHandler.post {
                                AppState.measureStatus.value = MeasureStatus.Finished(summary)
                                if (stopped.reason == MeasureStopReason.NO_LANES) {
                                    Toast.makeText(context, R.string.measure_stop_no_lanes, Toast.LENGTH_LONG).show()
                                }
                                onRunFinished(this)
                            }
                            thread.quitSafely()
                        }
                    }
                }
            }
        }

        private fun readerClosedOnMain(): Boolean = synchronized(frameLock) { readerClosed }

        private fun closeReader() {
            synchronized(frameLock) {
                if (readerClosed) return
                readerClosed = true
                runCatching { reader.setOnImageAvailableListener(null, null) }
                reader.close()
            }
        }

        private fun extraSummary(stopped: MeasureAction.Stopped, layout: LaneLayout?): Map<String, String> = mapOf(
            "stop.miss" to (stopped.miss?.name ?: ""),
            "probes.skipped" to (session.probesSkipped != null).toString(),
            "probes.skipped.reason" to (session.probesSkipped?.name ?: ""),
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

    /** Lần đọc đầu, lần đọc ở giữa danh sách và lần đọc cuối. */
    internal fun <T> pickStartMiddleEnd(values: List<T?>): List<T?> =
        if (values.isEmpty()) listOf(null, null, null) else listOf(values.first(), values[values.size / 2], values.last())
}
