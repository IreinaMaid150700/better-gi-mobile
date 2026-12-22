package io.github.ireinamaid150700.skiptale.core.touch.android

import java.util.PriorityQueue
import kotlin.math.max
import kotlin.math.min

/*
 * Bộ giả quy tắc nhận cử chỉ của Android, chuyển từng dòng từ mã nguồn AOSP.
 * Cách dẫn chiếu: `<tên>14:<dòng>` là file tương ứng ở tag android-14.0.0_r1, `<tên>12:`, `<tên>16:` là tag
 * android-12.0.0_r1 và android-16.0.0_r1 (googlesource.com, đường dẫn dưới đây).
 *   GD  = frameworks/base/core/java/android/accessibilityservice/GestureDescription.java
 *   AS  = frameworks/base/core/java/android/accessibilityservice/AccessibilityService.java
 *   ASC = frameworks/base/services/accessibility/java/com/android/server/accessibility/AccessibilityServiceConnection.java
 *   MEI = frameworks/base/services/accessibility/java/com/android/server/accessibility/MotionEventInjector.java
 *   IDP = frameworks/native/services/inputflinger/dispatcher/InputDispatcher.cpp (chỉ đọc tag 14)
 *   IH  = frameworks/native/include/input/Input.h (chỉ đọc tag 14)
 *
 * Khác biệt giữa các bản (đã diff):
 *  - GD: 12, 14, 16 giống nhau (chỉ khác một dòng readParcelableArray).
 *  - MEI 12 -> 14: chỉ thêm trace (mTrace). Hành vi giống nhau.
 *  - MEI 14 -> 16: thêm cờ Flags.motionEventInjectorCancelFix. Khi bật: onMotionEvent không còn gọi
 *    cancelAnyPendingInjectedEvents (MEI16:139-151), và cử chỉ thường không còn hủy cử chỉ đang mở (MEI16:236).
 *    Mặc định cờ tắt thì hành vi như bản 14. Bộ giả mô phỏng bản 14 (cờ tắt).
 *  - AS.dispatchGesture, ASC.dispatchGesture: không đổi 14 -> 16.
 */

/** Lịch ảo, thay Looper/Handler: tác vụ chạy theo (thời điểm ms, thứ tự đăng ký). */
class VirtualScheduler {
    class Task internal constructor(val whenMs: Long, internal val seq: Long, internal val run: () -> Unit) {
        var cancelled = false
            internal set
        var done = false
            internal set
    }

    var nowMs = 0L
        private set
    val nowNanos: Long get() = nowMs * 1_000_000L

    private var seq = 0L
    private val queue = PriorityQueue<Task>(compareBy<Task>({ it.whenMs }, { it.seq }))

    /** Đăng ký tác vụ chạy lúc [whenMs] (không sớm hơn hiện tại). Cùng thời điểm thì chạy theo thứ tự đăng ký. */
    fun postAt(whenMs: Long, run: () -> Unit): Task {
        val t = Task(max(whenMs, nowMs), seq++, run)
        queue.add(t)
        return t
    }

    fun cancel(task: Task) {
        task.cancelled = true
    }

    /** Chạy mọi tác vụ có thời điểm ≤ [ms] rồi đặt đồng hồ ở [ms]. */
    fun runUntil(ms: Long) {
        while (true) {
            val head = queue.peek() ?: break
            if (head.whenMs > ms) break
            queue.poll()
            if (head.cancelled) continue
            nowMs = max(nowMs, head.whenMs)
            head.done = true
            head.run()
        }
        nowMs = max(nowMs, ms)
    }

    fun runFor(ms: Long) = runUntil(nowMs + ms)
}

// ---------------------------------------------------------------------------------------------
// GestureDescription (GD14)
// ---------------------------------------------------------------------------------------------

