package io.github.ireinamaid150700.skiptale.touchtest

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.hasText
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.R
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
import io.github.ireinamaid150700.skiptale.core.touchtest.Verdict
import io.github.ireinamaid150700.skiptale.core.touchtest.generateScenario
import io.github.ireinamaid150700.skiptale.ui.UiTestBase
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Dựng màn kết quả của màn Thử chạm ở cỡ máy chủ (792×360 dp, ngang) từ báo cáo của bộ chấm thật, chụp ra
 * `app/build/touchtest-shots/<tên>-<biến thể>.png` cho Designer và QA, và kiểm vị trí dòng đỏ so với tiêu đề.
 */
@Config(qualifiers = "w792dp-h360dp-land-480dpi")
class TouchTestResultShotsTest : UiTestBase() {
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
    private fun gameReport(cancelAtMs: Long? = null, unavoidableAtMs: Long? = null, interruptAtMs: Long? = null): TouchTestReport {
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
                listOfNotNull(interruptAtMs?.let { Interruption(InvalidReason.SCREEN_OFF, nanos(it)) }),
                mapOf(TouchTestPart.GAME to nanos(0)), mapOf(TouchTestPart.GAME to nanos(2500)), true, rules,
            ),
        )
    }

    /**
     * Chấm lại log thật 20:24 (OPPO, ColorOS) ở `core/src/test/resources`: Không đạt, 158 lần hệ thống giành chạm.
     * Bộ đọc bên dưới (cùng [parse]) là bản chép rút gọn của `CsvLog` trong test của core, chỉ đọc đủ cho CSV giai đoạn 1
     * (không đọc dòng `rule`), vì test của app không dùng được test của core mà không sửa build.
     */
    private fun realReport(): TouchTestReport {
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

    private fun showResult(report: TouchTestReport, mode: TouchTestMode = TouchTestMode.GAME): ActivityScenario<ComponentActivity> {
        val state = MutableStateFlow<TouchTestState>(TouchTestState.Finished(report, File("log.csv")))
        val lit = mutableStateListOf(false, false, false, false, false, false)
        return show {
            SkipTaleTheme {
                TouchTestScreen(state, lit, null, mode, {}, {}, {}, {}, {}, {}, {})
            }
        }
    }

    private fun shoot(scenario: ActivityScenario<ComponentActivity>, name: String, variant: String) {
        compose.waitForIdle()
        scenario.onActivity { activity ->
            val file = File("build/touchtest-shots/$name-$variant.png").apply { parentFile?.mkdirs() }
            file.outputStream().use { activity.window.decorView.drawToBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun shootAll(name: String, report: TouchTestReport, mode: TouchTestMode = TouchTestMode.GAME) {
        forEachVariant { variant -> shoot(showResult(report, mode), name, variant) }
    }

    @Test fun `result screens are shot for the designer`() {
        shootAll("result-pass", gameReport())
        shootAll("result-pass-explained-cancel", gameReport(cancelAtMs = 610, unavoidableAtMs = 600))
        shootAll("result-game-fail", gameReport(cancelAtMs = 660, unavoidableAtMs = 600))
        shootAll("result-invalid", gameReport(interruptAtMs = 500))
        val real = realReport()
        shootAll("result-real-20-24-fail", real, TouchTestMode.TAPS_AND_RANDOM)
        assertThat(real.verdict).isEqualTo(Verdict.FAILED)
        assertThat(real.systemCancelsWithoutUnavoidable).isEqualTo(158)
        assertThat(File("build/touchtest-shots/result-real-20-24-fail-light.png").exists()).isTrue()
    }

    /** Màn cao 1400 dp để thấy cả danh sách: nhóm quyết định, tiêu đề tham khảo, các dòng INFO và hai dòng tỉ lệ hủy. */
    @Test @Config(qualifiers = "w792dp-h1400dp-port-480dpi") fun `full result lists are shot on a tall screen`() {
        shootAll("result-pass-explained-cancel-full", gameReport(cancelAtMs = 610, unavoidableAtMs = 600))
        shootAll("result-game-fail-full", gameReport(cancelAtMs = 660, unavoidableAtMs = 600))
        assertThat(File("build/touchtest-shots/result-game-fail-full-light.png").exists()).isTrue()
    }

    @Test fun `the red line sits above the verdict title when both show`() {
        val report = gameReport(cancelAtMs = 660, unavoidableAtMs = 600)
        assertThat(showSystemCanceledWarning(report)).isTrue()
        showResult(report)
        val red = app.getString(R.string.touch_test_system_canceled, report.systemCancelsWithoutUnavoidable)
        val title = app.getString(R.string.touch_test_failed)
        val redTop = compose.onNode(hasText(red)).fetchSemanticsNode().boundsInRoot.top
        val titleTop = compose.onNode(hasText(title)).fetchSemanticsNode().boundsInRoot.top
        assertThat(redTop).isLessThan(titleTop)
    }

    @Test fun `a passed verdict with an explained cancel shows no red line`() {
        val report = gameReport(cancelAtMs = 610, unavoidableAtMs = 600)
        assertThat(report.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(showSystemCanceledWarning(report)).isFalse()
        showResult(report)
        compose.onNode(hasText(app.getString(R.string.touch_test_passed))).assertExists()
        compose.onNode(hasText("giành chạm", substring = true)).assertDoesNotExist()
    }
}
