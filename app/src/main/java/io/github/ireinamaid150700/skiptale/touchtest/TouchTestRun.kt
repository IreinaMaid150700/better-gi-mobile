package io.github.ireinamaid150700.skiptale.touchtest

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import io.github.ireinamaid150700.skiptale.core.touch.ChangeBatch
import io.github.ireinamaid150700.skiptale.core.touch.ControllerTimer
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.MultiLaneTouchController
import io.github.ireinamaid150700.skiptale.core.touch.TouchRules
import io.github.ireinamaid150700.skiptale.core.touch.batchChanges
import io.github.ireinamaid150700.skiptale.core.touchtest.GestureRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.Interruption
import io.github.ireinamaid150700.skiptale.core.touchtest.RuleKind
import io.github.ireinamaid150700.skiptale.core.touchtest.RuleRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.Scenario
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestPart
import io.github.ireinamaid150700.skiptale.input.AccessibilityLaneDispatcher
import io.github.ireinamaid150700.skiptale.log.AppLog
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Một lần chạy của màn Thử chạm: phát lần lượt kịch bản các bài qua [MultiLaneTouchController] trên một luồng riêng,
 * ghi lại mọi cử chỉ đã gửi, nhận các sự kiện chạm màn thử chuyển sang, và dừng sạch khi xong hoặc khi bị gián đoạn.
 *
 * Mọi việc với bộ điều khiển chạy trên luồng `touch-test`. [record] và [interrupt] gọi được từ bất kỳ luồng nào.
 * Kết thúc kiểu nào cũng gọi [onEnd] đúng một lần, trên luồng `touch-test`, sau khi đã nhả mọi làn.
 *
 * @param lanes điểm chạm của 6 làn, tọa độ màn hình thật.
 * @param scenarios các bài theo thứ tự chạy.
 * @param touchRules tham số các luật né của bộ điều khiển chạm.
 * @param clockNanos đồng hồ cùng gốc với thời điểm sự kiện chạm Android (`System.nanoTime`).
 * @param watchdog gọi mỗi [WATCHDOG_MS] trên luồng `touch-test`; trả lý do nếu phải dừng.
 * @param onProgress tiến độ, gọi trên luồng `touch-test`, thưa (mỗi [PROGRESS_MS]).
 * @param onPartStart gọi khi một bài bắt đầu (để lấy mẫu tần số màn hình).
 * @param onMidpoint gọi một lần, trên luồng `touch-test`, khi lần chạy đi được nửa thời gian dự kiến của mọi bài
 *   (xem [plannedDurationMs]); không gọi nếu lần chạy dừng trước đó.
 */
