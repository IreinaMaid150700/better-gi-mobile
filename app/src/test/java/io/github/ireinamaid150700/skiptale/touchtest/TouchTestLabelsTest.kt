package io.github.ireinamaid150700.skiptale.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.touchtest.Criterion
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionCode
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionStatus
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionUnit
import io.github.ireinamaid150700.skiptale.core.touchtest.FingerGroup
import io.github.ireinamaid150700.skiptale.core.touchtest.UnavoidableCancels
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestInput
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestPart
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestScorer
import org.junit.Test

class TouchTestLabelsTest {
    private fun label(code: CriterionCode, part: TouchTestPart?) =
        criterionLabel(Criterion(code, part, CriterionStatus.INFO, 0.0, null, CriterionUnit.COUNT))

    @Test fun `every criterion code has a label`() {
        for (code in CriterionCode.entries) assertThat(label(code, TouchTestPart.GAME)).isNotEqualTo(0)
    }

    @Test fun `part three criteria use part three labels`() {
        val game = CriterionCode.entries.filter { it.name.startsWith("GAME_") }
        assertThat(game).isNotEmpty()
        assertThat(game.map { label(it, TouchTestPart.GAME) }.toSet()).hasSize(game.size)
    }

    @Test fun `not run label follows the part`() {
        assertThat(label(CriterionCode.PART_NOT_RUN, TouchTestPart.GAME)).isEqualTo(R.string.crit_game_not_run)
        assertThat(label(CriterionCode.PART_NOT_RUN, TouchTestPart.RANDOM)).isEqualTo(R.string.crit_random_not_run)
        assertThat(label(CriterionCode.PART_NOT_RUN, TouchTestPart.TAPS)).isEqualTo(R.string.crit_taps_not_run)
    }

    @Test fun `system cancels without unavoidable has its own label`() {
        assertThat(label(CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE, null))
            .isEqualTo(R.string.crit_system_cancels_without_unavoidable)
    }

    @Test fun `new part three criteria use their own labels`() {
        assertThat(label(CriterionCode.GAME_UNEXPLAINED_CANCELS, TouchTestPart.GAME)).isEqualTo(R.string.crit_game_unexplained_cancels)
        assertThat(label(CriterionCode.GAME_REJECTED_GESTURES, TouchTestPart.GAME)).isEqualTo(R.string.crit_game_rejected)
        assertThat(label(CriterionCode.GAME_MAX_POINTER_ID, TouchTestPart.GAME)).isEqualTo(R.string.crit_game_max_pointer_id)
    }

    @Test fun `cancel rate text shows count and rounded percent and only 0 over 0 without cases`() {
        assertThat(cancelRateText(UnavoidableCancels(FingerGroup.THREE, 2, 1))).isEqualTo("1/2 (50%)")
        assertThat(cancelRateText(UnavoidableCancels(FingerGroup.FOUR_PLUS, 3, 1))).isEqualTo("1/3 (33%)")
        assertThat(cancelRateText(UnavoidableCancels(FingerGroup.THREE, 3, 2))).isEqualTo("2/3 (67%)")
        assertThat(cancelRateText(UnavoidableCancels(FingerGroup.THREE, 0, 0))).isEqualTo("0/0")
    }

    @Test fun `the total remaining line is hidden only while the last part of the mode runs`() {
        assertThat(isLastPart(TouchTestMode.GAME, TouchTestPart.GAME)).isTrue()
        assertThat(isLastPart(TouchTestMode.TAPS_AND_RANDOM, TouchTestPart.RANDOM)).isTrue()
        assertThat(isLastPart(TouchTestMode.TAPS_AND_RANDOM, TouchTestPart.TAPS)).isFalse()
    }

    @Test fun `criteria split into deciding and reference groups keeping order`() {
        fun c(code: CriterionCode, status: CriterionStatus) = Criterion(code, null, status, 0.0, null, CriterionUnit.COUNT)
        val list = listOf(
            c(CriterionCode.TAPS_ALL_RECEIVED, CriterionStatus.PASSED), c(CriterionCode.TAPS_MAX_LATENCY, CriterionStatus.INFO),
            c(CriterionCode.RANDOM_ORDER_MATCHES, CriterionStatus.FAILED), c(CriterionCode.GAME_ORDER_MATCHES, CriterionStatus.NOT_RUN),
            c(CriterionCode.TAPS_SLOW_COUNT, CriterionStatus.INFO),
        )
        val (deciding, reference) = splitCriteria(list)
        assertThat(deciding.map { it.code }).containsExactly(
            CriterionCode.TAPS_ALL_RECEIVED, CriterionCode.RANDOM_ORDER_MATCHES, CriterionCode.GAME_ORDER_MATCHES,
        ).inOrder()
        assertThat(reference.map { it.code }).containsExactly(CriterionCode.TAPS_MAX_LATENCY, CriterionCode.TAPS_SLOW_COUNT).inOrder()
    }

    @Test fun `decimals on screen use a comma`() {
        assertThat(decimal(12.5, 1)).isEqualTo("12,5")
        assertThat(decimal(3.14159, 2)).isEqualTo("3,14")
    }

    private fun emptyReport() = TouchTestScorer.score(
        TouchTestInput(emptyList(), emptyMap(), emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), true),
    )

    @Test fun `the red warning shows only when system cancels without an unavoidable record are counted`() {
        val base = emptyReport()
        assertThat(showSystemCanceledWarning(base.copy(systemCancelsWithoutUnavoidable = null))).isFalse()
        assertThat(showSystemCanceledWarning(base.copy(systemCancelsWithoutUnavoidable = 0, systemCanceledEvents = 5))).isFalse()
        assertThat(showSystemCanceledWarning(base.copy(systemCancelsWithoutUnavoidable = 2))).isTrue()
    }
}
