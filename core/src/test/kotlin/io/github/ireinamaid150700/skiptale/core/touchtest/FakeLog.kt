package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange

const val NS_PER_MS = 1_000_000L

/**
 * Đầu vào bộ chấm theo kiểu cũ của bài 1 và 2: cả hai kịch bản đều được lên kế hoạch, [randomEndNanos] là giờ bài 2 dừng
 * (`null` khi bài 2 chưa chạy).
 */
fun legacyInput(
    lanePoints: List<LanePoint>, tapsScenario: Scenario, randomScenario: Scenario, gestures: List<GestureRecord>,
    touches: List<TouchRecord>, interruptions: List<Interruption>, partStartNanos: Map<TouchTestPart, Long>,
    randomEndNanos: Long?, supported: Boolean, rules: List<RuleRecord> = emptyList(),
) = TouchTestInput(
    lanePoints, mapOf(TouchTestPart.TAPS to tapsScenario, TouchTestPart.RANDOM to randomScenario), gestures, touches,
    interruptions, partStartNanos, listOfNotNull(randomEndNanos?.let { TouchTestPart.RANDOM to it }).toMap(), supported, rules,
)

val LANE_POINTS = List(6) { LanePoint(200f + it * 300f, 500f) }

/**
 * Log giả dựng trong test: mỗi lần nhấn/nhả của kịch bản là một cử chỉ một thay đổi và một sự kiện. Offset như bên
 * Android: nhấn khi không làn nào giữ là 0 ms, nhấn khi đang giữ và nhả là 1 ms.
 */
class FakeLog(
    val scenario: Scenario,
    val startNanos: Long,
    val injectMs: Long = 2,
    val handleMs: Long = 3,
    val releaseInjectMs: Long = injectMs,
) {
    val gestures = ArrayList<GestureRecord>()
    val touches = ArrayList<TouchRecord>()

    init {
        val held = HashSet<Int>()
        scenario.changes.forEachIndexed { i, c ->
            val sent = startNanos + c.atMs * NS_PER_MS
            val before = held.size
            val offset = if (c.down && before == 0) 0L else 1L
            if (c.down) held += c.lane else held -= c.lane
            gestures += GestureRecord(
                scenario.part, i.toLong() + idBase(), sent, before, held.size, 1,
                listOf(PlannedChange(c.lane, c.down, offset)), GestureOutcome.COMPLETED, sent + 8 * NS_PER_MS,
            )
            val event = sent + (offset + if (c.down) injectMs else releaseInjectMs) * NS_PER_MS
            touches += touch(
                scenario.part, event, event + handleMs * NS_PER_MS,
                if (c.down) TouchAction.DOWN else TouchAction.UP, c.lane,
                if (c.down) held.size else before,
            )
        }
    }

    private fun idBase() = if (scenario.part == TouchTestPart.TAPS) 0L else 100_000L
}

fun touch(
    part: TouchTestPart?, event: Long, handled: Long, action: TouchAction, lane: Int, pointerCount: Int,
    distance: Float = 0f, deviceId: Int = ACCESSIBILITY_DEVICE_ID, toolType: Int = TOOL_TYPE_UNKNOWN,
    flags: Int = FLAG_IS_ACCESSIBILITY_EVENT,
) = TouchRecord(
    part, event, handled, action, lane, pointerCount, LANE_POINTS[lane].x, LANE_POINTS[lane].y, lane, distance,
    deviceId, toolType, flags, 1f,
)

/** Kịch bản bài 2 nhỏ: làn 0 giữ 0..400 ms; làn 1 giữ 100..300; làn 0 lại 1000..1200. */
val SMALL_RANDOM = Scenario(
    TouchTestPart.RANDOM, 1,
    listOf(
        LaneChange(0, 0, true), LaneChange(100, 1, true), LaneChange(300, 1, false), LaneChange(400, 0, false),
        LaneChange(1000, 0, true), LaneChange(1200, 0, false),
    ),
)

val GENERATED_TAPS = generateTapsScenario()

/** Dịch cả giờ sự kiện lẫn giờ xử lý của [this] đi [ms] ms (sự kiện đến muộn). */
fun TouchRecord.shifted(ms: Long) = copy(eventNanos = eventNanos + ms * NS_PER_MS, handledNanos = handledNanos + ms * NS_PER_MS)

/** Làm màn thử xử lý trễ thêm [extraMs] ms ở mọi sự kiện có chỉ số `i % every == remainder` (chẵn là DOWN, lẻ là UP). */
fun FakeLog.delayEvery(every: Int, remainder: Int, extraMs: Long) {
    for (i in touches.indices) if (i % every == remainder) {
        touches[i] = touches[i].let { it.copy(handledNanos = it.handledNanos + extraMs * NS_PER_MS) }
    }
}