class TouchTestRun(
    private val lanes: List<LanePoint>,
    private val scenarios: List<Scenario>,
    private val touchRules: TouchRules = TouchRules(),
    private val clockNanos: () -> Long = System::nanoTime,
    private val watchdog: () -> InvalidReason? = { null },
    private val onProgress: (Progress) -> Unit = {},
    private val onPartStart: (TouchTestPart) -> Unit = {},
    private val onMidpoint: () -> Unit = {},
    private val onEnd: (Result) -> Unit,
) {
    /** Tiến độ của bài đang chạy. [remainingMs] tính tới hết mọi bài. */
    data class Progress(val part: TouchTestPart, val doneChanges: Int, val totalChanges: Int, val remainingMs: Long)

    /**
     * Dữ liệu thô của lần chạy, đưa cho bộ chấm. [partsStarted] là các bài đã bắt đầu.
     *
     * @property partStartNanos giờ bắt đầu của từng bài đã chạy, theo [clockNanos]; giờ dự kiến của một thay đổi là
     *   giờ này cộng `atMs`.
     * @property partEndNanos giờ từng bài ngừng phát: lúc phát lô cuối, hoặc lúc bị dừng giữa chừng.
     * @property rules các lần luật né của bộ điều khiển đổi một lô, theo thứ tự xảy ra.
     */
    data class Result(
        val partsStarted: List<TouchTestPart>,
        val partStartNanos: Map<TouchTestPart, Long>,
        val partEndNanos: Map<TouchTestPart, Long>,
        val gestures: List<GestureRecord>,
        val touches: List<TouchRecord>,
        val interruptions: List<Interruption>,
        val resets: Int,
        val rules: List<RuleRecord> = emptyList(),
    )

    private val thread = HandlerThread("touch-test")
    private lateinit var handler: Handler
    private lateinit var controller: MultiLaneTouchController
    private lateinit var dispatcher: AccessibilityLaneDispatcher

    private val touches = ConcurrentLinkedQueue<TouchRecord>()
    private val interruptions = ConcurrentLinkedQueue<Interruption>()

    /** Chỉ đọc ghi trên luồng `touch-test`. */
    private val rules = mutableListOf<RuleRecord>()

    /** Ghi theo mã cử chỉ; chỉ đọc ghi trên luồng `touch-test`. */
    private val gestures = LinkedHashMap<Long, GestureRecord>()
    private val partsStarted = mutableListOf<TouchTestPart>()
    private val partStartNanos = LinkedHashMap<TouchTestPart, Long>()
    private val partEndNanos = LinkedHashMap<TouchTestPart, Long>()
    private var resets = 0

    @Volatile
    private var currentPart: TouchTestPart? = null

    private var partIndex = -1
    private var batches: List<ChangeBatch> = emptyList()
    private var batchIndex = 0
    private var partStartUptimeMs = 0L
    private var lastProgressUptimeMs = 0L
    private var ending = false
    private var ended = false

    private val token = Any()

    /** Bắt đầu sau [leadMs] ms. Chỉ gọi một lần. */
    fun start(leadMs: Long) {
        thread.start()
        handler = Handler(thread.looper)
        handler.post {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY) }
                .onFailure { AppLog.w("touch test: cannot raise thread priority: $it") }
            dispatcher = AccessibilityLaneDispatcher(handler) { id, outcome -> controller.onGestureResult(id, outcome) }
            val timer = ControllerTimer { delayNanos, action ->
                handler.postAtTime({ action() }, token, timerDeadlineUptimeMs(SystemClock.uptimeMillis(), delayNanos))
            }
            controller = MultiLaneTouchController(lanes, dispatcher, clockNanos, timer, touchRules, ::onControllerEvent)
            scheduleWatchdog()
            handler.postAtTime({ startPart(0) }, token, SystemClock.uptimeMillis() + leadMs)
        }
    }

    /** Bài đang chạy, `null` trước bài đầu và sau khi kết thúc. */
    fun currentPart(): TouchTestPart? = currentPart

    /** Một sự kiện chạm màn thử nhận được. Gọi từ main thread. */
    fun record(touch: TouchRecord) {
        touches += touch
    }

    /** Dừng lần chạy vì [reason]. Gọi nhiều lần thì chỉ lý do đầu tiên làm dừng, nhưng mọi lý do đều được ghi. */
    fun interrupt(reason: InvalidReason) {
        interruptions += Interruption(reason, clockNanos())
        if (::handler.isInitialized) handler.post { end() }
    }

    private fun startPart(index: Int) {
        if (ending) return
        if (index >= scenarios.size) {
            end()
            return
        }
        val scenario = scenarios[index]
        if (index == 0) handler.postAtTime({ onMidpoint() }, token, SystemClock.uptimeMillis() + plannedDurationMs(scenarios) / 2)
        partIndex = index
        currentPart = scenario.part
        partsStarted += scenario.part
        onPartStart(scenario.part)
        batches = batchChanges(scenario.changes)
        batchIndex = 0
        partStartUptimeMs = SystemClock.uptimeMillis()
        partStartNanos[scenario.part] = clockNanos()
        AppLog.i("touch test part ${scenario.part} seed=${scenario.seed} changes=${scenario.changes.size} batches=${batches.size}")
        playDue()
    }

    /**
     * Áp mọi lô đã tới giờ (theo thứ tự, mỗi lô một lần gọi, kèm giờ định gửi theo kịch bản để đo độ trễ hẹn giờ), rồi
     * hẹn lô kế tiếp.
     */
    private fun playDue() {
        if (ending) return
        val now = SystemClock.uptimeMillis()
        val startNanos = partStartNanos[scenarios[partIndex].part]
        while (batchIndex < batches.size && partStartUptimeMs + batches[batchIndex].atMs <= now) {
            val b = batches[batchIndex++]
            controller.apply(b, dueNanos = startNanos?.let { it + b.atMs * NANOS_PER_MS })
        }
        reportProgress(now)
        if (batchIndex < batches.size) {
            handler.postAtTime(::playDue, token, partStartUptimeMs + batches[batchIndex].atMs)
        } else {
            markPartEnd()
            handler.postAtTime({ startPart(partIndex + 1) }, token, now + PART_TAIL_MS)
        }
    }

    private fun reportProgress(now: Long) {
        if (now - lastProgressUptimeMs < PROGRESS_MS && batchIndex < batches.size) return
        lastProgressUptimeMs = now
        val part = scenarios[partIndex]
        val elapsed = now - partStartUptimeMs
        val partEnd = part.changes.lastOrNull()?.atMs ?: 0L
        val later = plannedDurationMs(scenarios.drop(partIndex + 1))
        val remaining = (partEnd - elapsed).coerceAtLeast(0) + PART_TAIL_MS + later
        val done = part.changes.count { it.atMs <= elapsed }
        onProgress(Progress(part.part, done, part.changes.size, remaining))
    }

    private fun scheduleWatchdog() {
        handler.postAtTime({
            if (!ending) {
                watchdog()?.let { interrupt(it) }
                scheduleWatchdog()
            }
        }, token, SystemClock.uptimeMillis() + WATCHDOG_MS)
    }

    private fun onControllerEvent(event: ControllerEvent) {
        when (event) {
            is ControllerEvent.Sent -> gestures[event.id] = GestureRecord(
                part = currentPart ?: TouchTestPart.TAPS,
                id = event.id,
                sentNanos = event.atNanos,
                heldBefore = event.heldBefore.size,
                heldAfter = if (event.accepted) event.plan.heldAfter.size else event.heldBefore.size,
                strokeCount = event.plan.strokes.size,
                changes = event.plan.changes(),
                outcome = null,
                resultNanos = null,
                runBreak = event.plan.breaksRun,
                newPressesInRun = event.newPressesInRun,
                dueNanos = event.dueNanos,
            )
            is ControllerEvent.Result -> gestures[event.id]?.let {
                gestures[event.id] = it.copy(outcome = event.outcome, resultNanos = event.atNanos)
                if (event.outcome != GestureOutcome.COMPLETED) AppLog.w("touch test gesture ${event.id} ${event.outcome}")
            }
            is ControllerEvent.Reset -> {
                resets++
                dispatcher.forget()
                AppLog.w("touch test reset after gesture ${event.causeId}, lanes lost ${event.lanesLost}")
            }
            is ControllerEvent.EarlyRelease -> addRule(event.atNanos, RuleKind.EARLY_RELEASE, event.heldMs.keys, laneMs = event.heldMs)
            is ControllerEvent.Unavoidable -> addRule(
                event.atNanos, RuleKind.UNAVOIDABLE, event.pressed, laneMs = event.shortOfMinMs, fingersInWindow = event.fingersInWindow,
            )
            is ControllerEvent.Dropped -> addRule(event.atNanos, RuleKind.DROPPED, event.lanes, holds = event.holds)
            is ControllerEvent.Delayed -> addRule(
                event.atNanos, RuleKind.DELAYED, event.shortOfMinMs.keys, laneMs = event.shortOfMinMs, delayMs = event.delayMs,
            )
            is ControllerEvent.Risky -> addRule(
                event.atNanos, RuleKind.RISKY, event.pressed, laneMs = event.shortOfMinMs, oldestAgeMs = event.oldestAgeMs,
            )
            // Màn thử không bật nhả nốt giữ sắp hết và không xin ngắt thử, nên hai sự kiện này chỉ ghi log nếu lỡ xảy ra.
            is ControllerEvent.NearEndRelease -> AppLog.w("touch test near-end release ${event.msLeft}")
            is ControllerEvent.BreakSkipped -> AppLog.w("touch test break skipped on lane ${event.lane}, held ${event.held}")
        }
    }

    /** Ghi một lần luật né đổi lô, của bài đang chạy (bỏ qua nếu không còn bài nào chạy). */
    private fun addRule(
        atNanos: Long,
        kind: RuleKind,
        lanes: Set<Int>,
        laneMs: Map<Int, Long> = emptyMap(),
        holds: Set<Int> = emptySet(),
        fingersInWindow: Int? = null,
        delayMs: Long? = null,
        oldestAgeMs: Long? = null,
    ) {
        val part = currentPart ?: return
        rules += RuleRecord(
            part, atNanos, kind, lanes.toSet(), laneMs.toMap(), holds.toSet(), fingersInWindow, delayMs, oldestAgeMs,
        )
    }

    /** Ngừng phát, nhả mọi làn, chờ kết quả cuối rồi báo [onEnd]. */
    private fun end() {
        if (ending) return
        ending = true
        handler.removeCallbacksAndMessages(token)
        markPartEnd()
        // Hẹn giờ của bộ điều khiển vừa bị xóa cùng token; stop() bỏ cả lần đợi lẫn các lô chưa gửi (kể cả lô nhấn đang
        // chờ cử chỉ nhả cuối cùng xong), rồi nhả ngay mọi làn đang giữ.
        if (::controller.isInitialized) controller.stop()
        handler.postDelayed(::finish, END_SETTLE_MS)
    }

    /** Ghi giờ ngừng phát của bài đang chạy, nếu chưa ghi. */
    private fun markPartEnd() {
        val part = currentPart ?: return
        if (part !in partEndNanos) partEndNanos[part] = clockNanos()
    }

    private fun finish() {
        if (ended) return
        ended = true
        currentPart = null
        AppLog.i(
            "touch test run breaks=${gestures.values.count { it.runBreak && it.outcome != GestureOutcome.REJECTED }} " +
                "max presses in run=${gestures.values.maxOfOrNull { it.newPressesInRun } ?: 0}",
        )
        val result = Result(
            partsStarted = partsStarted.toList(),
            partStartNanos = partStartNanos.toMap(),
            partEndNanos = partEndNanos.toMap(),
            gestures = gestures.values.toList(),
            touches = touches.toList(),
            interruptions = interruptions.toList(),
            resets = resets,
            rules = rules.toList(),
        )
        try {
            onEnd(result)
        } finally {
            thread.quitSafely()
        }
    }

    companion object {
        /** Thời gian dự kiến của mọi bài, từ lúc bài đầu bắt đầu: thay đổi cuối của mỗi bài cộng [PART_TAIL_MS]. */
        fun plannedDurationMs(scenarios: List<Scenario>): Long =
            scenarios.sumOf { (it.changes.lastOrNull()?.atMs ?: 0L) + PART_TAIL_MS }

        /** Chờ sau lô cuối của mỗi bài, để nhận đủ sự kiện và kết quả. */
        const val PART_TAIL_MS = 1_000L

        /** Chờ sau khi dừng (đã nhả mọi làn) rồi mới chấm. */
        const val END_SETTLE_MS = 300L

        const val WATCHDOG_MS = 250L
        const val PROGRESS_MS = 250L

        /**
         * Mốc `uptimeMillis` cho hẹn giờ của bộ điều khiển, đợi [delayNanos] kể từ lúc đọc [nowUptimeMs]. `uptimeMillis()`
         * đã cắt phần lẻ, nên giờ thật có thể muộn hơn [nowUptimeMs] tới gần 1 ms; cộng thêm 1 ms sau khi làm tròn lên để
         * hẹn giờ không bao giờ chạy sớm (chạy sớm thì nốt ngắn còn thiếu dưới 1 ms và bộ điều khiển đợi thêm một lần).
         */
        internal fun timerDeadlineUptimeMs(nowUptimeMs: Long, delayNanos: Long): Long =
            nowUptimeMs + (delayNanos + NANOS_PER_MS - 1) / NANOS_PER_MS + 1

        private const val NANOS_PER_MS = 1_000_000L
    }
}
