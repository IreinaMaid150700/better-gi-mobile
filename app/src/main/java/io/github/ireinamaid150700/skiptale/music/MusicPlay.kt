package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.MainThread
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.capture.ScreenCaptureService
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.game.bubbleOwner
import io.github.ireinamaid150700.skiptale.core.music.MusicLastRun
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.core.music.play.OffsetLevels
import io.github.ireinamaid150700.skiptale.core.music.play.PlayRunInfo
import io.github.ireinamaid150700.skiptale.core.music.play.PlaySession
import io.github.ireinamaid150700.skiptale.core.music.play.PlayToast
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction
import io.github.ireinamaid150700.skiptale.core.music.play.SessionStopReason
import io.github.ireinamaid150700.skiptale.core.music.play.levelText
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Nối phiên tự chơi 千音雅集 (PR C1, issue #16) với nút nổi, phần chụp và phần chạm. Nhận cú chạm nút nổi khi
 * `bubbleOwner` là `MUSIC_PLAY` (chế độ 千音雅集, hoặc công cụ Tự chơi thử trong Chẩn đoán). Logic phiên nằm ở
 * [PlaySession] trong `core` (đặc tả Designer mục 4 và 5); một lần chơi chạy trong [PlayRun]. Mọi hàm ở đây chạy trên
 * main thread.
 *
 * Giao kèo với giao diện (PR C2):
 * - Chỉ phần này ghi [AppState.musicSession] và [AppState.musicLastRun] ([PlayRun] chỉ cập nhật số nốt đã chạm).
 * - Phiên tự dừng (về Sẵn sàng) khi chế độ đổi, khi bật hay tắt công cụ Tự chơi thử, khi mất Trợ năng hay mất chia sẻ
 *   màn hình.
 * - Độ lệch: công cụ Tự chơi thử lấy mức hiện tại của danh sách mức trong Chẩn đoán, giữ nguyên cả lần chơi; chế độ 千音雅集
 *   lấy `SettingsRepository.musicOffsetMs`, đọc lại ở mỗi khung nên đổi giữa chừng có hiệu lực ngay.
 * - Toast trong game (không thấy 6 cột, chơi tiếp mà không thấy cột, gợi ý chơi tiếp, chạm bị hủy nhiều lần, bị đẩy ra
 *   nền, mức của lần chơi thử) do phần này hiện.
 *
 * Sau mỗi lần chơi của công cụ Tự chơi thử: lần chơi tới hết bài chuyển sang mức kế tiếp ([OffsetLevels.afterPlay]),
 * trừ lần ngắt thử. Lần ngắt thử tới hết bài thì tự tắt ngắt thử. Lần chơi vừa xong ghi vào [AppState.musicTestLastRun].
 */
object MusicPlay {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val session = PlaySession()

    /** Lần chơi đang mở (đang tìm cột, đang chơi, tạm dừng hay đang kết thúc). */
    private var current: PlayRun? = null

    /** Có lệnh tìm cột khi lần trước còn đang kết thúc: tìm ngay khi lần trước xong. */
    private var pendingSearch = false
    private var appContext: Context? = null
    private var watchers: CoroutineScope? = null
    private var ticking = false

    private val ticker = object : Runnable {
        override fun run() {
            val context = appContext ?: return
            handle(context, session.onTick(now()))
            if (ticking) mainHandler.postDelayed(this, TICK_MS)
        }
    }

    /** Nút nổi được chạm khi phiên tự chơi nhận cú chạm. */
    @MainThread
    fun onBubbleClick(context: Context) {
        val app = context.applicationContext
        watch(app)
        val ready = AppState.captureActive.value && ScreenCaptureService.instance?.frameSize != null
        handle(app, session.onTap(now(), captureReady = ready, gameForeground = AppState.gameForeground.value))
    }

    /** Phần chụp sắp dừng: trả màn ảo và đóng bộ nhận khung của lần chơi ngay, rồi kết thúc lần chơi. */
    @MainThread
    fun onCaptureStopping() {
        current?.onCaptureStopping()
        lost(SessionStopReason.CAPTURE_STOPPED)
    }

    /** Theo dõi những gì làm đổi phiên, từ lần chạm nút nổi đầu tiên tới hết đời tiến trình. */
    private fun watch(context: Context) {
        if (watchers != null) return
        appContext = context
        val settings = SettingsRepository.get(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        watchers = scope
        scope.launch {
            combine(settings.mode, AppState.exclusiveTool) { mode, tool ->
                bubbleOwner(mode, tool) to (tool == ExclusiveTool.MUSIC_PLAY_TEST)
            }.distinctUntilChanged().drop(1).collect { lost(SessionStopReason.OWNER_CHANGED) }
        }
        scope.launch { AppState.accessibilityConnected.collect { if (!it) lost(SessionStopReason.ACCESSIBILITY_OFF) } }
        scope.launch { AppState.captureActive.collect { if (!it) lost(SessionStopReason.CAPTURE_STOPPED) } }
        scope.launch {
            combine(AppState.gameForeground, AppState.foregroundPackage, ::Pair).collect { (foreground, pkg) ->
                handle(context, session.onForeground(foreground, pkg, now()))
            }
        }
        scope.launch { AppState.bubbleBounds.collect { current?.onBubbleMoved(it) } }
    }

    private fun lost(reason: SessionStopReason) {
        val context = appContext ?: return
        handle(context, session.onLost(reason))
    }

    /** Làm các việc [PlaySession] trả về, rồi đồng bộ trạng thái hiển thị và lần chơi đang mở với phiên. */
    private fun handle(context: Context, actions: List<SessionAction>) {
        for (action in actions) {
            when (action) {
                SessionAction.RequestCapture -> context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(MainActivity.EXTRA_REQUEST_CAPTURE, true),
                )
                is SessionAction.FindLanes -> findLanes(context, action.resume)
                SessionAction.Start -> start(context)
                SessionAction.Resume -> current?.resume()
                SessionAction.Pause -> current?.pause(AppState.foregroundPackage.value)
                is SessionAction.Stop -> current?.stop(action.reason)
                is SessionAction.Toast -> {
                    current?.logEvent("toast ${action.toast.name}")
                    Toast.makeText(context, toastText(action.toast), Toast.LENGTH_LONG).show()
                }
                is SessionAction.Warn -> {
                    current?.logEvent("warning ${action.warning}")
                    AppState.musicLastRun.update { (it ?: MusicLastRun(tappedNotes = 0)).copy(warning = action.warning) }
                }
                is SessionAction.TapIgnored -> {
                    current?.logEvent("bubble tap ignored: ${action.why}")
                    AppLog.i("music play bubble tap ignored: ${action.why}")
                }
            }
        }
        AppState.musicSession.value = session.state
        if (session.state == MusicSessionState.PLAYING) startTicker() else stopTicker()
        if (session.state == MusicSessionState.READY && !session.searching) {
            pendingSearch = false
            // Lần chơi chưa bắt đầu (tìm cột không thấy, mất quyền lúc đang tìm): trả màn ảo.
            current?.let { if (!it.ending) it.stop(null) }
        }
    }

    private fun findLanes(context: Context, resume: Boolean) {
        val run = current
        if (resume) {
            if (run == null || run.ending) handle(context, session.onLanes(false, now())) else run.search(resume = true)
            return
        }
        when {
            run == null -> openAndSearch(context)
            run.ending -> pendingSearch = true
            else -> run.search(resume = false)
        }
    }

    private fun openAndSearch(context: Context) {
        val capture = ScreenCaptureService.instance
        val size = capture?.frameSize
        if (capture == null || size == null) {
            handle(context, session.onLanes(false, now()))
            return
        }
        val run = PlayRun(context, capture, size.first, size.second, ::onLanesResult, ::onGestureCancelled, ::onRunFinished)
        try {
            run.open()
        } catch (e: Exception) {
            AppLog.e("music play cannot open", e)
            handle(context, session.onLanes(false, now()))
            return
        }
        current = run
        run.search(resume = false)
    }

    private fun start(context: Context) {
        val run = current ?: return
        val settings = SettingsRepository.get(context)
        val testTool = AppState.exclusiveTool.value == ExclusiveTool.MUSIC_PLAY_TEST
        val setup = if (testTool) {
            val level = settings.musicTestLevels.value.current
            PlaySetup(testTool = true, breakTest = AppState.musicBreakTest.value, startOffsetMs = level, offsetMs = { level })
        } else {
            val offset = settings.musicOffsetMs
            PlaySetup(testTool = false, breakTest = false, startOffsetMs = offset.value, offsetMs = { offset.value })
        }
        run.start(setup)
        AppState.musicLastRun.value = MusicLastRun(tappedNotes = 0)
        if (testTool) {
            val text = if (setup.breakTest) R.string.play_test_level_break_toast else R.string.play_test_level_toast
            Toast.makeText(context, context.getString(text, levelText(setup.startOffsetMs)), Toast.LENGTH_SHORT).show()
        }
    }

    private fun onLanesResult(run: PlayRun, found: Boolean) {
        val context = appContext ?: return
        if (run !== current) return
        handle(context, session.onLanes(found, now()))
    }

    private fun onGestureCancelled(run: PlayRun) {
        val context = appContext ?: return
        if (run !== current) return
        handle(context, session.onGestureCancelled(now()))
    }

    private fun onRunFinished(run: PlayRun, outcome: PlayOutcome) {
        if (current === run) current = null
        val context = appContext ?: return
        val setup = outcome.setup
        val reason = outcome.reason
        if (setup != null) {
            AppState.musicLastRun.update { it?.copy(tappedNotes = outcome.presses) }
        }
        if (setup != null && reason != null && setup.testTool) {
            val settings = SettingsRepository.get(context)
            settings.setMusicTestLevels(testLevelsAfter(settings.musicTestLevels.value, setup, outcome.complete))
            if (setup.breakTest && outcome.complete) AppState.musicBreakTest.value = false
            AppState.musicTestLastRun.value = PlayRunInfo(
                offsetMs = setup.startOffsetMs,
                testTool = true,
                breakTest = setup.breakTest,
                complete = outcome.complete,
                notes = outcome.presses,
                appMisses = outcome.appMisses,
                stopReason = reason,
            )
        }
        if (pendingSearch) {
            pendingSearch = false
            if (session.searching) openAndSearch(context)
        }
    }

    private fun startTicker() {
        if (ticking) return
        ticking = true
        mainHandler.removeCallbacks(ticker)
        mainHandler.postDelayed(ticker, TICK_MS)
    }

    private fun stopTicker() {
        ticking = false
        mainHandler.removeCallbacks(ticker)
    }

    private fun toastText(toast: PlayToast): Int = when (toast) {
        PlayToast.NO_LANES -> R.string.music_no_lanes_toast
        PlayToast.RESUME_NO_LANES -> R.string.music_resume_no_lanes_toast
        PlayToast.RESUME_HINT -> R.string.music_resume_hint
        PlayToast.GESTURES_CANCELLED -> R.string.music_gesture_toast
        PlayToast.PUSHED_TO_BACKGROUND -> R.string.music_background_toast
    }

    private fun now(): Long = SystemClock.uptimeMillis()

    /** Nhịp lọc rung khi game rời phía trước ([PlaySession.onTick]). */
    private const val TICK_MS = 200L
}

/**
 * Danh sách mức sau lần chơi thử [setup] ([complete]: tới hết bài). Lần ngắt thử không chuyển mức. Chủ đã chọn mức khác
 * trong lúc chơi thì giữ mức đã chọn, chỉ ghi mức vừa chơi.
 */
internal fun testLevelsAfter(levels: OffsetLevels, setup: PlaySetup, complete: Boolean): OffsetLevels = when {
    setup.breakTest || levels.current != setup.startOffsetMs -> levels.copy(lastPlayed = setup.startOffsetMs)
    else -> levels.afterPlay(complete)
}