/** Mô phỏng `GestureDescription.StrokeDescription` với đường đi chỉ có `moveTo(x, y)`. GD14:236-421. */
class StrokeDescription internal constructor(
    private val sim: AndroidGestureSimulator,
    val x: Float,
    val y: Float,
    val startTime: Long,
    duration: Long,
    val willContinue: Boolean,
    val continuedStrokeId: Int,
) {
    val endTime: Long = startTime + duration

    init {
        // GD14:284-291: duration > 0, startTime >= 0, đường đi không âm.
        require(duration > 0) { "Duration must be positive" }
        require(startTime >= 0) { "Start time must not be negative" }
        require(x >= 0 && y >= 0) { "Path bounds must not be negative" }
    }

    /** GD14:313: id chỉ cấp sau khi mọi kiểm tra qua. */
    val id: Int = sim.nextStrokeId++

    /** GD14:368-378: chỉ nét `willContinue` mới nối được; nét mới nhận id của nét cũ làm continuedStrokeId. */
    fun continueStroke(x: Float, y: Float, startTime: Long, duration: Long, willContinue: Boolean): StrokeDescription {
        check(this.willContinue) { "Only strokes marked willContinue can be continued" }
        return StrokeDescription(sim, x, y, startTime, duration, willContinue, continuedStrokeId = id)
    }

    /** GD14:418-420. */
    internal fun hasPointForTime(time: Long) = time >= startTime && time <= endTime
}

/** Điểm chạm tại một thời điểm. GD14:428-475 (`@hide TouchPoint`). Có thể đổi giá trị, như bản gốc. */
class TouchPoint {
    var strokeId = 0
    var continuedStrokeId = 0
    var isStartOfPath = false
    var isEndOfPath = false
    var x = 0f
    var y = 0f

    fun copyFrom(o: TouchPoint) {
        strokeId = o.strokeId
        continuedStrokeId = o.continuedStrokeId
        isStartOfPath = o.isStartOfPath
        isEndOfPath = o.isEndOfPath
        x = o.x
        y = o.y
    }

    override fun toString() =
        "TouchPoint(stroke=$strokeId, continued=$continuedStrokeId, start=$isStartOfPath, end=$isEndOfPath, x=$x, y=$y)"
}

/** GD14:510-523. */
class GestureStep(val timeSinceGestureStart: Long, touchPoints: List<TouchPoint>) {
    val touchPoints: List<TouchPoint> = touchPoints.map { TouchPoint().also { c -> c.copyFrom(it) } }
    val numTouchPoints: Int get() = touchPoints.size
}

class GestureDescription private constructor(val strokes: List<StrokeDescription>) {
    /** GD14:121-134. */
    private fun getNextKeyPointAtLeast(offset: Long): Long {
        var next = Long.MAX_VALUE
        for (s in strokes) {
            if (s.startTime < next && s.startTime >= offset) next = s.startTime
            if (s.endTime < next && s.endTime >= offset) next = s.endTime
        }
        return if (next == Long.MAX_VALUE) -1L else next
    }

    /** GD14:143-163. Tọa độ làm tròn bằng `Math.round` (GD14:157-158); nét một điểm luôn đứng yên (GD14:405-409). */
    private fun getPointsForTime(time: Long): List<TouchPoint> {
        val out = ArrayList<TouchPoint>()
        for (s in strokes) {
            if (s.hasPointForTime(time)) {
                out += TouchPoint().apply {
                    strokeId = s.id
                    continuedStrokeId = s.continuedStrokeId
                    isStartOfPath = s.continuedStrokeId < 0 && time == s.startTime
                    isEndOfPath = !s.willContinue && time == s.endTime
                    x = Math.round(s.x).toFloat()
                    y = Math.round(s.y).toFloat()
                }
            }
        }
        return out
    }

    /** GD14:568-591 (`MotionEventGenerator.getGestureStepsFromGestureDescription`). */
    fun toSteps(sampleTimeMs: Int): List<GestureStep> {
        val steps = ArrayList<GestureStep>()
        var currentSize = 0
        var time = 0L
        var nextKey = getNextKeyPointAtLeast(time)
        while (nextKey >= 0) {
            time = if (currentSize == 0) nextKey else min(nextKey, time + sampleTimeMs)
            val pts = getPointsForTime(time)
            currentSize = pts.size
            steps += GestureStep(time, pts)
            nextKey = getNextKeyPointAtLeast(time + 1)
        }
        return steps
    }

    class Builder {
        private val strokes = ArrayList<StrokeDescription>()

