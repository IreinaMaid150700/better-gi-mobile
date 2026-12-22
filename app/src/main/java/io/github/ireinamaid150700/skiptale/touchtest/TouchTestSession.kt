package io.github.ireinamaid150700.skiptale.touchtest

import android.content.Context
import android.media.AudioManager
import android.os.Build
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.TouchRules
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.RefreshPhase
import io.github.ireinamaid150700.skiptale.core.touchtest.RefreshRateSample
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestInput
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestPart
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestReport
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestScorer
import io.github.ireinamaid150700.skiptale.core.touchtest.generateScenario
import io.github.ireinamaid150700.skiptale.core.touchtest.isHandTouch
import io.github.ireinamaid150700.skiptale.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Trạng thái màn Thử chạm. */
sealed interface TouchTestState {
    /** Chưa chạy lần nào trong tiến trình này. */
    data object Idle : TouchTestState

    /** Đang đếm ngược trước bài đầu. */
    data class Starting(val untilUptimeMs: Long) : TouchTestState

    data class Running(val progress: TouchTestRun.Progress) : TouchTestState

    /** Đã dừng, đang chấm và ghi log. */
    data object Scoring : TouchTestState

    /** [logFile] `null` khi không ghi được log. */
    data class Finished(val report: TouchTestReport, val logFile: File?) : TouchTestState
}

/** Các bài chạy trong một lần thử: Bài 1 rồi Bài 2, hoặc riêng Bài 3 "kiểu game". */
enum class TouchTestMode(val parts: List<TouchTestPart>) {
    TAPS_AND_RANDOM(listOf(TouchTestPart.TAPS, TouchTestPart.RANDOM)),
    GAME(listOf(TouchTestPart.GAME)),
}

/**
 * Lần chạy duy nhất của màn Thử chạm trong tiến trình. Sống ngoài activity để activity bị tạo lại vẫn biết có lần chạy
 * đang dở và báo Không hợp lệ. Ẩn nút nổi khi bắt đầu; hiện lại khi kết thúc, dù kết thúc kiểu nào.
 * [start], [stop], [dismissResult] và [onTouch] gọi trên main thread.
 */
object TouchTestSession {

    private val _state = MutableStateFlow<TouchTestState>(TouchTestState.Idle)
    val state: StateFlow<TouchTestState> = _state.asStateFlow()

    private var run: TouchTestRun? = null

    private val interruptLog = InterruptLog { AppLog.w("touch test interrupted: $it") }

    /** Đang có lần chạy chưa kết thúc (đếm ngược, đang chạy, hoặc đang chấm). */
    val active: Boolean get() = run != null

    /** Hệ thống có đánh dấu sự kiện của Trợ năng (cờ 0x800) từ Android 12. */
    val accessibilityFlagSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * Bắt đầu một lần chạy sau [LEAD_MS] ms. Gọi khi Trợ năng đã kết nối và AutoSkip không chạm
     * ([autoSkipState] để ghi log). [mode] là các bài sẽ chạy. [header] đi vào đầu file log, tiếp theo là [lateHeader]
     * (lấy lúc ghi log, trên luồng nền, cho giá trị đọc chậm); [refreshRate] đọc tần số màn hình hiện tại.
     */
    fun start(
        context: Context,
        mode: TouchTestMode,
        lanes: List<LanePoint>,
        header: List<Pair<String, String>>,
        autoSkipState: String,
        refreshRate: () -> Float,
        lateHeader: () -> List<Pair<String, String>> = { emptyList() },
    ) {
        check(run == null) { "touch test already running" }
        val app = context.applicationContext
        val scenarios = mode.parts.map { generateScenario(it) }
        val touchRules = TouchRules()
        val refresh = mutableListOf<RefreshRateSample>()
        val headerTail = scenarios.map { "seed.${it.part.name.lowercase()}" to it.seed.toString() } + listOf(
            "rules.third_finger_window_ms" to touchRules.thirdFingerWindowMs.toString(),
            "rules.min_short_hold_ms" to touchRules.minShortHoldMs.toString(),
            "rules.proactive_break_presses" to touchRules.proactiveBreakPresses.toString(),
            "autoskip.at.start" to autoSkipState,
            "lanes" to lanes.joinToString(" ") { "${it.x},${it.y}" },
        )
        val audio = app.getSystemService(AudioManager::class.java)
        lateinit var created: TouchTestRun
        created = TouchTestRun(
            lanes = lanes,
            scenarios = scenarios,
            touchRules = touchRules,
            watchdog = { watchdog(audio) },
            onProgress = { _state.value = TouchTestState.Running(it) },
            onPartStart = { part ->
                if (part == mode.parts.first()) refresh += RefreshRateSample(RefreshPhase.START, System.nanoTime(), refreshRate())
            },
            onMidpoint = { refresh += RefreshRateSample(RefreshPhase.MIDDLE, System.nanoTime(), refreshRate()) },
            onEnd = { result ->
                _state.value = TouchTestState.Scoring
                refresh += RefreshRateSample(RefreshPhase.END, System.nanoTime(), refreshRate())
                val (report, file) = scoreAndLog(app, lanes, scenarios, result, header + lateHeader() + headerTail, refresh)
                SkipTaleAccessibilityService.instance?.setBubbleVisible(true)
                mainPost {
                    if (run === created) run = null
                    _state.value = TouchTestState.Finished(report, file)
                }
            },
        )
        run = created
        interruptLog.newRun()
        SkipTaleAccessibilityService.instance?.setBubbleVisible(false)
        AppLog.i("touch test start mode=$mode autoskip=$autoSkipState lanes=${lanes.size}")
        _state.value = TouchTestState.Starting(android.os.SystemClock.uptimeMillis() + LEAD_MS)
        created.start(LEAD_MS)
    }

