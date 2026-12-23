package io.github.ireinamaid150700.skiptale.touchtest

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import io.github.ireinamaid150700.skiptale.core.touchtest.ACCESSIBILITY_DEVICE_ID
import io.github.ireinamaid150700.skiptale.core.touchtest.FLAG_IS_ACCESSIBILITY_EVENT
import io.github.ireinamaid150700.skiptale.core.touchtest.GestureRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.Interruption
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.RuleKind
import io.github.ireinamaid150700.skiptale.core.touchtest.RuleRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.Scenario
import io.github.ireinamaid150700.skiptale.core.touchtest.TOOL_TYPE_UNKNOWN
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchAction
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestInput
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestPart
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestReport
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestScorer
import io.github.ireinamaid150700.skiptale.core.touchtest.generateScenario
import io.github.ireinamaid150700.skiptale.ui.UiTestBase
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.zip.GZIPInputStream

/** Màu chữ của node, đọc từ kết quả bố cục chữ (node phải có chữ). */
internal fun SemanticsNode.textColor(): Color {
    val layouts = mutableListOf<TextLayoutResult>()
    config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
    return layouts.first().layoutInput.style.color
}

/** Màn chờ (Idle) của màn Thử chạm có [block] và [mode], dùng chung cho các test màn chờ. */
internal fun UiTestBase.showIdle(block: StartBlock?, mode: TouchTestMode = TouchTestMode.GAME): ActivityScenario<ComponentActivity> {
    val state = MutableStateFlow<TouchTestState>(TouchTestState.Idle)
    val lit = mutableStateListOf(false, false, false, false, false, false)
    return show { SkipTaleTheme { TouchTestScreen(state, lit, block, mode, {}, {}, {}, {}, {}, {}, {}) } }
}

/**
 * Báo cáo của bộ chấm thật dựng từ log nhỏ (tổng hợp) hoặc từ CSV thật 20:24, dùng chung cho các test màn kết quả.
 */
object TouchTestReports {
    private val g0 = 5_000_000_000_000L
    private val lanes = List(6) { LanePoint(100f + it * 100f, 500f) }

    /** Bài 3 nhỏ: làn 0 giữ 0..2000 ms, làn 1 nốt ngắn 100..150 ms. */
    private val scenario = Scenario(
        TouchTestPart.GAME, 1,
        listOf(
            LaneChange(0, 0, true, PressKind.HOLD), LaneChange(100, 1, true, PressKind.SHORT),
            LaneChange(150, 1, false), LaneChange(2000, 0, false),
        ),
    )

    private fun nanos(ms: Long) = g0 + ms * 1_000_000L

    private fun touch(atMs: Long, action: TouchAction, lane: Int, count: Int, flags: Int = FLAG_IS_ACCESSIBILITY_EVENT) = TouchRecord(
        TouchTestPart.GAME, nanos(atMs), nanos(atMs + 3), action, lane, count, lanes[lane].x, lanes[lane].y, lane, 0f,
        ACCESSIBILITY_DEVICE_ID, TOOL_TYPE_UNKNOWN, flags, 1f,
    )

