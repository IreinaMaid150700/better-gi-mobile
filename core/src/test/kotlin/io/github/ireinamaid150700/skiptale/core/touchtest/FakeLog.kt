package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange

const val MS = 1_000_000L

val LANE_POINTS = List(6) { LanePoint(200f + it * 300f, 500f) }

/** Log giả dựng trong test: mỗi lần nhấn/nhả của kịch bản là một cử chỉ một thay đổi (offset 1 ms) và một sự kiện. */
class FakeLog(val scenario: Scenario, val startNanos: Long, val injectMs: Long = 2, val handleMs: Long = 3) {
    val gestures = ArrayList<GestureRecord>()
    val touches = ArrayList<TouchRecord>()

    init {
        val held = HashSet<Int>()
        scenario.changes.forEachIndexed { i, c ->
            val sent = startNanos + c.atMs * MS
            val before = held.size
            if (c.down) held += c.lane else held -= c.lane
            gestures += GestureRecord(
                scenario.part, i.toLong() + idBase(), sent, before, held.size, 1,
                listOf(PlannedChange(c.lane, c.down, 1)), GestureOutcome.COMPLETED, sent + 8 * MS,
            )
            val event = sent + (1 + injectMs) * MS
            touches += touch(
                scenario.part, event, event + handleMs * MS,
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

val TAPS = generateTapsScenario()
