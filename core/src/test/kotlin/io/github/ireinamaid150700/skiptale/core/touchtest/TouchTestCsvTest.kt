package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import org.junit.Test

/** Giờ bắt đầu bài 1 của log giả, ms. */
private const val CSV_TAPS_START_MS = 0L

/** Giờ bắt đầu bài 2 của log giả, ms. */
private const val CSV_RANDOM_START_MS = 2_000_000L

/** Bài 3 nhỏ cho test CSV: một nốt giữ ở làn 0 và một nốt ngắn ở làn 1. */
private val GAME_CSV_SCENARIO = Scenario(
    TouchTestPart.GAME, 1,
    listOf(
        LaneChange(0, 0, true, PressKind.HOLD),
        LaneChange(100, 1, true, PressKind.SHORT),
        LaneChange(150, 1, false),
        LaneChange(500, 0, false),
    ),
)

class TouchTestCsvTest {
    private fun write(header: List<Pair<String, String>>): List<String> {
        val taps = FakeLog(GENERATED_TAPS, CSV_TAPS_START_MS * NS_PER_MS)
        val random = FakeLog(SMALL_RANDOM, CSV_RANDOM_START_MS * NS_PER_MS)
        val gestures = (taps.gestures.take(2) + random.gestures.take(1)).toMutableList()
        gestures[0] = gestures[0].copy(
            changes = listOf(PlannedChange(0, true, 1), PlannedChange(2, false, 31)), outcome = GestureOutcome.CANCELLED,
        )
        val touches = taps.touches.take(3) + random.touches.take(1)
        val report = TouchTestScorer.score(
            legacyInput(LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM, taps.gestures + random.gestures, taps.touches + random.touches,
                emptyList(),
                mapOf(TouchTestPart.TAPS to CSV_TAPS_START_MS * NS_PER_MS, TouchTestPart.RANDOM to CSV_RANDOM_START_MS * NS_PER_MS),
                (CSV_RANDOM_START_MS + SMALL_RANDOM_END_AFTER_MS) * NS_PER_MS, true),
        )
        val sb = StringBuilder()
        writeTouchTestCsv(
            sb, header,
            listOf(RefreshRateSample(RefreshPhase.START, 10L, 120f), RefreshRateSample(RefreshPhase.END, 20L, 60f)),
            gestures, touches, listOf(Interruption(InvalidReason.SCREEN_OFF, 99L)), report,
        )
        return sb.toString().split('\n').filter { it.isNotEmpty() }
    }

    private fun List<String>.kind(k: String) = filter { it.substringBefore(',') == k }

    @Test fun `every row type is present and first column is the type`() {
        val rows = write(listOf("device" to "Pixel", "seed" to "20261222"))
        for (k in listOf("header", "refresh", "gesture", "touch", "interruption", "cancels_per_minute", "criterion", "verdict")) {
            assertThat(rows.kind(k)).isNotEmpty()
        }
        assertThat(rows.kind("header")).containsExactly("header,device,Pixel", "header,seed,20261222").inOrder()
        assertThat(rows.kind("refresh")).containsExactly("refresh,START,10,120.0", "refresh,END,20,60.0").inOrder()
        assertThat(rows.kind("gesture")).hasSize(3)
        assertThat(rows.kind("touch")).hasSize(4)
        assertThat(rows.kind("interruption")).containsExactly("interruption,SCREEN_OFF,99")
        assertThat(rows.kind("cancels_per_minute")).isNotEmpty()
        assertThat(rows.kind("latency").map { it.split(',')[1] })
            .containsAtLeast("all", "press", "release", "hold_30_press", "hold_80_release", "send_to_inject", "inject_to_handled")
        assertThat(rows.kind("verdict").single()).isEqualTo("verdict,PASSED_ON_TEST_SCREEN,,")
    }

    @Test fun `one taps_level row for every hold level`() {
        val rows = write(emptyList()).kind("taps_level")
        assertThat(rows).containsExactly("taps_level,30,334,334", "taps_level,50,333,333", "taps_level,80,333,333").inOrder()
    }

