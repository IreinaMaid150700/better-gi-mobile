package io.github.ireinamaid150700.skiptale.touchtest

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionCode
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestReport
import io.github.ireinamaid150700.skiptale.core.touchtest.Verdict
import io.github.ireinamaid150700.skiptale.ui.UiTestBase
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File

/** Kiểm cấu trúc màn kết quả và màn chờ của màn Thử chạm ở cỡ máy chủ (792×360 dp, ngang) bằng semantics. */
@Config(qualifiers = "w792dp-h360dp-land-480dpi")
class TouchTestResultUiTest : UiTestBase() {
    private var errorColor = Color.Unspecified
    private var normalColor = Color.Unspecified

    private fun showResult(report: TouchTestReport, mode: TouchTestMode = TouchTestMode.GAME) {
        val state = MutableStateFlow<TouchTestState>(TouchTestState.Finished(report, File("log.csv")))
        val lit = mutableStateListOf(false, false, false, false, false, false)
        show {
            SkipTaleTheme {
                errorColor = MaterialTheme.colorScheme.error
                normalColor = MaterialTheme.colorScheme.onSurface
                TouchTestScreen(state, lit, null, mode, {}, {}, {}, {}, {}, {}, {})
            }
        }
    }

    /** Màu chữ của node có chữ [text], đọc từ kết quả bố cục chữ. */
    private fun colorOf(text: String): Color {
        val node = compose.onNode(hasText(text)).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.first().layoutInput.style.color
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test fun `every invalid game run shows exactly one dodge not scored line`() {
        val line = app.getString(R.string.touch_test_dodge_not_scored)
        assertThat(line).isEqualTo("Luật né: không tính (lần chạy bị gián đoạn)")
        for (reason in InvalidReason.entries) {
            val report = TouchTestReports.gameReport(interruptAtMs = 500, reason = reason)
            assertThat(report.verdict).isEqualTo(Verdict.INVALID)
            showResult(report)
            assertThat(count(line)).isEqualTo(1)
            assertThat(count(app.getString(R.string.touch_test_dodge_passed))).isEqualTo(0)
        }
    }

    @Test fun `an invalid game run with a failing cancel still shows the dodge not scored line once`() {
        val report = TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600, interruptAtMs = 1000)
        assertThat(report.verdict).isEqualTo(Verdict.INVALID)
        showResult(report)
        assertThat(count(app.getString(R.string.touch_test_dodge_not_scored))).isEqualTo(1)
    }

    private fun assertUnscored(report: TouchTestReport, mode: TouchTestMode) {
        assertThat(report.verdict).isEqualTo(Verdict.INVALID)
        showResult(report, mode)
        assertThat(count("✗")).isEqualTo(0)
        // Dấu ✓ duy nhất là của chip đang chọn.
        assertThat(count("✓")).isEqualTo(1)
        assertThat(count(app.getString(R.string.touch_test_unscored_header))).isEqualTo(1)
        assertThat(count("·")).isGreaterThan(0)
    }

    @Test fun `an invalid game run has no pass or fail marks and a header for the unscored figures`() {
        assertUnscored(TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600, interruptAtMs = 1000), TouchTestMode.GAME)
        assertUnscored(TouchTestReports.gameReport(interruptAtMs = 500), TouchTestMode.GAME)
    }

    @Test fun `an invalid part one and two run has no pass or fail marks and a header for the unscored figures`() {
        assertUnscored(TouchTestReports.tapsRandomReport(invalid = true), TouchTestMode.TAPS_AND_RANDOM)
    }

    @Test fun `a valid run keeps its marks and has no unscored header`() {
        showResult(TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600))
        assertThat(count("✗")).isGreaterThan(0)
        assertThat(count(app.getString(R.string.touch_test_unscored_header))).isEqualTo(0)
    }

    private val systemCancelLabel get() = app.getString(R.string.crit_system_cancels_without_unavoidable)

    @Test fun `the reference row of system cancels at places the app thought avoidable is gone`() {
        showResult(TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600))
        assertThat(count(systemCancelLabel)).isEqualTo(0)
        // Hàng quyết định tương ứng vẫn còn.
        assertThat(count(app.getString(R.string.crit_game_unexplained_cancels))).isEqualTo(1)
        // Số trong báo cáo và tiêu chí vẫn còn nguyên.
        val report = TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600)
        assertThat(report.systemCancelsWithoutUnavoidable).isEqualTo(1)
        assertThat(report.criteria.any { it.code == CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE }).isTrue()
    }

    @Test fun `the system cancel line is red only when the matching decision row fails`() {
        val failing = TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600)
        assertThat(dodgeCancelsIsError(failing)).isTrue()
        showResult(failing)
        val unexplained = app.getString(R.string.touch_test_dodge_cancels_unexplained, 1, 1)
        assertThat(colorOf(unexplained)).isEqualTo(errorColor)

        val explained = TouchTestReports.gameReport(cancelAtMs = 610, unavoidableAtMs = 600)
        assertThat(dodgeCancelsIsError(explained)).isFalse()
        showResult(explained)
        val line = app.getString(R.string.touch_test_dodge_cancels_explained, 1)
        assertThat(colorOf(line)).isNotEqualTo(errorColor)
        assertThat(colorOf(line)).isAnyOf(normalColor, Color.Unspecified)
    }

    @Test fun `the system cancel line is not red on an invalid run whose decision row shows a dot`() {
        val invalid = TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600, interruptAtMs = 1000)
        assertThat(dodgeCancelsIsError(invalid)).isFalse()
        showResult(invalid)
        assertThat(colorOf(app.getString(R.string.touch_test_dodge_cancels_unexplained, 1, 1))).isNotEqualTo(errorColor)
    }
}