        /** GD14:194-211: tối đa 20 nét, tổng thời lượng (mốc kết thúc muộn nhất) tối đa 60 s. */
        fun addStroke(s: StrokeDescription): Builder {
            check(strokes.size < MAX_STROKE_COUNT) {
                "Attempting to add too many strokes to a gesture. Maximum is $MAX_STROKE_COUNT, got ${strokes.size}"
            }
            strokes += s
            if (totalDuration(strokes) > MAX_GESTURE_DURATION_MS) {
                strokes.remove(s)
                throw IllegalStateException("Gesture would exceed maximum duration with new stroke")
            }
            return this
        }

        /** GD14:225-230. */
        fun build(): GestureDescription {
            check(strokes.isNotEmpty()) { "Gestures must have at least one stroke" }
            return GestureDescription(strokes.toList())
        }
    }

    companion object {
        /** GD14:43, 48. */
        const val MAX_STROKE_COUNT = 20
        const val MAX_GESTURE_DURATION_MS = 60 * 1000L

        /** GD14:167-174. */
        private fun totalDuration(paths: List<StrokeDescription>): Long =
            max(paths.maxOf { it.endTime }, 0)
    }
}

// ---------------------------------------------------------------------------------------------
// Sự kiện chạm và màn hình nhận
// ---------------------------------------------------------------------------------------------

enum class SimAction { DOWN, UP, MOVE, CANCEL, POINTER_DOWN, POINTER_UP }

data class SimPointer(val id: Int, val x: Float, val y: Float)

/** `MotionEvent` rút gọn: nguồn màn cảm ứng, một thiết bị. [actionIndex] là chỉ số con trỏ mang theo hành động. */
data class SimMotionEvent(
    val downTime: Long,
    val eventTime: Long,
    val action: SimAction,
    val actionIndex: Int,
    val pointers: List<SimPointer>,
)

/** Một lần nhấn hoặc nhả của một con trỏ, nhìn từ màn hình nhận. */
data class Transition(val timeMs: Long, val pointerId: Int, val x: Float, val y: Float, val down: Boolean)

data class DroppedEvent(val timeMs: Long, val event: SimMotionEvent, val reason: String)

/**
 * Màn hình nhận sự kiện: ngón nào đang chạm ở đâu. Chỉ áp sự kiện qua được kiểm tra của InputDispatcher.
 * [anomalies] ghi chỗ luồng sự kiện không nhất quán (ví dụ POINTER_DOWN trỏ vào con trỏ đã chạm).
 */
class ScreenModel {
    /** Con trỏ đang chạm: id -> (x, y), theo thứ tự chạm. */
    val touching = LinkedHashMap<Int, Pair<Float, Float>>()
    val received = ArrayList<Pair<Long, SimMotionEvent>>()
    val transitions = ArrayList<Transition>()
    val dropped = ArrayList<DroppedEvent>()
    val anomalies = ArrayList<ScreenAnomaly>()

    /** Các điểm đang chạm, làm tròn về số nguyên. */
    val touchedPoints: List<Pair<Int, Int>>
        get() = touching.values.map { Math.round(it.first) to Math.round(it.second) }

    /**
     * IDP14:202-225 (`validateMotionEvent`) và 147-196 (`checkMotionAction`), gọi từ `injectInputEvent` IDP14:4507.
     * Sai thì tiêm thất bại, sự kiện bị bỏ; MotionEventInjector không biết (Java không nhận kết quả).
     */
    private fun validateNative(e: SimMotionEvent): String? {
        val n = e.pointers.size
        when (e.action) {
            SimAction.DOWN, SimAction.UP -> if (n != 1) return "invalid pointer count $n"
            SimAction.MOVE -> if (n < 1) return "invalid pointer count $n"
            SimAction.CANCEL -> {}
            SimAction.POINTER_DOWN, SimAction.POINTER_UP -> {
                if (e.actionIndex < 0) return "invalid index ${e.actionIndex}"
                if (e.actionIndex >= n) return "invalid index ${e.actionIndex} for pointerCount $n"
                if (n <= 1) return "invalid pointer count $n for ${e.action}"
            }
        }
        if (n < 1 || n > MAX_POINTERS) return "Motion event has invalid pointer count $n"
        val seen = HashSet<Int>()
        for (p in e.pointers) {
            if (p.id < 0 || p.id > MAX_POINTER_ID) return "Motion event has invalid pointer id ${p.id}"
            if (!seen.add(p.id)) return "Motion event has duplicate pointer id ${p.id}"
        }
        return null
    }

