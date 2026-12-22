package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import org.junit.Test

/**
 * Chấm lại hai log thật của chủ (OPPO PKJ110, ColorOS 17) mà hệ thống Android giành chạm: không có chạm tay, không cử
 * chỉ nào bị hủy, nhưng màn thử nhận nhiều sự kiện hủy mang cờ [FLAG_CANCELED] (flags = 0x820).
 */
class SystemCancelLogTest {
    private val full = CsvLog.fromResource("touchtest/touch-test-20261222-202421.csv.gz")
    private val interrupted = CsvLog.fromResource("touchtest/touch-test-20261222-195145.csv.gz")

    /** Số sự kiện hủy (mỗi sự kiện một lần dù nhiều con trỏ) đếm thẳng từ các dòng `touch`, theo điều kiện [match] trên cờ. */
    private fun cancelEvents(log: CsvLog, part: String? = null, match: (Int) -> Boolean = { true }) =
        log.kind("touch").filter { it[4] == "CANCEL" && (part == null || it[1] == part) && match(it[13].toInt()) }
            .map { it[2] }.distinct().size

    private fun CsvLog.recordedCriterion(code: CriterionCode) = kind("criterion").single { it[1] == code.name }[4].toDouble()

    @Test fun `log with 158 cancel events has no hand touch and is not invalid`() {
        val r = TouchTestScorer.score(full.toInput())
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.invalidReason).isNull()
        assertThat(r.failedCriteria.map { it.code }).containsExactly(CriterionCode.RANDOM_NO_CANCEL_EVENTS)
    }

    @Test fun `log with 158 cancel events counts them and the system flag`() {
        val input = full.toInput()
        val r = TouchTestScorer.score(input)
        assertThat(cancelEvents(full, "RANDOM")).isEqualTo(158)
        assertThat(r.criteria.single { it.code == CriterionCode.RANDOM_NO_CANCEL_EVENTS }.measured).isEqualTo(158.0)
        assertThat(r.systemCanceledEvents).isEqualTo(158)
        assertThat(r.systemCanceledEvents).isEqualTo(cancelEvents(full) { it and FLAG_CANCELED != 0 })
        assertThat(input.touches.filter { it.action == TouchAction.CANCEL }.map { it.flags }.toSet()).containsExactly(0x820)
    }

    @Test fun `log with 158 cancel events has no cancelled gesture, so cancel events are not gesture cancels`() {
        val input = full.toInput()
        assertThat(input.gestures.count { it.outcome == GestureOutcome.CANCELLED }).isEqualTo(0)
        val r = TouchTestScorer.score(input)
        assertThat(r.cancelsByMinute.sumOf { it.count }).isEqualTo(0)
        assertThat(r.cancelsPerMinute).isEqualTo(0.0)
    }

    @Test fun `cancel events per minute of the real log add up to the file count`() {
        val r = TouchTestScorer.score(full.toInput())
        assertThat(r.cancelEventsByMinute).hasSize(10)
        assertThat(r.cancelEventsByMinute.map { it.minute }).containsExactlyElementsIn(1..10).inOrder()
        assertThat(r.cancelEventsByMinute.map { it.count }).containsExactly(14, 16, 17, 15, 20, 12, 18, 12, 17, 17).inOrder()
        val elapsedMinutes = (full.header.getValue("part.end.nanos.RANDOM").toLong() - full.header.getValue("part.start.nanos.RANDOM").toLong()) /
            (TouchTestScorer.MS_PER_MINUTE * NS_PER_MS).toDouble()
        assertThat(r.cancelEventsPerMinute).isWithin(1e-9).of(158 / elapsedMinutes)
        assertThat(r.criteria.single { it.code == CriterionCode.RANDOM_CANCEL_EVENTS_PER_MINUTE }.status).isEqualTo(CriterionStatus.INFO)
    }

    @Test fun `rescoring the real log matches what the phone recorded`() {
        val r = TouchTestScorer.score(full.toInput())
        for (code in listOf(CriterionCode.TAPS_ALL_RECEIVED, CriterionCode.RANDOM_NO_CANCELLED_GESTURES, CriterionCode.RANDOM_ORDER_MATCHES,
            CriterionCode.RANDOM_CANCELS_PER_MINUTE, CriterionCode.ANOMALY_OFF_LANE, CriterionCode.ANOMALY_EXTRA_POINTERS,
            CriterionCode.ANOMALY_UNEXPECTED_DOWN, CriterionCode.RUN_MAX_NEW_PRESSES)) {
            assertThat(r.criteria.single { it.code == code }.measured).isEqualTo(full.recordedCriterion(code))
        }
        assertThat(r.criteria.single { it.code == CriterionCode.RANDOM_RUN_BREAKS_PER_MINUTE }.measured)
            .isWithin(0.001).of(full.recordedCriterion(CriterionCode.RANDOM_RUN_BREAKS_PER_MINUTE))
        assertThat(r.runBreaksByMinute.map { it.count }).isEqualTo(full.kind("breaks_per_minute").map { it[2].toInt() })
    }

    @Test fun `interrupted log with 18 cancel events is invalid for background, not hand touch`() {
        val r = TouchTestScorer.score(interrupted.toInput())
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.BACKGROUND)
        assertThat(cancelEvents(interrupted)).isEqualTo(18)
        assertThat(r.systemCanceledEvents).isEqualTo(18)
        assertThat(r.criteria.single { it.code == CriterionCode.RANDOM_NO_CANCEL_EVENTS }.measured).isEqualTo(18.0)
        assertThat(r.cancelEventsByMinute.map { it.count }).containsExactly(14, 4).inOrder()
    }

    @Test fun `csv reader splits quoted cells and doubled quotes`() {
        val rows = CsvLog.parseCsv("a,\"x,y\",\"say \"\"hi\"\"\"\nb,,c\n")
        assertThat(rows).containsExactly(listOf("a", "x,y", "say \"hi\""), listOf("b", "", "c")).inOrder()
    }

    @Test fun `real logs have no rule rows, so every system cancel counts as without unavoidable`() {
        assertThat(full.kind("rule")).isEmpty()
        assertThat(interrupted.kind("rule")).isEmpty()
        val a = TouchTestScorer.score(full.toInput())
        val b = TouchTestScorer.score(interrupted.toInput())
        assertThat(a.criteria.single { it.code == CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE }.measured).isEqualTo(158.0)
        assertThat(b.criteria.single { it.code == CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE }.measured).isEqualTo(18.0)
        assertThat(a.verdict).isEqualTo(Verdict.FAILED)
        assertThat(a.failedCriteria.map { it.code }).containsExactly(CriterionCode.RANDOM_NO_CANCEL_EVENTS)
        assertThat(b.verdict).isEqualTo(Verdict.INVALID)
        assertThat(b.invalidReason).isEqualTo(InvalidReason.BACKGROUND)
    }
}