    @Test fun `one cancels_per_minute row for each minute of part two`() {
        val rows = write(emptyList()).kind("cancels_per_minute")
        assertThat(rows).containsExactly("cancels_per_minute,1,0")
    }

    @Test fun `one cancel_events_per_minute row for each minute of part two`() {
        assertThat(write(emptyList()).kind("cancel_events_per_minute")).containsExactly("cancel_events_per_minute,1,0")
    }

    @Test fun `system_canceled_events row is written before the verdict`() {
        val rows = write(emptyList())
        assertThat(rows.kind("system_canceled_events")).containsExactly("system_canceled_events,0")
        assertThat(rows.indexOfFirst { it.startsWith("system_canceled_events") }).isLessThan(rows.indexOfFirst { it.startsWith("verdict") })
    }

    @Test fun `criterion row of system cancels without unavoidable is written as a general reference count`() {
        assertThat(write(emptyList()).kind("criterion")).contains("criterion,SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE,,INFO,0,,COUNT")
    }

    @Test fun `gesture row carries changes outcome and result`() {
        val g = write(emptyList()).kind("gesture").first()
        assertThat(g).startsWith("gesture,TAPS,0,500000000,0,1,1,0:D@1;2:U@31,CANCELLED,508000000")
    }

    @Test fun `gesture row ends with the planned send time, empty when there is none, and reads back`() {
        val g = GestureRecord(
            TouchTestPart.GAME, 7, 1_005_000_000, 0, 1, 1, listOf(PlannedChange(0, true, 0)), GestureOutcome.COMPLETED,
            1_010_000_000, dueNanos = 1_000_000_000,
        )
        val sb = StringBuilder()
        writeTouchTestCsv(sb, emptyList(), emptyList(), listOf(g, g.copy(id = 8, dueNanos = null)), emptyList(), emptyList(),
            TouchTestScorer.score(legacyInput(LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM, emptyList(), emptyList(), emptyList(), emptyMap(), null, true)))
        val rows = sb.toString().split('\n').filter { it.startsWith("gesture,") }
        assertThat(rows[0]).endsWith(",0,0,1000000000")
        assertThat(rows[1]).endsWith(",0,0,")
        val back = CsvLog(CsvLog.parseCsv(rows.joinToString("\n")))
        assertThat(back.kind("gesture").map { back.gesture(it).dueNanos }).containsExactly(1_000_000_000L, null).inOrder()
    }

    @Test fun `touch row has every field`() {
        val t = write(emptyList()).kind("touch").first()
        // part,eventNanos,handledNanos,action,pointerId,pointerCount,x,y,lane,distancePx,deviceId,toolType,flags,pressure
        assertThat(t.split(',')).hasSize(15)
        assertThat(t).endsWith(",-1,0,2048,1.0")
    }

    @Test fun `criterion rows summarise the report`() {
        val c = write(emptyList()).kind("criterion")
        assertThat(c).contains("criterion,TAPS_PRESS_P95,TAPS,PASSED,5,40,MS")
        assertThat(c).contains("criterion,ANOMALY_OFF_LANE,,PASSED,0,0,COUNT")
    }

    @Test fun `commas quotes and newlines are escaped`() {
        val rows = write(listOf("note" to "a,b", "q" to "say \"hi\"", "x" to "l1\nl2"))
        assertThat(rows.kind("header").take(2)).containsExactly("header,note,\"a,b\"", "header,q,\"say \"\"hi\"\"\"").inOrder()
        val sb = StringBuilder()
        // Dòng có xuống dòng nằm trong ngoặc kép nên cắt theo '\n' không đủ; kiểm trực tiếp.
        writeTouchTestCsv(sb, listOf("x" to "l1\nl2"), emptyList(), emptyList(), emptyList(), emptyList(),
            TouchTestScorer.score(legacyInput(LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM, emptyList(), emptyList(), emptyList(), emptyMap(), null, true)))
        assertThat(sb.toString()).startsWith("header,x,\"l1\nl2\"\n")
    }

