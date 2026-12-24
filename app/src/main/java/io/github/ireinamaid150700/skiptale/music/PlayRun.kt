package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.annotation.MainThread
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.BuildConfig
import io.github.ireinamaid150700.skiptale.capture.ScreenCaptureService
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import io.github.ireinamaid150700.skiptale.core.geometry.ScreenBox
import io.github.ireinamaid150700.skiptale.core.music.ComboReader
import io.github.ireinamaid150700.skiptale.core.music.ComboReading
import io.github.ireinamaid150700.skiptale.core.music.FrameSampler
import io.github.ireinamaid150700.skiptale.core.music.LaneGeometry
import io.github.ireinamaid150700.skiptale.core.music.LaneLayout
import io.github.ireinamaid150700.skiptale.core.music.LaneSearch
import io.github.ireinamaid150700.skiptale.core.music.MissSignal
import io.github.ireinamaid150700.skiptale.core.music.MissSignals
import io.github.ireinamaid150700.skiptale.core.music.RgbaFrame
import io.github.ireinamaid150700.skiptale.core.music.findLanes
import io.github.ireinamaid150700.skiptale.core.music.play.AttributedMiss
import io.github.ireinamaid150700.skiptale.core.music.play.BreakDecision
import io.github.ireinamaid150700.skiptale.core.music.play.FallSpeed
import io.github.ireinamaid150700.skiptale.core.music.play.MissAttribution
import io.github.ireinamaid150700.skiptale.core.music.play.MissCause
import io.github.ireinamaid150700.skiptale.core.music.play.NoteEngine
import io.github.ireinamaid150700.skiptale.core.music.play.NoteRow
import io.github.ireinamaid150700.skiptale.core.music.play.PlayCriteria
import io.github.ireinamaid150700.skiptale.core.music.play.PlayStats
import io.github.ireinamaid150700.skiptale.core.music.play.SessionStopReason
import io.github.ireinamaid150700.skiptale.core.music.play.SongEndTracker
import io.github.ireinamaid150700.skiptale.core.music.play.TouchPlayer
import io.github.ireinamaid150700.skiptale.core.music.play.BreakCheck
import io.github.ireinamaid150700.skiptale.core.music.play.checkBreaks
import io.github.ireinamaid150700.skiptale.core.music.play.levelLabel
import io.github.ireinamaid150700.skiptale.core.music.play.visibleLanes
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.ControllerTimer
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.input.AccessibilityLaneDispatcher
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.touchtest.TouchTestRun
import java.time.Instant
import java.util.Locale
import kotlin.math.abs

/** Cấu hình của một lần chơi, chốt lúc bắt đầu. [offsetMs] đọc lại ở mỗi khung (chế độ 千音雅集 đổi được giữa chừng). */
internal class PlaySetup(
    val testTool: Boolean,
    val breakTest: Boolean,
    val startOffsetMs: Int,
    val offsetMs: () -> Int,
)

/** Kết quả một lần chơi đã kết thúc, báo cho [MusicPlay] trên main thread. */
internal class PlayOutcome(
    val setup: PlaySetup?,
    val reason: SessionStopReason?,
    val complete: Boolean,
    val presses: Int,
    val appMisses: Int,
)

/**
 * Một lần tự chơi 千音雅集 (#16), từ lúc tìm 6 cột tới lúc kết thúc. Logic phiên (khi nào bắt đầu, tạm dừng, chơi tiếp,
 * dừng) nằm ở `PlaySession` trong `core` và do [MusicPlay] gọi trên main thread. Ở đây chỉ có luồng, khung và cử chỉ.
 *
 * Luồng:
 * - Luồng khung `music-play`: nhận khung từ màn ảo của phần chụp (chuyển sang bộ nhận khung riêng trong suốt lần chơi, xem
 *   [ScreenCaptureService.redirectFrames]). Ở đây tìm cột, chạy [NoteEngine], đọc combo và vòng đỏ ([MissSignals]), và gom
 *   số đo ([PlayStats], [SongEndTracker]). Trạng thái của luồng này chỉ đọc ghi trên chính nó.
 * - Luồng chạm `music-touch` (ưu tiên hiển thị): mỗi đoạn chơi có một [TouchPlayer], gửi cử chỉ qua Trợ năng đúng giờ.
 *   Luồng khung chuyển kết quả từng khung sang bằng `post`, theo thứ tự. [MissAttribution] cũng chỉ dùng trên luồng này.
 *
 * Tạm dừng thì luồng khung ngừng chạy engine trước, rồi mới bảo luồng chạm dừng đoạn. Vì hai việc này đi theo thứ tự trên
 * hàng đợi, không có lệnh chạm nào của khung cũ đến sau lúc dừng. Chơi tiếp thì tạo engine và [TouchPlayer] mới với cột vừa
 * tìm lại.
 *
 * Kết thúc thì ngừng chạm ngay. Nếu chủ chạm dừng, chờ một khung để lưu khung màn kết quả (đã che UID). Sau đó ghi log,
 * trả màn ảo về AutoSkip trên main thread, đóng bộ nhận khung và dừng hai luồng.
 */