/** Bài 2 nhỏ ([SMALL_RANDOM]) kết thúc ở 1200 ms; màn thử dừng sau đó thêm một chút. */
const val SMALL_RANDOM_END_AFTER_MS = 1_300L

/**
 * Bài 2 có một cử chỉ ngắt lượt: làn 0 giữ 0..2000 ms; làn 1 giữ 100..300; ở 1000 ms lô nhấn làn 2 chạm trần nên
 * ngắt lượt (nhả làn 0, nhấn lại làn 0 và nhấn làn 2 cùng mốc); làn 2 nhả ở 1200.
 */
val BREAK_RANDOM = Scenario(
    TouchTestPart.RANDOM, 1,
    listOf(
        LaneChange(0, 0, true), LaneChange(100, 1, true), LaneChange(300, 1, false), LaneChange(1000, 2, true),
        LaneChange(1200, 2, false), LaneChange(2000, 0, false),
    ),
)

/** Bài 2 nhận được sau khi dừng ở [BREAK_RANDOM_END_AFTER_MS] ms. */
const val BREAK_RANDOM_END_AFTER_MS = 2_500L

/**
 * Log của [BREAK_RANDOM] có cử chỉ ngắt lượt ở lần nhấn làn 2. [dropReDown] bỏ DOWN nhấn lại làn 0 khỏi sự kiện nhận
 * được, [dropReUp] bỏ UP nhả làn 0 của cặp ngắt, [reDownLateMs] làm DOWN nhấn lại tới trễ so với UP.
 */
fun breakLog(
    startNanos: Long,
    scenario: Scenario = BREAK_RANDOM,
    dropReDown: Boolean = false,
    dropReUp: Boolean = false,
    newPresses: Int = 2,
    reDownLateMs: Long = 0,
): FakeLog {
    val log = FakeLog(scenario, startNanos)
    val i = scenario.changes.indexOfFirst { it.lane == 2 && it.down }
    val g = log.gestures[i]
    log.gestures[i] = g.copy(
        heldBefore = 1, heldAfter = 2, strokeCount = 2, runBreak = true, newPressesInRun = newPresses,
        changes = listOf(PlannedChange(0, false, 1), PlannedChange(0, true, 1), PlannedChange(2, true, 1)),
    )
    val down2 = log.touches[i]
    val up0 = down2.copy(action = TouchAction.UP, pointerId = 0, lane = 0, x = LANE_POINTS[0].x, y = LANE_POINTS[0].y, pointerCount = 1)
    val down0 = up0.copy(action = TouchAction.DOWN).shifted(reDownLateMs)
    log.touches.addAll(i, listOfNotNull(up0.takeUnless { dropReUp }, down0.takeUnless { dropReDown }))
    return log
}

/**
 * Như [breakLog] nhưng làn 0 và làn 1 cùng giữ tiếp qua chỗ ngắt, với `pointerCount` đúng như Android tạo: UP rồi DOWN
 * trên mỗi làn giữ tiếp, cùng một `eventNanos`.
 */
val TWO_LANE_BREAK_RANDOM = Scenario(
    TouchTestPart.RANDOM, 1,
    listOf(
        LaneChange(0, 0, true), LaneChange(100, 1, true), LaneChange(1000, 2, true), LaneChange(1200, 2, false),
        LaneChange(2000, 0, false), LaneChange(2100, 1, false),
    ),
)

fun twoLaneBreakLog(startNanos: Long): FakeLog {
    val log = FakeLog(TWO_LANE_BREAK_RANDOM, startNanos)
    val i = TWO_LANE_BREAK_RANDOM.changes.indexOfFirst { it.lane == 2 && it.down }
    val g = log.gestures[i]
    log.gestures[i] = g.copy(
        heldBefore = 2, heldAfter = 3, strokeCount = 3, runBreak = true, newPressesInRun = 3,
        changes = listOf(
            PlannedChange(0, false, 1), PlannedChange(1, false, 1),
            PlannedChange(0, true, 1), PlannedChange(1, true, 1), PlannedChange(2, true, 1),
        ),
    )
    val down2 = log.touches[i]
    fun at(lane: Int, action: TouchAction, pointerCount: Int) =
        down2.copy(action = action, pointerId = lane, lane = lane, x = LANE_POINTS[lane].x, y = LANE_POINTS[lane].y, pointerCount = pointerCount)
    log.touches.removeAt(i)
    log.touches.addAll(
        i,
        listOf(
            at(0, TouchAction.UP, 2), at(1, TouchAction.UP, 1), at(0, TouchAction.DOWN, 1),
            at(1, TouchAction.DOWN, 2), at(2, TouchAction.DOWN, 3),
        ),
    )
    return log
}