    @Test fun `gesture row has runBreak and newPressesInRun and breaks are listed per minute`() {
        val r0 = CSV_RANDOM_START_MS * NS_PER_MS
        val log = breakLog(r0, newPresses = 2)
        val report = TouchTestScorer.score(
            legacyInput(
                LANE_POINTS, GENERATED_TAPS, BREAK_RANDOM, log.gestures, log.touches, emptyList(),
                mapOf(TouchTestPart.RANDOM to r0), r0 + BREAK_RANDOM_END_AFTER_MS * NS_PER_MS, true,
            ),
        )
        val sb = StringBuilder()
        writeTouchTestCsv(sb, emptyList(), emptyList(), log.gestures, log.touches, emptyList(), report)
        val rows = sb.toString().split('\n').filter { it.startsWith("gesture,") }
        assertThat(rows[3]).contains("0:U@1;0:D@1;2:D@1")
        assertThat(rows[3]).endsWith(",1,2,")
        assertThat(rows[0]).endsWith(",0,0,")
        assertThat(sb.toString()).contains("\nbreaks_per_minute,1,1\n")
        assertThat(sb.toString()).contains("criterion,RUN_MAX_NEW_PRESSES,,INFO,2,,COUNT")
    }

    private val allRules = listOf(
        RuleRecord(TouchTestPart.GAME, 1_000L, RuleKind.EARLY_RELEASE, setOf(1, 4), laneMs = mapOf(1 to 34L, 4 to 41L)),
        RuleRecord(TouchTestPart.GAME, 2_000L, RuleKind.UNAVOIDABLE, setOf(2), laneMs = mapOf(0 to 12L), fingersInWindow = 3),
        RuleRecord(TouchTestPart.GAME, 3_000L, RuleKind.DROPPED, setOf(3, 5), holds = setOf(0, 1)),
        RuleRecord(TouchTestPart.RANDOM, 4_000L, RuleKind.DELAYED, setOf(2), laneMs = mapOf(2 to 18L), delayMs = 18L),
        RuleRecord(TouchTestPart.GAME, 5_000L, RuleKind.RISKY, setOf(4), laneMs = mapOf(1 to 7L), oldestAgeMs = 612L),
    )

    private fun writeWithRules(): List<String> {
        val log = FakeLog(GAME_CSV_SCENARIO, 0L)
        val input = TouchTestInput(
            LANE_POINTS, mapOf(TouchTestPart.GAME to GAME_CSV_SCENARIO), log.gestures, log.touches, emptyList(),
            mapOf(TouchTestPart.GAME to 0L), mapOf(TouchTestPart.GAME to 1_000 * NS_PER_MS), true, allRules,
        )
        val sb = StringBuilder()
        val header = listOf(
            "lanes" to LANE_POINTS.joinToString(" ") { "${it.x},${it.y}" }, "accessibility.flag.supported" to "true",
            "seed.game" to "1", "part.start.nanos.GAME" to "0", "part.end.nanos.GAME" to (1_000 * NS_PER_MS).toString(),
        )
        writeTouchTestCsv(sb, header, emptyList(), log.gestures, log.touches, emptyList(), TouchTestScorer.score(input), allRules)
        return sb.toString().split('\n').filter { it.isNotEmpty() }
    }

    @Test fun `rule rows are written for all five kinds with empty cells for missing values`() {
        assertThat(writeWithRules().kind("rule")).containsExactly(
            "rule,GAME,1000,EARLY_RELEASE,1;4,1:34;4:41,,,,",
            "rule,GAME,2000,UNAVOIDABLE,2,0:12,,3,,",
            "rule,GAME,3000,DROPPED,3;5,,0;1,,,",
            "rule,RANDOM,4000,DELAYED,2,2:18,,,18,",
            "rule,GAME,5000,RISKY,4,1:7,,,,612",
        ).inOrder()
    }

    @Test fun `rule rows are read back into the same records`() {
        val log = CsvLog(CsvLog.parseCsv(writeWithRules().joinToString("\n", postfix = "\n")))
        assertThat(log.toInput().rules).containsExactlyElementsIn(allRules).inOrder()
        assertThat(log.toInput().scenarios.keys).containsExactly(TouchTestPart.GAME)
    }

    @Test fun `a log without rule rows reads back with no rules`() {
        assertThat(CsvLog.fromResource("touchtest/touch-test-20261222-202421.csv.gz").toInput().rules).isEmpty()
    }
}