    fun receive(timeMs: Long, e: SimMotionEvent) {
        val reason = validateNative(e)
        if (reason != null) {
            dropped += DroppedEvent(timeMs, e, reason)
            return
        }
        received += timeMs to e
        val ids = e.pointers.map { it.id }.toSet()
        fun expect(expected: Set<Int>) {
            if (ids != expected) anomalies += ScreenAnomaly.PointerSetMismatch(timeMs, e.action, ids, expected)
        }
        when (e.action) {
            SimAction.DOWN -> {
                if (touching.isNotEmpty()) anomalies += ScreenAnomaly.DownWhileTouching(timeMs, touching.keys.toSet())
                touching.clear()
                val p = e.pointers[0]
                touching[p.id] = p.x to p.y
                transitions += Transition(timeMs, p.id, p.x, p.y, true)
            }
            SimAction.POINTER_DOWN -> {
                val p = e.pointers[e.actionIndex]
                if (p.id in touching) {
                    anomalies += ScreenAnomaly.PointerDownOnTouching(timeMs, e.actionIndex, p.id)
                } else {
                    touching[p.id] = p.x to p.y
                    transitions += Transition(timeMs, p.id, p.x, p.y, true)
                }
                expect(touching.keys.toSet())
            }
            SimAction.MOVE -> {
                expect(touching.keys.toSet())
                for (p in e.pointers) if (p.id in touching) touching[p.id] = p.x to p.y
            }
            SimAction.POINTER_UP -> {
                val p = e.pointers[e.actionIndex]
                expect(touching.keys.toSet())
                if (touching.remove(p.id) == null) {
                    anomalies += ScreenAnomaly.PointerUpNotTouching(timeMs, p.id)
                } else {
                    transitions += Transition(timeMs, p.id, p.x, p.y, false)
                }
            }
            SimAction.UP -> {
                val p = e.pointers[0]
                if (touching.keys != setOf(p.id)) anomalies += ScreenAnomaly.UpMismatch(timeMs, p.id, touching.keys.toSet())
                touching.clear()
                transitions += Transition(timeMs, p.id, p.x, p.y, false)
            }
            SimAction.CANCEL -> touching.clear()
        }
    }

    companion object {
        /** IH14:165 `MAX_POINTERS = 16` và IH14:177 `MAX_POINTER_ID 31`. */
        const val MAX_POINTERS = 16
        const val MAX_POINTER_ID = 31
    }
}

// ---------------------------------------------------------------------------------------------
// MotionEventInjector (MEI14) + đường dẫn dispatchGesture (AS14, ASC14)
// ---------------------------------------------------------------------------------------------

/**
 * Lúc injector báo cử chỉ [sequence] hoàn thành (MEI14:176-177), kèm các điểm đang chạm trên màn ngay lúc đó,
 * trước độ trễ báo kết quả. Cử chỉ sau (nếu có) chưa tiêm sự kiện nào vì sự kiện của nó xếp sau trong hàng đợi.
 */
data class Completion(val sequence: Int, val touchedPoints: List<Pair<Int, Int>>)

/**
 * Chỗ luồng sự kiện không nhất quán với trạng thái màn. Đây là kiểm tra CHẶT HƠN Android 14: InputDispatcher
 * (IDP14:202-225) chỉ kiểm từng sự kiện riêng lẻ và vẫn cho các sự kiện dưới đây đi qua. Giữ lại vì ứng dụng
 * đọc `getPointerId(getActionIndex())` sẽ thấy ngón sai; test cần bắt lỗi đó sớm.
 */
sealed interface ScreenAnomaly {
    val timeMs: Long

    /** DOWN khi màn còn ngón đang chạm. */
    data class DownWhileTouching(override val timeMs: Long, val touching: Set<Int>) : ScreenAnomaly