    /** Báo cáo của log Bài 3 nhỏ; [cancelAtMs] thêm một sự kiện hủy hệ thống, [unavoidableAtMs] một dòng UNAVOIDABLE. */
    fun gameReport(
        cancelAtMs: Long? = null,
        unavoidableAtMs: Long? = null,
        interruptAtMs: Long? = null,
        reason: InvalidReason = InvalidReason.SCREEN_OFF,
    ): TouchTestReport {
        var held = 0
        val gestures = ArrayList<GestureRecord>()
        val touches = ArrayList<TouchRecord>()
        scenario.changes.forEachIndexed { i, c ->
            val before = held
            held += if (c.down) 1 else -1
            gestures += GestureRecord(
                TouchTestPart.GAME, i.toLong(), nanos(c.atMs), before, held, 1, listOf(PlannedChange(c.lane, c.down, 1)),
                GestureOutcome.COMPLETED, nanos(c.atMs + 8),
            )
            touches += touch(c.atMs + 2, if (c.down) TouchAction.DOWN else TouchAction.UP, c.lane, if (c.down) held else before)
        }
        cancelAtMs?.let { touches += touch(it, TouchAction.CANCEL, 1, 1, flags = 0x820) }
        val rules = listOfNotNull(
            unavoidableAtMs?.let {
                RuleRecord(TouchTestPart.GAME, nanos(it), RuleKind.UNAVOIDABLE, setOf(1), laneMs = mapOf(2 to 10L), fingersInWindow = 3)
            },
        )
        return TouchTestScorer.score(
            TouchTestInput(
                lanes, mapOf(TouchTestPart.GAME to scenario), gestures, touches.sortedBy { it.eventNanos },
                listOfNotNull(interruptAtMs?.let { Interruption(reason, nanos(it)) }),
                mapOf(TouchTestPart.GAME to nanos(0)), mapOf(TouchTestPart.GAME to nanos(2500)), true, rules,
            ),
        )
    }

