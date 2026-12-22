package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange

const val NS_PER_MS = 1_000_000L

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

/** Giờ bắt đầu bài 1 và bài 2 của log giả trong test CSV, ms. */
const val CSV_TAPS_START_MS = 0L
const val CSV_RANDOM_START_MS = 2_000_000L