    /** POINTER_DOWN mà chỉ số hành động trỏ vào con trỏ đã chạm (MEI14:456 đánh chỉ số theo vị trí trong bước). */
    data class PointerDownOnTouching(override val timeMs: Long, val actionIndex: Int, val pointerId: Int) : ScreenAnomaly

    /** Tập con trỏ trong sự kiện khác tập đang chạm theo màn. */
    data class PointerSetMismatch(
        override val timeMs: Long,
        val action: SimAction,
        val eventIds: Set<Int>,
        val touching: Set<Int>,
    ) : ScreenAnomaly

    /** POINTER_UP cho con trỏ không đang chạm. */
    data class PointerUpNotTouching(override val timeMs: Long, val pointerId: Int) : ScreenAnomaly

    /** UP của con trỏ [pointerId] nhưng màn đang chạm tập khác. */
    data class UpMismatch(override val timeMs: Long, val pointerId: Int, val touching: Set<Int>) : ScreenAnomaly
}

/**
 * Chuỗi `AccessibilityService.dispatchGesture` -> `MotionEventInjector` trên đồng hồ ảo.
 * @param sampleTimeMs AS14:1253-1269: 1000 / tần số quét; 100 nếu targetSdk ≤ Q. 16 ≈ 60 Hz.
 * @param injectLatencyMs trễ từ lúc app gọi tới lúc handler của injector nhận (binder + Handler).
 * @param resultLatencyMs trễ từ lúc injector báo tới lúc callback của app chạy (binder + executor + Handler).
 */