    /**
     * Chấm lại log thật 20:24 (OPPO, ColorOS) ở `core/src/test/resources`: Không đạt, 158 lần hệ thống giành chạm.
     * Bộ đọc bên dưới (cùng [parse]) là bản chép rút gọn của `CsvLog` trong test của core, chỉ đọc đủ cho CSV giai đoạn 1
     * (không đọc dòng `rule`), vì test của app không dùng được test của core mà không sửa build.
     */
    fun realReport(): TouchTestReport {
        val file = File("../core/src/test/resources/touchtest/touch-test-20261222-202421.csv.gz")
        val rows = parse(GZIPInputStream(file.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) })
        fun kind(k: String) = rows.filter { it[0] == k }
        val h = kind("header").associate { it[1] to it[2] }
        fun parts(prefix: String) = TouchTestPart.entries.mapNotNull { p -> h["$prefix$p"]?.let { p to it.toLong() } }.toMap()
        val input = TouchTestInput(
            lanePoints = h.getValue("lanes").split(' ').map { p -> p.split(',').let { LanePoint(it[0].toFloat(), it[1].toFloat()) } },
            scenarios = TouchTestPart.entries.mapNotNull { p ->
                h["seed.${p.name.lowercase()}"]?.let { p to generateScenario(p, it.toLong()) }
            }.toMap(),
            gestures = kind("gesture").map { c ->
                GestureRecord(
                    TouchTestPart.valueOf(c[1]), c[2].toLong(), c[3].toLong(), c[4].toInt(), c[5].toInt(), c[6].toInt(),
                    if (c[7].isEmpty()) emptyList() else c[7].split(';').map { t ->
                        val (lane, rest) = t.split(':')
                        val (dir, offset) = rest.split('@')
                        PlannedChange(lane.toInt(), dir == "D", offset.toLong())
                    },
                    c[8].takeIf { it.isNotEmpty() }?.let { GestureOutcome.valueOf(it) }, c[9].toLongOrNull(), c[10] == "1", c[11].toInt(),
                )
            },
            touches = kind("touch").map { c ->
                TouchRecord(
                    c[1].takeIf { it.isNotEmpty() }?.let { TouchTestPart.valueOf(it) }, c[2].toLong(), c[3].toLong(),
                    TouchAction.valueOf(c[4]), c[5].toInt(), c[6].toInt(), c[7].toFloat(), c[8].toFloat(), c[9].toIntOrNull(),
                    c[10].toFloat(), c[11].toInt(), c[12].toInt(), c[13].toInt(), c[14].toFloat(),
                )
            },
            interruptions = kind("interruption").map { Interruption(InvalidReason.valueOf(it[1]), it[2].toLong()) },
            partStartNanos = parts("part.start.nanos."),
            partEndNanos = parts("part.end.nanos."),
            accessibilityFlagSupported = h.getValue("accessibility.flag.supported").toBoolean(),
        )
        return TouchTestScorer.score(input)
    }

    /** Tách CSV: ô có ngoặc kép, ngoặc kép bên trong nhân đôi. */
    private fun parse(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                quoted && ch == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && ch == '"' -> quoted = false
                quoted -> cell.append(ch)
                ch == '"' -> quoted = true
                ch == ',' -> { row.add(cell.toString()); cell.clear() }
                ch == '\n' -> { row.add(cell.toString()); cell.clear(); rows.add(row); row = ArrayList() }
                ch == '\r' -> Unit
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows
    }

    /** Các cử chỉ và sự kiện của [scenario] bắt đầu ở [startNanos], mỗi lệnh một cử chỉ và một sự kiện, đều hoàn thành. */
    private fun logOf(scenario: Scenario, startNanos: Long): Pair<List<GestureRecord>, List<TouchRecord>> {
        var held = 0
        val gestures = ArrayList<GestureRecord>()
        val touches = ArrayList<TouchRecord>()
        scenario.changes.forEachIndexed { i, c ->
            val before = held
            held += if (c.down) 1 else -1
            val at = startNanos + c.atMs * 1_000_000L
            gestures += GestureRecord(
                scenario.part, i.toLong(), at, before, held, 1, listOf(PlannedChange(c.lane, c.down, 1)),
                GestureOutcome.COMPLETED, at + 8_000_000L,
            )
            touches += TouchRecord(
                scenario.part, at + 2_000_000L, at + 5_000_000L, if (c.down) TouchAction.DOWN else TouchAction.UP, c.lane,
                if (c.down) held else before, lanes[c.lane].x, lanes[c.lane].y, c.lane, 0f, ACCESSIBILITY_DEVICE_ID,
                TOOL_TYPE_UNKNOWN, FLAG_IS_ACCESSIBILITY_EVENT, 1f,
            )
        }
        return gestures to touches
    }

    private val tapsScenario = Scenario(
        TouchTestPart.TAPS, 1,
        listOf(
            LaneChange(0, 0, true), LaneChange(30, 0, false), LaneChange(200, 1, true), LaneChange(250, 1, false),
            LaneChange(400, 2, true), LaneChange(480, 2, false),
        ),
    )

    private val randomScenario = Scenario(
        TouchTestPart.RANDOM, 1,
        listOf(
            LaneChange(0, 0, true), LaneChange(100, 1, true), LaneChange(300, 1, false), LaneChange(400, 0, false),
            LaneChange(1000, 0, true), LaneChange(1200, 0, false),
        ),
    )

    /**
     * Báo cáo Bài 1 và Bài 2 từ log nhỏ. [invalid] làm lần chạy bị ngắt ở Bài 2 (SCREEN_OFF ở 500 ms của Bài 2, Bài 2
     * mới chạy một phần); ngược lại cả hai bài chạy hết và Đạt.
     */
    fun tapsRandomReport(invalid: Boolean = false): TouchTestReport {
        val randomStart = g0 + 100_000_000_000L
        val (tg, tt) = logOf(tapsScenario, g0)
        val randomRan = if (invalid) Scenario(TouchTestPart.RANDOM, 1, randomScenario.changes.take(2)) else randomScenario
        val (rg, rt) = logOf(randomRan, randomStart)
        return TouchTestScorer.score(
            TouchTestInput(
                lanes, mapOf(TouchTestPart.TAPS to tapsScenario, TouchTestPart.RANDOM to randomScenario), tg + rg, tt + rt,
                if (invalid) listOf(Interruption(InvalidReason.SCREEN_OFF, randomStart + 150_000_000L)) else emptyList(),
                mapOf(TouchTestPart.TAPS to g0, TouchTestPart.RANDOM to randomStart),
                mapOf(TouchTestPart.TAPS to g0 + 600_000_000L, TouchTestPart.RANDOM to randomStart + (if (invalid) 150L else 1_300L) * 1_000_000L),
                true,
            ),
        )
    }
}
