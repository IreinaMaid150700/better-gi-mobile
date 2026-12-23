package io.github.ireinamaid150700.skiptale.touchtest

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.R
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
    private fun showResult(report: TouchTestReport, mode: TouchTestMode = TouchTestMode.GAME) {
        val state = MutableStateFlow<TouchTestState>(TouchTestState.Finished(report, File("log.csv")))
        val lit = mutableStateListOf(false, false, false, false, false, false)
        show { SkipTaleTheme { TouchTestScreen(state, lit, null, mode, {}, {}, {}, {}, {}, {}, {}) } }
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
}
