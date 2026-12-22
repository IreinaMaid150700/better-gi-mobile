package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SystemCancelsWithoutUnavoidableTest {
    private val t0 = 1_000_000_000_000L
    private val r0 = t0 + 1_000_000L * NS_PER_MS

    /** Giờ sự kiện hủy: 600 ms sau đầu bài 2. */
    private val cancelAt = r0 + 600 * NS_PER_MS

    /** Sự kiện hủy của bài 2 ở [cancelAt], mang [flags]. */
    private fun cancel(flags: Int) = touch(TouchTestPart.RANDOM, cancelAt, cancelAt + NS_PER_MS, TouchAction.CANCEL, 0, 1, flags = flags)

    private fun unavoidable(atNanos: Long, part: TouchTestPart = TouchTestPart.RANDOM) =
        RuleRecord(part, atNanos, RuleKind.UNAVOIDABLE, setOf(1), laneMs = mapOf(2 to 10L), fingersInWindow = 3)

    private fun score(cancels: List<TouchRecord>, rules: List<RuleRecord>): TouchTestReport {
        val taps = FakeLog(GENERATED_TAPS, t0)
        val random = FakeLog(SMALL_RANDOM, r0)
        return TouchTestScorer.score(
            legacyInput(
                LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM, taps.gestures + random.gestures,
                (taps.touches + random.touches + cancels).sortedBy { it.eventNanos }, emptyList(),
                mapOf(TouchTestPart.TAPS to t0, TouchTestPart.RANDOM to r0), r0 + SMALL_RANDOM_END_AFTER_MS * NS_PER_MS, true, rules,
            ),
        )
    }

    private fun TouchTestReport.measured(code: CriterionCode = CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE) =
        criteria.single { it.code == code }.measured

    private val systemCancel get() = cancel(0x820)

    @Test fun `a system cancel with an unavoidable record of the same part 100 ms before is not counted`() {
        assertThat(score(listOf(systemCancel), listOf(unavoidable(cancelAt - 100 * NS_PER_MS))).measured()).isEqualTo(0.0)
    }

    @Test fun `a record exactly 500 ms before still covers the cancel`() {
        assertThat(score(listOf(systemCancel), listOf(unavoidable(cancelAt - 500 * NS_PER_MS))).measured()).isEqualTo(0.0)
    }

    @Test fun `an unavoidable record 600 ms before does not cover the cancel`() {
        assertThat(score(listOf(systemCancel), listOf(unavoidable(cancelAt - 600 * NS_PER_MS))).measured()).isEqualTo(1.0)
    }

    @Test fun `an unavoidable record of another part does not cover the cancel`() {
        val other = unavoidable(cancelAt - 100 * NS_PER_MS, TouchTestPart.GAME)
        assertThat(score(listOf(systemCancel), listOf(other)).measured()).isEqualTo(1.0)
    }

    @Test fun `an unavoidable record after the cancel does not cover it`() {
        assertThat(score(listOf(systemCancel), listOf(unavoidable(cancelAt + 10 * NS_PER_MS))).measured()).isEqualTo(1.0)
    }

    @Test fun `other kinds of rule records do not cover the cancel`() {
        val dropped = RuleRecord(TouchTestPart.RANDOM, cancelAt - 100 * NS_PER_MS, RuleKind.DROPPED, setOf(1), holds = setOf(0, 2))
        assertThat(score(listOf(systemCancel), listOf(dropped)).measured()).isEqualTo(1.0)
    }

    @Test fun `a cancel without the system flag is not counted`() {
        assertThat(score(listOf(cancel(FLAG_IS_ACCESSIBILITY_EVENT)), emptyList()).measured()).isEqualTo(0.0)
    }

    @Test fun `a cancel with several pointers is counted once`() {
        val c = systemCancel
        assertThat(score(listOf(c, c.copy(pointerId = 1), c.copy(pointerId = 2)), emptyList()).measured()).isEqualTo(1.0)
    }

    @Test fun `no cancel event gives zero when a part ran`() {
        assertThat(score(emptyList(), emptyList()).measured()).isEqualTo(0.0)
    }

    @Test fun `no value when no part ran`() {
        val r = TouchTestScorer.score(legacyInput(LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM, emptyList(), emptyList(), emptyList(), emptyMap(), null, true))
        assertThat(r.measured()).isNull()
    }

    @Test fun `the criterion is reference only and never changes the verdict`() {
        val without = score(listOf(systemCancel), emptyList())
        val with = score(listOf(systemCancel), listOf(unavoidable(cancelAt - 100 * NS_PER_MS)))
        assertThat(without.measured()).isEqualTo(1.0)
        assertThat(with.measured()).isEqualTo(0.0)
        val criterion = without.criteria.single { it.code == CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE }
        assertThat(criterion.status).isEqualTo(CriterionStatus.INFO)
        assertThat(criterion.part).isNull()
        assertThat(without.verdict).isEqualTo(with.verdict)
        assertThat(without.failedCriteria.map { it.code }).isEqualTo(with.failedCriteria.map { it.code })
    }
}