class AndroidGestureSimulator(
    val scheduler: VirtualScheduler = VirtualScheduler(),
    val sampleTimeMs: Int = 16,
    val injectLatencyMs: Long = DEFAULT_LATENCY_MS,
    val resultLatencyMs: Long = DEFAULT_LATENCY_MS,
) {
    internal var nextStrokeId = 0
    val screen = ScreenModel()
    val completions = ArrayList<Completion>()

    /** `false` mô phỏng dịch vụ chưa kết nối: AS14:1221-1222 trả `false`. */
    var connected = true

    // ---- trạng thái của MotionEventInjector (MEI14:69-80) ----
    private val pendingSend = ArrayList<VirtualScheduler.Task>()
    private val sequencesInProgress = ArrayList<Int>()
    private var lastTouchPoints: Array<TouchPoint>? = null
    private var numLastTouchPoints = 0
    private var downTime = 0L
    private var lastScheduledEventTime = 0L
    private val strokeIdToPointerId = LinkedHashMap<Int, Int>()

    /** Cờ "đang mở một cử chỉ chạm": MEI14:70 (`mOpenGesturesInProgress`), chỉ một nguồn nên là Boolean. */
    private var openGestureInProgress = false

    private var callbackSequence = 0
    private val callbacks = HashMap<Int, (Boolean) -> Unit>()

    /** Tạo nét mới, như `new StrokeDescription(path, startTime, duration, willContinue)` với `path.moveTo(x, y)`. */
    fun stroke(x: Float, y: Float, startTime: Long, duration: Long, willContinue: Boolean = false) =
        StrokeDescription(this, x, y, startTime, duration, willContinue, continuedStrokeId = -1)

    fun gesture(vararg strokes: StrokeDescription): GestureDescription =
        GestureDescription.Builder().also { b -> strokes.forEach { b.addStroke(it) } }.build()

    /**
     * AS14:1216-1250 (`dispatchGesture`): dựng bước, tăng số thứ tự (AS14:1229), gọi qua dịch vụ.
     * Trả số thứ tự của cử chỉ, hoặc `null` khi chưa kết nối (Android trả `false`).
     * [callback] được gọi một lần với `true` (onCompleted) hoặc `false` (onCancelled), sau độ trễ.
     * Ném lỗi ở khâu dựng (`Builder`, `StrokeDescription`) xảy ra trước hàm này, ở phía người gọi.
     */
    fun dispatchGesture(gesture: GestureDescription, callback: ((Boolean) -> Unit)?): Int? {
        if (!connected) return null
        val steps = gesture.toSteps(sampleTimeMs)
        val sequence = ++callbackSequence
        if (callback != null) callbacks[sequence] = callback
        // ASC14:456-481: tới injectEvents; injectEvents đặt message vào Handler (MEI14:107-115).
        scheduler.postAt(scheduler.nowMs + injectLatencyMs) { injectEventsMainThread(steps, sequence) }
        return sequence
    }

    /**
     * Mô phỏng chạm tay thật tới giữa lúc đang tiêm: MEI14:118-139 (`onMotionEvent`) gọi
     * `cancelAnyPendingInjectedEvents()` rồi cho sự kiện thật đi tiếp. Sự kiện thật không đổi [screen] ở đây.
     * DỄ HƠN Android ở hai điểm: (1) bản 16 với cờ motionEventInjectorCancelFix bật thì không hủy (không mô phỏng);
     * (2) Android còn cho sự kiện thật đi tiếp (MEI14:138, 310-312) nên ngón thật đang chạm làm cờ "đang mở cử chỉ"
     * bật, và cử chỉ thường kế tiếp gửi thêm một CANCEL (MEI14:212-213). Bộ giả không có ngón thật nên không
     * có CANCEL thêm này.
     */
    fun realTouch() {
        cancelAnyPendingInjectedEvents()
    }

    /** Số tin nhắn SEND_MOTION_EVENT còn chờ. */
    val pendingEventCount: Int
        get() {
            pendingSend.removeAll { it.done || it.cancelled }
            return pendingSend.size
        }

    /** Số chạm mà injector tin là còn đang giữ (mNumLastTouchPoints). */
    val injectorHeldCount: Int get() = numLastTouchPoints

    // ---- MEI14:183-235 ----
    private fun injectEventsMainThread(steps: List<GestureStep>, sequence: Int) {
        val continuing = newGestureTriesToContinueOldOne(steps)
        if (continuing) {
            if (!prepareToContinueOldGesture(steps)) {
                cancelAnyPendingInjectedEvents()
                notifyService(sequence, false)
                return
            }
        }
        if (!continuing) {
            cancelAnyPendingInjectedEvents()
            // Hủy cả cử chỉ thật còn mở (MEI14:212-213).
            cancelAnyGestureInProgress()
        }
        val currentTime = scheduler.nowMs
        val events = getMotionEventsFromGestureSteps(
            steps,
            if (sequencesInProgress.isEmpty()) currentTime else lastScheduledEventTime,
        )
        if (events.isEmpty()) {
            notifyService(sequence, false)
            return
        }
        sequencesInProgress += sequence
        for ((i, ev) in events.withIndex()) {
            val isEnd = i == events.size - 1
            lastScheduledEventTime = ev.eventTime
            pendingSend += scheduler.postAt(currentTime + max(0, ev.eventTime - currentTime)) {
                handleSendMessage(ev, isEnd)
            }
        }
    }

    /** MEI14:167-180 (`handleMessage`, nhánh MESSAGE_SEND_MOTION_EVENT). */
    private fun handleSendMessage(ev: SimMotionEvent, isEndOfSequence: Boolean) {
        sendMotionEventToNext(ev)
        if (isEndOfSequence) {
            notifyService(sequencesInProgress[0], true)
            sequencesInProgress.removeAt(0)
        }
    }

    /** MEI14:237-248. */
    private fun newGestureTriesToContinueOldOne(steps: List<GestureStep>): Boolean {
        if (steps.isEmpty()) return false
        return steps[0].touchPoints.any { !it.isStartOfPath }
    }

    /**
     * MEI14:258-304. Chú ý MEI14:295: `numContinuedStrokes++` nằm ngoài khối `if (!mIsStartOfPath)`,
     * nên nét MỚI ở bước đầu cũng được đếm như nét nối; số này phải bằng số chạm đang giữ (MEI14:298-303).
     */
    private fun prepareToContinueOldGesture(steps: List<GestureStep>): Boolean {
        val last = lastTouchPoints
        if (steps.isEmpty() || last == null || numLastTouchPoints == 0) return false
        val first = steps[0]
        var numContinued = 0
        for (tp in first.touchPoints) {
            if (!tp.isStartOfPath) {
                val continuedPointerId = strokeIdToPointerId[tp.continuedStrokeId] ?: -1
                if (continuedPointerId == -1) return false
                strokeIdToPointerId[tp.strokeId] = continuedPointerId
                val lastIdx = findPointByStrokeId(last, numLastTouchPoints, tp.continuedStrokeId)
                if (lastIdx < 0) return false
                if (last[lastIdx].isEndOfPath || last[lastIdx].x != tp.x || last[lastIdx].y != tp.y) return false
                // Đổi id nét của điểm cuối để hai cử chỉ khớp nhau (MEI14:293).
                last[lastIdx].strokeId = tp.strokeId
            }
            numContinued++
        }
        for (i in 0 until numLastTouchPoints) {
            if (!last[i].isEndOfPath) numContinued--
        }
        return numContinued == 0
    }

    /** MEI14:306-318. Cờ "đang mở" đổi theo sự kiện đã gửi, kể cả khi InputDispatcher bỏ nó. */
    private fun sendMotionEventToNext(ev: SimMotionEvent) {
        screen.receive(scheduler.nowMs, ev)
        if (ev.action == SimAction.DOWN) openGestureInProgress = true
        if (ev.action == SimAction.UP || ev.action == SimAction.CANCEL) openGestureInProgress = false
    }

    /** MEI14:320-330: CANCEL chỉ mang con trỏ đầu tiên của mảng điểm cuối (`obtainMotionEvent(..., 1)`). */
    private fun cancelAnyGestureInProgress() {
        if (openGestureInProgress) {
            val now = scheduler.nowMs
            val cancel = obtainMotionEvent(now, now, SimAction.CANCEL, 0, getLastTouchPoints(), 1)
            sendMotionEventToNext(cancel)
            openGestureInProgress = false
        }
    }

    /** MEI14:332-347. */
    private fun cancelAnyPendingInjectedEvents() {
        if (pendingEventCount > 0) {
            pendingSend.forEach { scheduler.cancel(it) }
            pendingSend.clear()
            cancelAnyGestureInProgress()
            for (i in sequencesInProgress.size - 1 downTo 0) {
                notifyService(sequencesInProgress[i], false)
                sequencesInProgress.removeAt(i)
            }
        } else if (numLastTouchPoints != 0) {
            // Cử chỉ tiêm đang chờ nối tiếp: hủy, không báo ai (cử chỉ đó đã báo xong).
            cancelAnyGestureInProgress()
        }
        numLastTouchPoints = 0
        strokeIdToPointerId.clear()
    }

    /** MEI14:349-356 rồi AS14:1271-1300, qua binder và Handler của app. */
    private fun notifyService(sequence: Int, success: Boolean) {
        if (success) completions += Completion(sequence, screen.touchedPoints)
        scheduler.postAt(scheduler.nowMs + resultLatencyMs) {
            callbacks.remove(sequence)?.invoke(success)
        }
    }

    /** MEI14:358-381. */
    private fun getMotionEventsFromGestureSteps(steps: List<GestureStep>, startTime: Long): List<SimMotionEvent> {
        val events = ArrayList<SimMotionEvent>()
        val last = getLastTouchPoints()
        for (step in steps) {
            if (step.numTouchPoints > last.size) {
                numLastTouchPoints = 0
                events.clear()
                return events
            }
            val t = startTime + step.timeSinceGestureStart
            appendMoveEventIfNeeded(events, step.touchPoints, t)
            appendUpEvents(events, step.touchPoints, t)
            appendDownEvents(events, step.touchPoints, t)
        }
        return events
    }

    /** MEI14:383-392: mảng 20 điểm, kích thước = GestureDescription.getMaxStrokeCount(). */
    private fun getLastTouchPoints(): Array<TouchPoint> =
        lastTouchPoints ?: Array(GestureDescription.MAX_STROKE_COUNT) { TouchPoint() }.also { lastTouchPoints = it }

    /** MEI14:394-413. */
    private fun appendMoveEventIfNeeded(events: MutableList<SimMotionEvent>, current: List<TouchPoint>, time: Long) {
        var moveFound = false
        val last = getLastTouchPoints()
        for (cur in current) {
            val idx = findPointByStrokeId(last, numLastTouchPoints, cur.strokeId)
            if (idx >= 0) {
                moveFound = moveFound || last[idx].x != cur.x || last[idx].y != cur.y
                last[idx].copyFrom(cur)
            }
        }
        if (moveFound) events += obtainMotionEvent(downTime, time, SimAction.MOVE, 0, last, numLastTouchPoints)
    }

    /** MEI14:415-441. */
    private fun appendUpEvents(events: MutableList<SimMotionEvent>, current: List<TouchPoint>, time: Long) {
        val last = getLastTouchPoints()
        for (cur in current) {
            if (cur.isEndOfPath) {
                val idx = findPointByStrokeId(last, numLastTouchPoints, cur.strokeId)
                if (idx < 0) continue // MEI14:424: "Should not happen"
                val action = if (numLastTouchPoints == 1) SimAction.UP else SimAction.POINTER_UP
                events += obtainMotionEvent(downTime, time, action, idx, last, numLastTouchPoints)
                for (j in idx until numLastTouchPoints - 1) last[j].copyFrom(last[j + 1])
                numLastTouchPoints--
                // Chỉ khi hết ngón mới xóa bảng id nét -> id con trỏ (MEI14:436-438).
                if (numLastTouchPoints == 0) strokeIdToPointerId.clear()
            }
        }
    }

    /**
     * MEI14:443-461. Chỉ số hành động của DOWN/POINTER_DOWN là `i`, vị trí điểm trong BƯỚC hiện tại
     * (MEI14:456), không phải vị trí trong mảng điểm cuối. Hai vị trí chỉ trùng khi nét mới đứng sau mọi nét nối.
     */
    private fun appendDownEvents(events: MutableList<SimMotionEvent>, current: List<TouchPoint>, time: Long) {
        val last = getLastTouchPoints()
        for ((i, cur) in current.withIndex()) {
            if (cur.isStartOfPath) {
                last[numLastTouchPoints++].copyFrom(cur)
                val action = if (numLastTouchPoints == 1) SimAction.DOWN else SimAction.POINTER_DOWN
                if (action == SimAction.DOWN) downTime = time
                events += obtainMotionEvent(downTime, time, action, i, last, numLastTouchPoints)
            }
        }
    }

    /** MEI14:463-495. */
    private fun obtainMotionEvent(
        downTime: Long,
        eventTime: Long,
        action: SimAction,
        actionIndex: Int,
        touchPoints: Array<TouchPoint>,
        size: Int,
    ): SimMotionEvent {
        val pointers = ArrayList<SimPointer>(size)
        for (i in 0 until size) {
            var pointerId = strokeIdToPointerId[touchPoints[i].strokeId] ?: -1
            if (pointerId == -1) {
                pointerId = getUnusedPointerId()
                strokeIdToPointerId[touchPoints[i].strokeId] = pointerId
            }
            pointers += SimPointer(pointerId, touchPoints[i].x, touchPoints[i].y)
        }
        return SimMotionEvent(downTime, eventTime, action, actionIndex, pointers)
    }

    private fun findPointByStrokeId(points: Array<TouchPoint>, size: Int, strokeId: Int): Int {
        for (i in 0 until size) if (points[i].strokeId == strokeId) return i
        return -1
    }

    /**
     * MEI14:506-516. Id nhỏ nhất chưa có trong GIÁ TRỊ của bảng nét -> con trỏ; tới 10 thì trả 10 mãi.
     * Bảng chỉ xóa khi mọi ngón đã nhả (MEI14:346, 437), nên id của ngón đã nhả vẫn bị coi là "đang dùng".
     */
    private fun getUnusedPointerId(): Int {
        val maxPointerId = 10
        var pointerId = 0
        while (strokeIdToPointerId.containsValue(pointerId)) {
            pointerId++
            if (pointerId >= maxPointerId) return maxPointerId
        }
        return pointerId
    }

    companion object {
        /** Độ trễ mặc định (ms) của tiêm và của báo kết quả. */
        const val DEFAULT_LATENCY_MS = 1L
    }
}
