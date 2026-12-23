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

    private fun showIdle(block: StartBlock?, mode: TouchTestMode = TouchTestMode.GAME): ActivityScenario<ComponentActivity> {
        val state = MutableStateFlow<TouchTestState>(TouchTestState.Idle)
        val lit = mutableStateListOf(false, false, false, false, false, false)
        return show { SkipTaleTheme { TouchTestScreen(state, lit, block, mode, {}, {}, {}, {}, {}, {}, {}) } }
    }

    @Test fun `waiting screens are shot for the designer`() {
        forEachVariant { variant ->
            shoot(showIdle(StartBlock.ACCESSIBILITY), "wait-a11y-off", variant)
            shoot(showIdle(StartBlock.ACCESSIBILITY, TouchTestMode.TAPS_AND_RANDOM), "wait-a11y-off-bai12", variant)
            shoot(showIdle(null), "wait-bai3", variant)
        }
    }

    @Test fun `part one and two result screens are shot`() {
        shootAll("result-bai12-pass", TouchTestReports.tapsRandomReport(), TouchTestMode.TAPS_AND_RANDOM)
        val invalid = TouchTestReports.tapsRandomReport(invalid = true)
        shootAll("result-bai12-invalid", invalid, TouchTestMode.TAPS_AND_RANDOM)
        assertThat(TouchTestReports.tapsRandomReport().verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(invalid.verdict).isEqualTo(Verdict.INVALID)
    }

    @Test @Config(qualifiers = "w792dp-h1400dp-port-480dpi") fun `part one and two full result lists are shot`() {
        shootAll("result-bai12-pass-full", TouchTestReports.tapsRandomReport(), TouchTestMode.TAPS_AND_RANDOM)
        shootAll("result-bai12-invalid-full", TouchTestReports.tapsRandomReport(invalid = true), TouchTestMode.TAPS_AND_RANDOM)
    }

    @Test fun `result screens are shot for the designer`() {
        shootAll("result-pass", TouchTestReports.gameReport())
        shootAll("result-pass-explained-cancel", TouchTestReports.gameReport(cancelAtMs = 610, unavoidableAtMs = 600))
        shootAll("result-game-fail", TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600))
        shootAll("result-invalid", TouchTestReports.gameReport(interruptAtMs = 500))
        val real = TouchTestReports.realReport()
        shootAll("result-real-20-24-fail", real, TouchTestMode.TAPS_AND_RANDOM)
        assertThat(real.verdict).isEqualTo(Verdict.FAILED)
        assertThat(real.systemCancelsWithoutUnavoidable).isEqualTo(158)
        assertThat(File("build/touchtest-shots/result-real-20-24-fail-light.png").exists()).isTrue()
    }

    /** Màn cao 1400 dp để thấy cả danh sách: nhóm quyết định, tiêu đề tham khảo, các dòng INFO và hai dòng tỉ lệ hủy. */
    @Test @Config(qualifiers = "w792dp-h1400dp-port-480dpi") fun `full result lists are shot on a tall screen`() {
        shootAll("result-pass-explained-cancel-full", TouchTestReports.gameReport(cancelAtMs = 610, unavoidableAtMs = 600))
        shootAll("result-game-fail-full", TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600))
        shootAll("result-invalid-full", TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600, interruptAtMs = 1000))
        assertThat(File("build/touchtest-shots/result-game-fail-full-light.png").exists()).isTrue()
    }

    @Test fun `the red line sits above the verdict title when both show`() {
        val report = TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600)
        assertThat(showSystemCanceledWarning(report)).isTrue()
        showResult(report)
        val red = app.getString(R.string.touch_test_system_canceled, report.systemCancelsWithoutUnavoidable)
        val title = app.getString(R.string.touch_test_failed)
        val redTop = compose.onNode(hasText(red)).fetchSemanticsNode().boundsInRoot.top
        val titleTop = compose.onNode(hasText(title)).fetchSemanticsNode().boundsInRoot.top
        assertThat(redTop).isLessThan(titleTop)
    }

    @Test fun `a passed verdict with an explained cancel shows no red line`() {
        val report = TouchTestReports.gameReport(cancelAtMs = 610, unavoidableAtMs = 600)
        assertThat(report.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(showSystemCanceledWarning(report)).isFalse()
        showResult(report)
        compose.onNode(hasText(app.getString(R.string.touch_test_passed))).assertExists()
        compose.onNode(hasText("giành chạm", substring = true)).assertDoesNotExist()
    }
}