internal class PlayRun(
    private val context: Context,
    private val capture: ScreenCaptureService,
    private val frameWidth: Int,
    private val frameHeight: Int,
    private val onLanes: (PlayRun, Boolean) -> Unit,
    private val onGestureCancelled: (PlayRun) -> Unit,
    private val onFinished: (PlayRun, PlayOutcome) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val frameThread = HandlerThread("music-play").apply { start() }
    private val frameHandler = Handler(frameThread.looper)
    private val touchThread = HandlerThread("music-touch", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val touchHandler = Handler(touchThread.looper)
    private val reader = ImageReader.newInstance(frameWidth, frameHeight, PixelFormat.RGBA_8888, MAX_IMAGES)
    private val frameLock = Any()
    private var readerClosed = false

    /**
     * Khung đang chơi gần nhất, giữ mở (không trả cho bộ nhận khung) để làm khung màn kết quả khi không có khung mới sau
     * lần chạm dừng (màn kết quả đứng yên thì màn ảo không gửi khung). Chỉ dùng dưới [frameLock].
     */
    private var heldImage: Image? = null

    /** Đã bắt đầu chơi (có thư mục log); chỉ ghi trên main thread. */
    var started = false
        private set

    /** Đã có lệnh kết thúc; chỉ ghi trên main thread. */
    var ending = false
        private set

    private enum class Mode { IDLE, SEARCHING, PLAYING, PAUSED, AWAIT_RESULT_FRAME, DONE }

    // ---- Chỉ dùng trên luồng khung.
    private var mode = Mode.IDLE
    private var searchDeadline = 0L
    private var searchForResume = false
    private var foundLayout: LaneLayout? = null
    private var setup: PlaySetup? = null
    private var recorder: PlayRecorder? = null
    private var sampler: FrameSampler? = null
    private var engine: NoteEngine? = null
    private var laneCount = 0
    private var segment = 0
    private var frameIndex = 0
    private var notesSeen = 0
    private var clockShift: Long? = null
    private val stats = PlayStats()
    private val songEnd = SongEndTracker()
    private val comboReader = ComboReader()
    private val missSignals = MissSignals()
    private val breakDecisions = ArrayList<Pair<Int, BreakDecision>>()
    private var lastSpeed: FallSpeed? = null
    private var anomalies = 0
    private var stopReason: SessionStopReason? = null
    private var resultFrameName: String? = null
    private var playStartedNanos = 0L

    // ---- Chỉ dùng trên luồng chạm.
    private val misses = MissAttribution()
    private var player: TouchPlayer? = null
    private var playerSegment = 0
    private val finishedPlayers = ArrayList<Pair<Int, TouchPlayer>>()
    private var pressesBefore = 0
    private val attributed = ArrayList<AttributedMiss>()

    /** Tín hiệu trượt theo đoạn chơi, để đối với các lần ngắt thử lúc kết thúc. */
    private val signalsBySegment = HashMap<Int, MutableList<MissSignal>>()
    private var gesturesCancelled = 0
    private var gesturesRejected = 0
    private var resets = 0
    private val ruleCounts = HashMap<String, Int>()
    private val dueRunnable = Runnable { runDue() }

    /** Làn của đoạn đang chơi có điểm chạm nằm trong nút nổi; đọc ghi trên luồng chạm. */
    private var lanePoints: List<LanePoint> = emptyList()

    /** Chuyển màn ảo sang bộ nhận khung của lần chơi. Ném lỗi khi phần chụp không có màn ảo. */
    @MainThread
    fun open() {
        reader.setOnImageAvailableListener({ onImage() }, frameHandler)
        if (!capture.redirectFrames(reader.surface)) {
            closeReader()
            quitThreads()
            throw IllegalStateException("capture has no virtual display")
        }
        AppLog.i("music play open frame=${frameWidth}x$frameHeight")
    }

    /** Tìm 6 cột trên các khung tới, trong tối đa [SEARCH_MS]; kết quả báo qua [onLanes] trên main thread. */
    @MainThread
    fun search(resume: Boolean) {
        frameHandler.post {
            if (mode == Mode.DONE || mode == Mode.AWAIT_RESULT_FRAME) return@post
            searchForResume = resume
            searchDeadline = System.nanoTime() + SEARCH_MS * NS_PER_MS
            mode = Mode.SEARCHING
            recorder?.event(System.nanoTime(), "search lanes resume=$resume")
        }
        frameHandler.postDelayed({
            if (mode == Mode.SEARCHING && System.nanoTime() >= searchDeadline) laneResult(null, "no frame with lanes in $SEARCH_MS ms")
        }, SEARCH_MS + SEARCH_GRACE_MS)
    }

    /** Bắt đầu chơi với cột vừa tìm thấy. */
    @MainThread
    fun start(setup: PlaySetup) {
        started = true
        frameHandler.post {
            this.setup = setup
            recorder = try {
                PlayRecorder(PlayFiles.newRunDir(PlayFiles.root(context), setup.startOffsetMs, setup.breakTest))
            } catch (e: Exception) {
                AppLog.e("music play cannot create its log", e)
                null
            }
            playStartedNanos = System.nanoTime()
            recorder?.event(
                playStartedNanos,
                "start level=${levelLabel(setup.startOffsetMs)} test_tool=${setup.testTool} break_test=${setup.breakTest}",
            )
            beginSegment()
        }
    }

    /** Chơi tiếp sau tạm dừng, với cột vừa tìm lại. */
    @MainThread
    fun resume() {
        frameHandler.post {
            recorder?.event(System.nanoTime(), "resume")
            beginSegment()
        }
    }

    /** Tạm dừng: ngừng chạy engine, nhả mọi làn. [foregroundPackage] là gói đang ở phía trước, để ghi log. */
    @MainThread
    fun pause(foregroundPackage: String?) {
        frameHandler.post {
            if (mode != Mode.PLAYING) return@post
            mode = Mode.PAUSED
            engine = null
            stats.onGap()
            songEnd.onGap()
            recorder?.event(System.nanoTime(), "pause foreground=${foregroundPackage ?: ""}")
            touchHandler.post { endSegment() }
        }
    }

    /**
     * Kết thúc lần chơi vì [reason]. Ngừng chạm ngay. [reason] là [SessionStopReason.USER] thì lưu khung kế tiếp làm khung
     * màn kết quả trước khi ghi log. Gọi được cả khi chưa bắt đầu chơi (tìm cột không thấy, mất quyền lúc đang tìm).
     */
    @MainThread
    fun stop(reason: SessionStopReason?) {
        if (ending) return
        ending = true
        frameHandler.post {
            if (mode == Mode.DONE) return@post
            stopReason = reason
            engine = null
            touchHandler.post { endSegment() }
            val s = setup
            if (reason == SessionStopReason.USER && s != null && recorder != null && !readerClosedNow()) {
                resultFrameName = PlayFiles.resultFrameName(s.startOffsetMs)
                mode = Mode.AWAIT_RESULT_FRAME
                frameHandler.postDelayed({ if (mode == Mode.AWAIT_RESULT_FRAME) saveHeldAsResult() }, RESULT_FRAME_WAIT_MS)
            } else {
                finish(null)
            }
        }
    }

    /** Phần chụp sắp dừng (main thread): trả màn ảo và đóng bộ nhận khung ngay, trước khi màn ảo bị hủy. */
    @MainThread
    fun onCaptureStopping() {
        runCatching { capture.redirectFrames(null) }
        closeReader()
    }

    /** Ghi một dòng vào `events.log` của lần chơi (nếu đã bắt đầu). */
    fun logEvent(text: String) {
        frameHandler.post { recorder?.event(System.nanoTime(), text) }
    }

    /** Vị trí nút nổi đổi: tính lại các làn không được chạm. */
    fun onBubbleMoved(bubble: ScreenBox?) {
        touchHandler.post { player?.blockedLanes = blockedLanes(lanePoints, bubble) }
    }

    // ---------------------------------------------------------------- luồng khung

    private fun onImage() {
        synchronized(frameLock) {
            if (readerClosed) return
            val image = try {
                reader.acquireLatestImage()
            } catch (e: IllegalStateException) {
                AppLog.w("music play acquire failed: ${e.message}")
                null
            } ?: return
            var keep = false
            try {
                if (mode == Mode.IDLE || mode == Mode.PAUSED || mode == Mode.DONE) return
                val received = System.nanoTime()
                val shift = clockShift ?: clockShiftFor(image.timestamp, received).also {
                    clockShift = it
                    if (it != 0L) AppLog.w("music play frame clock differs by $it ns, shifting frame timestamps")
                }
                val frame = frameOf(image, shift)
                when (mode) {
                    Mode.SEARCHING -> searchFrame(frame)
                    Mode.PLAYING -> {
                        playFrame(frame, received)
                        keep = true
                    }
                    Mode.AWAIT_RESULT_FRAME -> {
                        resultFrameName?.let { recorder?.resultFrame(frame, it) }
                        finish(null)
                    }
                    else -> Unit
                }
            } catch (e: Exception) {
                AppLog.e("music play frame failed", e)
                recorder?.event(System.nanoTime(), "frame failed ${e.javaClass.simpleName}: ${e.message}")
            } finally {
                if (keep) {
                    heldImage?.close()
                    heldImage = image
                } else {
                    image.close()
                }
            }
        }
    }

    private fun frameOf(image: Image, shift: Long): RgbaFrame {
        val plane = image.planes[0]
        check(plane.pixelStride == 4) { "pixelStride ${plane.pixelStride}" }
        return RgbaFrame(image.width, image.height, plane.rowStride, plane.buffer, image.timestamp + shift)
    }

    /** Không có khung mới sau lần chạm dừng: lưu khung đang chơi gần nhất làm khung màn kết quả. */
    private fun saveHeldAsResult() {
        synchronized(frameLock) {
            val image = heldImage
            val name = resultFrameName
            if (!readerClosed && image != null && name != null) {
                try {
                    recorder?.resultFrame(frameOf(image, clockShift ?: 0L), name)
                    recorder?.event(System.nanoTime(), "result frame is the last playing frame, no new frame after the stop tap")
                } catch (e: Exception) {
                    AppLog.e("music play cannot save the result frame", e)
                }
            }
        }
        finish(null)
    }

    private fun searchFrame(frame: RgbaFrame) {
        when (val found = findLanes(frame)) {
            is LaneSearch.Found -> laneResult(found.layout, null)
            is LaneSearch.NotFound -> if (System.nanoTime() >= searchDeadline) laneResult(null, found.miss.name)
        }
    }

    private fun laneResult(layout: LaneLayout?, miss: String?) {
        mode = if (searchForResume) Mode.PAUSED else Mode.IDLE
        foundLayout = layout
        val text = if (layout != null) "lanes ${layout.xs} y=${layout.y}" else "lanes not found $miss"
        recorder?.event(System.nanoTime(), text)
        AppLog.i("music play $text resume=$searchForResume")
        mainHandler.post { onLanes(this, layout != null) }
    }

    /** Đoạn chơi mới với cột vừa tìm: engine mới trên luồng khung, [TouchPlayer] mới trên luồng chạm. */
    private fun beginSegment() {
        val layout = foundLayout ?: run {
            AppLog.w("music play segment without lanes")
            return
        }
        val s = setup ?: return
        val screen = AppState.geometry ?: run {
            AppLog.w("music play: no capture geometry")
            return
        }
        val geometry = LaneGeometry(layout, frameWidth, frameHeight)
        segment++
        laneCount = layout.xs.size
        sampler = FrameSampler(geometry)
        engine = NoteEngine(geometry, breakTest = s.breakTest)
        lastSpeed = null
        val points = layout.xs.map { x -> screen.toScreen(FramePoint(x, layout.y)).let { LanePoint(it.x, it.y) } }
        val seg = segment
        recorder?.event(System.nanoTime(), "segment $seg lanes ${layout.xs} y=${layout.y} points=${points.joinToString("|") { "${it.x.toInt()}:${it.y.toInt()}" }}")
        touchHandler.post { startPlayer(seg, points) }
        mode = Mode.PLAYING
    }

    private fun playFrame(frame: RgbaFrame, received: Long) {
        val engine = engine ?: return
        val sampler = sampler ?: return
        val started = System.nanoTime()
        val sample = sampler.sample(frame)
        val out = engine.onFrame(sample, setup?.offsetMs?.invoke() ?: 0)
        if (out.notes.isNotEmpty() || out.touches.isNotEmpty() || out.cancel.isNotEmpty()) {
            touchHandler.post {
                player?.onFrame(out)
                reschedule()
            }
        }
        val spent = System.nanoTime() - started
        val ts = frame.timestampNanos
        stats.onCapture(ts, spent, out.duplicate, out.notesInZone)
        out.notes.forEach(stats::onNote)
        notesSeen += out.notes.size
        var combo: ComboReading? = null
        if (!out.duplicate) {
            songEnd.onFrame(ts, visibleLanes(sample, laneCount), notesSeen)
            combo = comboReader.read(frame)
            val signals = missSignals.onFrame(ts, combo, sample.ringOuter, sample.ringInner)
            if (signals.isNotEmpty()) {
                val seg = segment
                touchHandler.post { signals.forEach { attribute(seg, it, ts) } }
            }
        }
        out.breaks.forEach { breakDecisions += segment to it }
        val rec = recorder
        if (rec != null) {
            out.anomalies.forEach {
                anomalies++
                rec.event(ts, "anomaly $it")
            }
            val speed = out.speed
            if (speed != null && (speed.source != lastSpeed?.source || speed.warn != lastSpeed?.warn)) {
                rec.event(ts, String.format(Locale.ROOT, "speed %.4f px/ms source=%s warn=%b", speed.value, speed.source.name, speed.warn))
            }
            rec.frame(
                segment, frameIndex, ts, received, spent, out.duplicate, out.notesInZone, combo,
                out.speed?.value, out.speed?.source?.name,
            )
        }
        out.speed?.let { lastSpeed = it }
        frameIndex++
    }

    /**
     * Kết thúc trên luồng khung: ghi log trên luồng chạm (cần số liệu của luồng đó), rồi trả màn ảo và dọn dẹp. Lỗi ở bước
     * nào cũng không chặn các bước sau.
     */
    private fun finish(note: String?) {
        if (mode == Mode.DONE) return
        mode = Mode.DONE
        engine = null
        runCatching { reader.setOnImageAvailableListener(null, null) }
        val rec = recorder
        note?.let { rec?.event(System.nanoTime(), it) }
        val frameSide = runCatching { frameSummary() }.onFailure { AppLog.e("music play summary failed", it) }.getOrDefault(emptyMap())
        val s = setup
        val reason = stopReason
        val complete = songEnd.complete
        val lanesGone = songEnd.lanesGoneAtNanos
        val appMisses = missSignals.failures
        touchHandler.post {
            var presses = 0
            try {
                endSegment()
                presses = pressesBefore
                if (rec != null) {
                    val rows = finishedPlayers.flatMap { (seg, p) -> p.rows().map { seg to it } }
                    val breaks = finishedPlayers.flatMap { (seg, p) ->
                        checkBreaks(p.breakRecords(), p.rows(), signalsBySegment[seg].orEmpty()).map { seg to it }
                    }
                    val summary = frameSide + touchSummary(rows, breaks, lanesGone)
                    rec.event(System.nanoTime(), "stop ${reason?.name ?: ""} complete=$complete")
                    if (!rec.finish(rows, breaks, breakDecisions.toList(), summary)) AppLog.w("music play log not finished in time")
                }
            } catch (e: Exception) {
                AppLog.e("music play finish failed", e)
            } finally {
                mainHandler.post { release(PlayOutcome(s, reason, complete, presses, appMisses)) }
            }
        }
    }

    @MainThread
    private fun release(outcome: PlayOutcome) {
        try {
            if (!readerClosedNow()) capture.redirectFrames(null)
        } catch (e: Exception) {
            AppLog.e("music play cannot give the screen back", e)
        } finally {
            closeReader()
            quitThreads()
            AppLog.i("music play finished reason=${outcome.reason} complete=${outcome.complete} presses=${outcome.presses} misses=${outcome.appMisses}")
            onFinished(this, outcome)
        }
    }

    private fun frameSummary(): Map<String, String> {
        val s = setup
        val criteria = stats.criteria()
        val speed = lastSpeed
        val out = linkedMapOf(
            "level.ms" to (s?.startOffsetMs?.toString() ?: ""),
            "level.label" to (s?.startOffsetMs?.let(::levelLabel) ?: ""),
            "offset.end_ms" to (s?.offsetMs?.invoke()?.toString() ?: ""),
            "test_tool" to (s?.testTool?.toString() ?: ""),
            "break_test" to (s?.breakTest?.toString() ?: ""),
            "complete" to songEnd.complete.toString(),
            "song_end.lanes_gone_at_ns" to (songEnd.lanesGoneAtNanos?.toString() ?: ""),
            "song_end.complete_at_ns" to (songEnd.completedAtNanos?.toString() ?: ""),
            "stop.reason" to (stopReason?.name ?: ""),
            "duration_ms" to ((System.nanoTime() - playStartedNanos) / NS_PER_MS).toString(),
            "segments" to segment.toString(),
            "frame.size" to "${frameWidth}x$frameHeight",
            "frame.clock_shift_ns" to (clockShift ?: 0L).toString(),
            "frames.processed" to frameIndex.toString(),
            "notes.seen" to notesSeen.toString(),
            "speed.final_px_per_ms" to (speed?.let { String.format(Locale.ROOT, "%.4f", it.value) } ?: ""),
            "speed.source" to (speed?.source?.name ?: ""),
            "speed.warn" to (speed?.warn?.toString() ?: ""),
            "anomalies" to anomalies.toString(),
            "app.misses" to missSignals.failures.toString(),
            "app.combo_drops" to missSignals.comboDrops.toString(),
            "app.red_rings" to missSignals.redRings.toString(),
            "result_frame" to (resultFrameName ?: ""),
            "app.versionName" to BuildConfig.VERSION_NAME,
            "started_at" to Instant.now().minusMillis((System.nanoTime() - playStartedNanos) / NS_PER_MS).toString(),
        )
        out += criteriaSummary(criteria)
        for (outcome in breakDecisions.groupingBy { it.second.outcome }.eachCount()) {
            out["breaks.${outcome.key.name.lowercase(Locale.ROOT)}"] = outcome.value.toString()
        }
        return out
    }

    // ---------------------------------------------------------------- luồng chạm

    private fun startPlayer(seg: Int, points: List<LanePoint>) {
        endSegment()
        lateinit var created: TouchPlayer
        val dispatcher = AccessibilityLaneDispatcher(touchHandler) { id, outcome -> created.gestures.onGestureResult(id, outcome) }
        val timer = ControllerTimer { delayNanos, action ->
            touchHandler.postAtTime({ action() }, TouchTestRun.timerDeadlineUptimeMs(SystemClock.uptimeMillis(), delayNanos))
        }
        created = TouchPlayer(points, dispatcher, System::nanoTime, timer, misses) { onControllerEvent(seg, it) }
        lanePoints = points
        created.blockedLanes = blockedLanes(points, AppState.bubbleBounds.value)
        if (created.blockedLanes.isNotEmpty()) {
            recorder?.event(System.nanoTime(), "lanes under the bubble ${created.blockedLanes.sorted()}")
        }
        player = created
        playerSegment = seg
    }

    /** Dừng đoạn đang chơi (nếu có): bỏ lệnh chưa gửi, nhả mọi làn, giữ lại để lấy log lúc kết thúc. */
    private fun endSegment() {
        val p = player ?: return
        touchHandler.removeCallbacks(dueRunnable)
        p.stop()
        pressesBefore += p.pressesSent
        finishedPlayers += playerSegment to p
        player = null
    }

    private fun runDue() {
        val p = player ?: return
        val next = p.runDue(System.nanoTime())
        schedule(next)
    }

    private fun reschedule() {
        val p = player ?: return
        schedule(p.runDue(System.nanoTime()))
    }

    private fun schedule(nextNanos: Long?) {
        touchHandler.removeCallbacks(dueRunnable)
        if (nextNanos == null) return
        val delay = (nextNanos - System.nanoTime()).coerceAtLeast(0)
        touchHandler.postAtTime(dueRunnable, TouchTestRun.timerDeadlineUptimeMs(SystemClock.uptimeMillis(), delay) - 1)
    }

    private fun onControllerEvent(seg: Int, e: ControllerEvent) {
        recorder?.controller(seg, e)
        when (e) {
            is ControllerEvent.Sent -> {
                if (!e.accepted) gesturesRejected++
                if (e.accepted && seg == playerSegment) {
                    val total = pressesBefore + (player?.pressesSent ?: 0)
                    AppState.musicLastRun.value?.let { last ->
                        if (last.tappedNotes != total) AppState.musicLastRun.compareAndSet(last, last.copy(tappedNotes = total))
                    }
                }
            }
            is ControllerEvent.Result -> if (e.outcome == GestureOutcome.CANCELLED) {
                gesturesCancelled++
                mainHandler.post { onGestureCancelled(this) }
            }
            is ControllerEvent.Reset -> resets++
            else -> {
                val (kind, _, _) = PlayRecorder.describe(e)
                ruleCounts[kind] = (ruleCounts[kind] ?: 0) + 1
            }
        }
    }

    private fun attribute(seg: Int, signal: MissSignal, reportedNanos: Long) {
        val a = misses.attribute(signal.atNanos)
        attributed += a
        signalsBySegment.getOrPut(seg) { ArrayList() } += signal
        recorder?.miss(seg, signal, reportedNanos, a)
    }

    private fun touchSummary(
        rows: List<Pair<Int, NoteRow>>,
        breaks: List<Pair<Int, BreakCheck>>,
        lanesGoneAtNanos: Long?,
    ): Map<String, String> {
        val out = linkedMapOf<String, String>()
        out["notes.logged"] = rows.size.toString()
        // Hết bài phải nằm sau đuôi nốt cuối: lúc nốt cuối (kể cả đuôi) tới vạch, và làn biến mất sau đó bao lâu.
        val lastArrival = rows.maxOfOrNull { it.second.note.arrivalNanos }
        out["notes.last_arrival_ns"] = lastArrival?.toString() ?: ""
        out["song_end.after_last_note_ms"] =
            if (lastArrival != null && lanesGoneAtNanos != null) ((lanesGoneAtNanos - lastArrival) / 1_000_000).toString() else ""
        for ((kind, count) in rows.groupingBy { it.second.note.kind }.eachCount()) {
            out["notes.${kind.name.lowercase(Locale.ROOT)}"] = count.toString()
        }
        val presses = rows.mapNotNull { it.second.press }
        out["presses.sent"] = pressesBefore.toString()
        for ((fate, count) in presses.groupingBy { it.fate }.eachCount()) {
            out["presses.${fate.name.lowercase(Locale.ROOT)}"] = count.toString()
        }
        val late = presses.mapNotNull { r -> r.actualNanos?.let { (it - r.touch.atNanos) / 1_000.0 / 1_000.0 } }.sorted()
        out["schedule.press_late_p50_ms"] = rank(late, 50)
        out["schedule.press_late_p95_ms"] = rank(late, 95)
        out["schedule.press_late_max_ms"] = late.lastOrNull()?.let { fmt(it) } ?: ""
        out["notes.early_released"] = rows.count { it.second.earlyReleaseNanos != null }.toString()
        out["breaks.handed"] = breaks.size.toString()
        out["breaks.sent"] = breaks.count { it.second.breakAtNanos != null }.toString()
        out["breaks.with_red_ring_same_lane"] = breaks.count { it.second.redRingsSameLane > 0 }.toString()
        out["breaks.with_combo_drop"] = breaks.count { it.second.comboDrops > 0 }.toString()
        out["gestures.cancelled"] = gesturesCancelled.toString()
        out["gestures.rejected"] = gesturesRejected.toString()
        out["controller.resets"] = resets.toString()
        for ((kind, count) in ruleCounts) out["rules.$kind"] = count.toString()
        out["misses.signals"] = attributed.size.toString()
        out["misses.maybe_system_cancel"] = attributed.count { it.cause == MissCause.MAYBE_SYSTEM_CANCEL }.toString()
        out["misses.timing_or_reading"] = attributed.count { it.cause == MissCause.TIMING_OR_READING }.toString()
        return out
    }

    // ---------------------------------------------------------------- dọn dẹp

    private fun readerClosedNow(): Boolean = synchronized(frameLock) { readerClosed }

    private fun closeReader() {
        synchronized(frameLock) {
            if (readerClosed) return
            readerClosed = true
            runCatching { reader.setOnImageAvailableListener(null, null) }
            runCatching { heldImage?.close() }
            heldImage = null
            reader.close()
        }
    }

    private fun quitThreads() {
        frameThread.quitSafely()
        touchThread.quitSafely()
    }

    companion object {
        /** Thời gian tìm 6 cột sau một lần chạm nút nổi. */
        const val SEARCH_MS = 600L
        private const val SEARCH_GRACE_MS = 100L

        /** Chờ tối đa chừng này một khung để lưu làm khung màn kết quả. */
        const val RESULT_FRAME_WAIT_MS = 500L
        private const val MAX_IMAGES = 3
        private const val NS_PER_MS = 1_000_000L

        /** Mốc khung lệch đồng hồ `System.nanoTime` quá chừng này thì coi là khác đồng hồ và dời mốc khung. */
        private const val CLOCK_MISMATCH_NS = 1_000_000_000L

        /**
         * Độ dời cho mốc khung: 0 khi mốc khung cùng đồng hồ với `System.nanoTime` (khung tới sau lúc chụp vài chục ms).
         * Lệch hơn [CLOCK_MISMATCH_NS] thì dời mốc khung về lúc nhận, để lệnh chạm vẫn đặt đúng giờ.
         */
        internal fun clockShiftFor(frameNanos: Long, receivedNanos: Long): Long =
            if (abs(receivedNanos - frameNanos) > CLOCK_MISMATCH_NS) receivedNanos - frameNanos else 0L

        /** Làn có điểm chạm nằm trong nút nổi [bubble]. */
        internal fun blockedLanes(points: List<LanePoint>, bubble: ScreenBox?): Set<Int> =
            if (bubble == null) emptySet() else points.indices.filterTo(sortedSetOf()) { bubble.contains(points[it].x, points[it].y) }

        internal fun criteriaSummary(c: PlayCriteria): Map<String, String> = linkedMapOf(
            "criteria.notes" to c.notes.toString(),
            "criteria.sightings_p05" to (c.sightingsP05?.toString() ?: ""),
            "criteria.sightings_pass" to (c.sightingsPass?.toString() ?: ""),
            "capture.distinct_intervals" to c.distinctIntervals.toString(),
            "capture.distinct_interval_p50_ms" to (c.distinctIntervalP50Ms?.let(::fmt) ?: ""),
            "capture.distinct_interval_p99_ms" to (c.distinctIntervalP99Ms?.let(::fmt) ?: ""),
            "capture.distinct_interval_max_ms" to (c.distinctIntervalMaxMs?.let(::fmt) ?: ""),
            "capture.distinct_pass" to (c.distinctPass?.toString() ?: ""),
            "capture.processing_p95_ms" to (c.processingP95Ms?.let(::fmt) ?: ""),
            "capture.processing_p99_ms" to (c.processingP99Ms?.let(::fmt) ?: ""),
            "capture.processing_pass" to (c.processingPass?.toString() ?: ""),
            "capture.frames" to (c.capture?.frames?.toString() ?: ""),
            "capture.fps" to (c.capture?.fps?.let(::fmt) ?: ""),
            "capture.interval_p50_ms" to (c.capture?.intervalP50Ms?.let(::fmt) ?: ""),
            "capture.interval_p99_ms" to (c.capture?.intervalP99Ms?.let(::fmt) ?: ""),
        )

        private fun fmt(v: Double) = String.format(Locale.ROOT, "%.2f", v)

        /** Hạng gần nhất ([p] phần trăm) của [sorted]; rỗng thì chuỗi rỗng. */
        private fun rank(sorted: List<Double>, p: Int): String {
            if (sorted.isEmpty()) return ""
            val i = ((p.toLong() * sorted.size + 99) / 100).toInt().coerceIn(1, sorted.size) - 1
            return fmt(sorted[i])
        }
    }
}