    /** Đang xem kết quả thì đóng kết quả, về trạng thái chờ (khi đổi bài sẽ chạy); trạng thái khác thì không làm gì. */
    fun dismissResult() {
        if (_state.value is TouchTestState.Finished) _state.value = TouchTestState.Idle
    }

    /**
     * Dừng lần chạy đang dở vì [reason]; không có lần chạy thì không làm gì. Dòng log chỉ ghi ở lần dừng đầu tiên của
     * lần chạy, dù nhiều sự kiện chạm tay liên tiếp cùng gọi hàm này.
     */
    fun stop(reason: InvalidReason) {
        val current = run ?: return
        interruptLog.interrupted(reason)
        current.interrupt(reason)
    }

    /**
     * Một sự kiện chạm màn thử nhận được. Chạm tay (theo [isHandTouch]) làm dừng lần chạy: [onStopButton] = true
     * (chạm rơi vào nút Dừng) thì lý do là người dùng bấm Dừng, ngược lại là chạm tay.
     */
    fun onTouch(record: TouchRecord, onStopButton: Boolean) {
        val current = run ?: return
        current.record(record.copy(part = current.currentPart()))
        if (isHandTouch(record, accessibilityFlagSupported)) {
            stop(if (onStopButton) InvalidReason.USER_STOPPED else InvalidReason.HAND_TOUCH)
        }
    }

    /** Hiện lại nút nổi; gọi thêm khi màn thử bị đóng, phòng trường hợp lần chạy chưa kịp kết thúc. */
    fun showBubble() {
        SkipTaleAccessibilityService.instance?.setBubbleVisible(true)
    }

    private fun watchdog(audio: AudioManager?): InvalidReason? = when {
        !AppState.accessibilityConnected.value || SkipTaleAccessibilityService.instance == null -> InvalidReason.ACCESSIBILITY_OFF
        audio != null && audio.mode in CALL_MODES -> InvalidReason.INCOMING_CALL
        else -> null
    }

    private fun scoreAndLog(
        context: Context,
        lanes: List<LanePoint>,
        scenarios: List<io.github.ireinamaid150700.skiptale.core.touchtest.Scenario>,
        result: TouchTestRun.Result,
        header: List<Pair<String, String>>,
        refresh: List<RefreshRateSample>,
    ): Pair<TouchTestReport, File?> {
        val report = TouchTestScorer.score(
            TouchTestInput(
                lanePoints = lanes,
                scenarios = scenarios.associateBy { it.part },
                gestures = result.gestures,
                touches = result.touches,
                interruptions = result.interruptions,
                partStartNanos = result.partStartNanos,
                partEndNanos = result.partEndNanos,
                accessibilityFlagSupported = accessibilityFlagSupported,
                rules = result.rules,
            ),
        )
        AppLog.i("touch test verdict=${report.verdict} invalid=${report.invalidReason} gestures=${result.gestures.size} touches=${result.touches.size} resets=${result.resets}")
        val times = result.partStartNanos.map { (part, at) -> "part.start.nanos.$part" to at.toString() } +
            result.partEndNanos.map { (part, at) -> "part.end.nanos.$part" to at.toString() }
        val file = runCatching { TouchTestLog.write(context, header + times, refresh, result, report) }
            .onFailure { AppLog.e("touch test log failed", it) }
            .getOrNull()
        return report to file
    }

    private fun mainPost(block: () -> Unit) = android.os.Handler(android.os.Looper.getMainLooper()).post(block)

    /** Đếm ngược trước bài đầu, để kịp đặt máy xuống. */
    const val LEAD_MS = 5_000L

    private val CALL_MODES = setOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)
}

/**
 * Dòng log "interrupted" của một lần chạy: chỉ ghi ở lần dừng đầu tiên (với lý do đầu tiên), dù nhiều sự kiện chạm tay
 * liên tiếp cùng làm dừng. [newRun] khi bắt đầu lần chạy mới.
 */
internal class InterruptLog(private val write: (InvalidReason) -> Unit) {
    private var written = false

    fun newRun() {
        written = false
    }

    fun interrupted(reason: InvalidReason) {
        if (written) return
        written = true
        write(reason)
    }
}
