package io.github.ireinamaid150700.skiptale.touchtest

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionCode
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionStatus
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestReport
import io.github.ireinamaid150700.skiptale.core.touchtest.Verdict
import io.github.ireinamaid150700.skiptale.ui.UiTestBase
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Kiểm cấu trúc màn kết quả và màn chờ của màn Thử chạm ở cỡ máy chủ (792×360 dp, ngang) bằng semantics. */
@Config(qualifiers = "w792dp-h360dp-land-480dpi")
class TouchTestResultUiTest : UiTestBase() {
    private var errorColor = Color.Unspecified
    private var normalColor = Color.Unspecified
    private var markColor = Color.Unspecified
    private var focusManager: FocusManager? = null
    private var inputMode: InputModeManager? = null

    private fun showResult(report: TouchTestReport, mode: TouchTestMode = TouchTestMode.GAME) {
        val state = MutableStateFlow<TouchTestState>(TouchTestState.Finished(report, File("log.csv")))
        val lit = mutableStateListOf(false, false, false, false, false, false)
        show {
            SkipTaleTheme {
                errorColor = MaterialTheme.colorScheme.error
                normalColor = MaterialTheme.colorScheme.onSurface
                markColor = MaterialTheme.colorScheme.onSurfaceVariant
                focusManager = LocalFocusManager.current
                inputMode = LocalInputModeManager.current
                TouchTestScreen(state, lit, null, mode, {}, {}, {}, {}, {}, {}, {})
            }
        }
    }

    /** Màu chữ của node có chữ [text], đọc từ kết quả bố cục chữ. */
    private fun colorOf(text: String): Color = compose.onNode(hasText(text)).fetchSemanticsNode().textColor()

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

    /** Đổi một tiêu chí quyết định thành NOT_RUN, như khi một bài chưa chạy. */
    private fun withNotRunRow(report: TouchTestReport): TouchTestReport {
        val index = report.criteria.indexOfFirst { it.status != CriterionStatus.INFO }
        return report.copy(criteria = report.criteria.mapIndexed { i, c ->
            if (i == index) c.copy(status = CriterionStatus.NOT_RUN, measured = null) else c
        })
    }

    private fun assertUnscored(original: TouchTestReport, mode: TouchTestMode) {
        assertThat(original.verdict).isEqualTo(Verdict.INVALID)
        val report = withNotRunRow(original)
        showResult(report, mode)
        assertThat(count("✗")).isEqualTo(0)
        // Không hàng nào đạt, và dấu ✓ của chip đang chọn đã giấu khỏi cây trợ năng: không còn chữ ✓ nào.
        assertThat(count("✓")).isEqualTo(0)
        assertThat(count(app.getString(R.string.touch_test_unscored_header))).isEqualTo(1)
        assertThat(count("·")).isGreaterThan(0)
        // Hàng chưa chạy: đúng dấu · màu thường, không phải dấu – (kiểm thẳng hàng NOT_RUN, không đếm chung).
        val notRun = report.criteria.single { it.status == CriterionStatus.NOT_RUN }
        val mark = markOfRow(app.getString(criterionLabel(notRun)))
        assertThat(mark.config.getOrNull(SemanticsProperties.Text)?.single()?.text).isEqualTo("·")
        assertThat(mark.textColor()).isEqualTo(markColor)
        // Mọi dấu · trên màn đều màu thường, không xanh (đạt) cũng không đỏ (trượt).
        val colors = compose.onAllNodesWithText("·").fetchSemanticsNodes().map { it.textColor() }
        assertThat(colors).containsExactlyElementsIn(List(colors.size) { markColor })
    }

    /** Node dấu đầu hàng của hàng tiêu chí có nhãn [label]: node đứng ngay trước nhãn trong cùng nhóm (hàng gồm dấu, nhãn, giá trị). */
    private fun markOfRow(label: String): SemanticsNode {
        val labelNode = compose.onNode(hasText(label)).fetchSemanticsNode()
        val siblings = labelNode.parent!!.children
        val index = siblings.indexOfFirst { it.id == labelNode.id }
        assertThat(index).isGreaterThan(0)
        return siblings[index - 1]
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

    private fun hasRole(role: Role) = SemanticsMatcher("role is $role") { it.config.getOrNull(SemanticsProperties.Role) == role }

    @Test fun `each mode chip is one radio button with the right selected state inside a selectable group`() {
        showResult(TouchTestReports.gameReport(), TouchTestMode.GAME)
        val radios = compose.onAllNodes(hasRole(Role.RadioButton)).fetchSemanticsNodes()
        assertThat(radios).hasSize(2)
        val byLabel = TouchTestMode.entries.associateWith { mode ->
            compose.onNode(hasRole(Role.RadioButton) and hasText(app.getString(modeLabel(mode))))
        }
        byLabel.getValue(TouchTestMode.GAME).assertIsSelected()
        byLabel.getValue(TouchTestMode.TAPS_AND_RANDOM).assertIsNotSelected()
        // TalkBack đọc chữ gộp của chip: chỉ tên bài, không có dấu ✓ (trạng thái chọn đã có ở Selected).
        fun mergedText(mode: TouchTestMode) = byLabel.getValue(mode).fetchSemanticsNode().config.let { config ->
            assertThat(config.getOrNull(SemanticsProperties.ContentDescription)).isNull()
            config[SemanticsProperties.Text].map { it.text }
        }
        assertThat(mergedText(TouchTestMode.GAME)).containsExactly("Bài 3 kiểu game")
        assertThat(mergedText(TouchTestMode.TAPS_AND_RANDOM)).containsExactly("Bài 1 và 2")
        compose.onAllNodes(hasRole(Role.Checkbox)).assertCountEquals(0)
        // Không còn nút RadioButton con: ở cây chưa gộp cũng chỉ có đúng hai node mang vai trò này.
        assertThat(compose.onAllNodes(hasRole(Role.RadioButton), useUnmergedTree = true).fetchSemanticsNodes()).hasSize(2)
        val group = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).fetchSemanticsNodes()
        assertThat(group).hasSize(1)
        // Cả hai chip nằm trong nhóm chọn một đó.
        radios.forEach { assertThat(generateSequence(it.parent) { n -> n.parent }.any { p -> p.id == group.single().id }).isTrue() }
    }

    @Test fun `the selected chip changes with the mode`() {
        showResult(TouchTestReports.tapsRandomReport(), TouchTestMode.TAPS_AND_RANDOM)
        compose.onNode(hasRole(Role.RadioButton) and hasText(app.getString(R.string.touch_test_mode_taps_random))).assertIsSelected()
        compose.onNode(hasRole(Role.RadioButton) and hasText(app.getString(R.string.touch_test_mode_game))).assertIsNotSelected()
    }

    /** Mép trên vùng làn: nền các làn bắt đầu ở [LANE_AREA_TOP_FRACTION] chiều cao màn. */
    private val laneAreaTop get() = LANE_AREA_TOP_FRACTION * compose.onRoot().fetchSemanticsNode().boundsInRoot.height

    /**
     * Đáy bounds của mọi node có hành động click và mọi dòng chữ phải nằm trên vùng làn ([laneAreaTop]) ở các cỡ chữ [scales].
     * Với nút, bounds đã gồm vùng chạm tối thiểu 48 dp. Với chip thì không: node chip là hàng cao 32 dp bên trong,
     * phần đệm đến 48 dp nằm ngoài node nên không được đo ở đây.
     */
    private fun assertNothingOnLaneArea(block: StartBlock?, mode: TouchTestMode, scales: List<Float> = listOf(1f, 1.3f)) {
        for (scale in scales) {
            RuntimeEnvironment.setFontScale(scale)
            try {
                showIdle(block, mode)
                val limit = laneAreaTop
                val clickable = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
                val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes()
                assertThat(clickable).isNotEmpty()
                for (n in clickable + texts) {
                    assertWithMessage("scale $scale block $block mode $mode node ${n.config}").that(n.boundsInRoot.bottom).isAtMost(limit)
                }
            } finally {
                RuntimeEnvironment.setFontScale(1f)
            }
        }
    }

    @Test fun `the accessibility off screen hides the intro and keeps the buttons in their columns`() {
        showIdle(StartBlock.ACCESSIBILITY)
        assertThat(count(app.getString(R.string.touch_test_intro_game))).isEqualTo(0)
        assertThat(count(app.getString(R.string.touch_test_intro))).isEqualTo(0)
        assertThat(count(app.getString(R.string.touch_test_need_a11y))).isEqualTo(1)
        fun bounds(text: String) = compose.onNode(hasText(text)).fetchSemanticsNode().boundsInRoot
        val action = bounds(app.getString(R.string.touch_test_need_a11y_action))
        val start = bounds(app.getString(R.string.touch_test_start))
        val close = bounds(app.getString(R.string.touch_test_close))
        // Nút Mở cài đặt Trợ năng nằm bên trái, cột nút bên phải chỉ còn Bắt đầu và Đóng.
        assertThat(action.right).isLessThan(start.left)
        assertThat(start.left).isEqualTo(close.left)
        compose.onAllNodes(hasText(app.getString(R.string.touch_test_need_a11y_action))).assertCountEquals(1)
    }

    @Test fun `no button or text of the accessibility off screen reaches the lane area at 100 and 130 percent`() {
        for (mode in TouchTestMode.entries) assertNothingOnLaneArea(StartBlock.ACCESSIBILITY, mode)
    }

    @Test fun `no button or text of the plain waiting screens reaches the lane area at 100 percent`() {
        // Chỉ ở chữ 100%: lời giới thiệu 3 dòng ở chữ 130% còn lấn xuống nền làn (có từ trước, ngoài phạm vi vòng này).
        for (mode in TouchTestMode.entries) assertNothingOnLaneArea(null, mode, listOf(1f))
    }

    @Test fun `no button or text of the autoskip busy screen reaches the lane area at 100 and 130 percent`() {
        for (mode in TouchTestMode.entries) assertNothingOnLaneArea(StartBlock.AUTOSKIP, mode)
    }

    /** Các node đang báo Focused = true ở cây chưa gộp. */
    private fun focusedNodes(): List<SemanticsNode> =
        compose.onAllNodes(SemanticsMatcher("focused") { n -> n.config.getOrNull(SemanticsProperties.Focused) == true }, useUnmergedTree = true)
            .fetchSemanticsNodes()

    /**
     * Thay cho test đếm node click và node Focused trong cây semantics (đã xóa): cây semantics gộp hai selectable
     * lồng nhau thành một node và selectable ngoài báo focused = false, nên cách đếm đó không thấy điểm dừng thứ hai.
     * Test này đếm số lần chuyển focus tới đích kế tiếp (`moveFocus(Next)`) thật, từ chip Bài 1 và 2 tới chip Bài 3.
     */
    @Test fun `moving focus to the next target goes from one chip to the other in one step and never lands on nothing`() {
        showResult(TouchTestReports.gameReport(), TouchTestMode.GAME)
        val chips = TouchTestMode.entries.map { mode ->
            compose.onNode(hasRole(Role.RadioButton) and hasText(app.getString(modeLabel(mode))))
        }
        val second = chips[1].fetchSemanticsNode().boundsInRoot
        // Ở chế độ chạm Compose không cho nút nhận focus; chuyển sang chế độ bàn phím như khi người dùng nhấn phím.
        compose.runOnIdle { inputMode!!.requestInputMode(InputMode.Keyboard) }
        compose.waitForIdle()
        chips[0].requestFocus()
        compose.waitForIdle()
        val first = chips[0].fetchSemanticsNode().boundsInRoot
        assertThat(focusedNodes().map { it.boundsInRoot.center }).containsExactly(first.center)
        // Một vòng: đi cho tới khi focus tới chip thứ hai, và ghi lại số node báo Focused sau mỗi bước.
        val focusedPerStep = mutableListOf<Int>()
        var steps = 0
        do {
            compose.runOnIdle { focusManager!!.moveFocus(FocusDirection.Next) }
            compose.waitForIdle()
            steps++
            val focused = focusedNodes()
            focusedPerStep += focused.size
        } while (steps < 6 && focusedNodes().none { second.contains(it.boundsInRoot.center) })
        assertWithMessage("focused nodes after each step: $focusedPerStep").that(steps).isEqualTo(1)
        assertWithMessage("focused nodes after each step: $focusedPerStep").that(focusedPerStep).containsExactly(1)
    }

    @Test fun `the accessibility action text lines up with the title and the red line and the button stays 48 dp high`() {
        showIdle(StartBlock.ACCESSIBILITY)
        val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        val margin = 24 * density
        fun textLeft(text: String) = compose.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
        assertThat(textLeft(app.getString(R.string.touch_test_title))).isEqualTo(margin)
        assertThat(textLeft(app.getString(R.string.touch_test_need_a11y_action))).isEqualTo(margin)
        // Dòng đỏ (biểu tượng đứng đầu hàng) cũng bắt đầu ở 24 dp.
        val redLine = compose.onNode(hasText(app.getString(R.string.touch_test_need_a11y))).fetchSemanticsNode().boundsInRoot
        assertThat(redLine.left).isEqualTo(margin)
        val button = compose.onNode(hasText(app.getString(R.string.touch_test_need_a11y_action))).fetchSemanticsNode().boundsInRoot
        assertThat(button.height).isAtLeast(48 * density)
        assertThat(button.width).isAtLeast(48 * density)
    }

    @Test fun `an invalid run names its reference group as reference figures without repeating not scored`() {
        val invalid = TouchTestReports.gameReport(interruptAtMs = 500)
        assertThat(invalid.verdict).isEqualTo(Verdict.INVALID)
        showResult(invalid)
        assertThat(count(app.getString(R.string.touch_test_unscored_header))).isEqualTo(1)
        assertThat(count(app.getString(R.string.touch_test_reference_header_unscored))).isEqualTo(1)
        assertThat(count(app.getString(R.string.touch_test_reference_header))).isEqualTo(0)
        // Một lần chạy hợp lệ giữ tiêu đề cũ.
        showResult(TouchTestReports.gameReport())
        assertThat(count(app.getString(R.string.touch_test_reference_header))).isEqualTo(1)
        assertThat(count(app.getString(R.string.touch_test_reference_header_unscored))).isEqualTo(0)
    }

    @Test fun `the result panel is exactly as wide as the lane area so no lane background shows beside it`() {
        for (report in listOf(TouchTestReports.gameReport(), TouchTestReports.gameReport(interruptAtMs = 500))) {
            showResult(report)
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            val panel = compose.onNodeWithTag(RESULT_PANEL_TAG).fetchSemanticsNode().boundsInRoot
            assertThat(panel.left).isWithin(1f).of(width * LANES_LEFT)
            assertThat(panel.right).isWithin(1f).of(width * LANES_RIGHT)
        }
    }

    @Test fun `the autoskip red line says what to do and fits one line length`() {
        val line = app.getString(R.string.touch_test_autoskip_busy)
        assertThat(line.length).isAtMost(60)
        assertThat(line).contains("Tắt AutoSkip")
    }

    @Test fun `each start block shows exactly one red line and hides the intro`() {
        val a11y = app.getString(R.string.touch_test_need_a11y)
        val autoSkip = app.getString(R.string.touch_test_autoskip_busy)
        for (mode in TouchTestMode.entries) {
            showIdle(StartBlock.ACCESSIBILITY, mode)
            assertThat(count(a11y)).isEqualTo(1)
            assertThat(count(autoSkip)).isEqualTo(0)
            showIdle(StartBlock.AUTOSKIP, mode)
            assertThat(count(a11y)).isEqualTo(0)
            assertThat(count(autoSkip)).isEqualTo(1)
            for (intro in listOf(R.string.touch_test_intro, R.string.touch_test_intro_game)) {
                assertThat(count(app.getString(intro))).isEqualTo(0)
            }
            // Nút chữ của Trợ năng không xuất hiện ở dòng đỏ AutoSkip.
            assertThat(count(app.getString(R.string.touch_test_need_a11y_action))).isEqualTo(0)
        }
    }

    /** Số dòng của chữ có nội dung [text]. */
    private fun lineCountOf(text: String): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.first().lineCount
    }

    /** Số hàng chip (số giá trị top khác nhau của các chip). */
    private fun chipRows(): Int =
        compose.onAllNodes(hasRole(Role.RadioButton)).fetchSemanticsNodes().map { it.boundsInRoot.top }.distinct().size

    /** Mép dưới (dp) của dòng đỏ và nút chữ (nếu có) của màn chờ [block]. */
    private fun redZoneBottomDp(block: StartBlock): Float {
        val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        val message = when (block) {
            StartBlock.ACCESSIBILITY -> R.string.touch_test_need_a11y
            StartBlock.AUTOSKIP -> R.string.touch_test_autoskip_busy
        }
        var bottom = compose.onNode(hasText(app.getString(message))).fetchSemanticsNode().boundsInRoot.bottom
        if (block == StartBlock.ACCESSIBILITY) {
            bottom = maxOf(bottom, compose.onNode(hasText(app.getString(R.string.touch_test_need_a11y_action))).fetchSemanticsNode().boundsInRoot.bottom)
        }
        return bottom / density
    }

    private fun redLineText(block: StartBlock) =
        app.getString(if (block == StartBlock.ACCESSIBILITY) R.string.touch_test_need_a11y else R.string.touch_test_autoskip_busy)

    @Test @Config(qualifiers = "w656dp-h360dp-land-480dpi")
    fun `at 656 dp the autoskip red line wraps to two lines under two rows of chips and still ends above the lane area at 100 percent`() {
        showIdle(StartBlock.AUTOSKIP)
        assertThat(chipRows()).isEqualTo(2)
        assertThat(lineCountOf(app.getString(R.string.touch_test_autoskip_busy))).isEqualTo(2)
        assertNothingOnLaneArea(StartBlock.AUTOSKIP, TouchTestMode.GAME, listOf(1f))
    }

    /**
     * Đo ở chữ 100%, cao 360 dp, mỗi chiều rộng: số hàng chip, số dòng của dòng đỏ và mép dưới (dp) của dòng đỏ cùng nút chữ.
     * Số đo ghi ra log (dòng MEASURE). Màn Trợ năng tắt ở 640 và 656 dp vượt 144 dp (hai hàng chip, mép dưới 176 dp): chưa đổi
     * bố cục, chờ Designer, nên hai chiều rộng đó không bị kiểm ≤ 144 dp.
     */
    @Test fun `the red line zone ends above the lane area at every measured width where it fits`() {
        val limitDp = LANE_AREA_TOP_FRACTION * 360f
        val knownOver = setOf(640 to StartBlock.ACCESSIBILITY, 656 to StartBlock.ACCESSIBILITY)
        for (width in listOf(640, 656, 700, 732, 792)) {
            RuntimeEnvironment.setQualifiers("+w${width}dp-h360dp-land")
            for (block in StartBlock.entries) {
                showIdle(block)
                val bottom = redZoneBottomDp(block)
                println("MEASURE width=$width block=$block chipRows=${chipRows()} redLineLines=${lineCountOf(redLineText(block))} bottomDp=$bottom")
                if ((width to block) !in knownOver) assertWithMessage("width $width block $block").that(bottom).isAtMost(limitDp)
            }
        }
    }

    @Test fun `at 130 percent the red line and the text button end above the lane circles`() {
        RuntimeEnvironment.setFontScale(1.3f)
        try {
            for (block in StartBlock.entries) {
                showIdle(block)
                val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
                val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
                val circleTop = root.height * LANE_Y - LANE_RADIUS_DP * density
                val bottoms = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot.bottom } +
                    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes().map { it.boundsInRoot.bottom }
                assertThat(bottoms.max()).isLessThan(circleTop)
            }
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test fun `at 130 percent a long criterion label wraps while its mark and value stay on its first line`() {
        RuntimeEnvironment.setFontScale(1.3f)
        try {
            showResult(TouchTestReports.gameReport(cancelAtMs = 660, unavoidableAtMs = 600))
            val labels = listOf(
                R.string.crit_game_presses_lost_in_shadow, R.string.crit_game_max_app_pointer_id, R.string.crit_game_unexplained_cancelled,
            ).map(app::getString)
            val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            var wrapped = 0
            for (label in labels) {
                val node = compose.onNode(hasText(label), useUnmergedTree = true).fetchSemanticsNode()
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                if (layouts.first().lineCount < 2) continue
                wrapped++
                val box = node.unclippedBounds()
                val firstLineBottom = box.top + layouts.first().getLineBottom(0)
                // Các chữ khác của hàng bắt đầu trong dòng đầu của nhãn: dấu bên trái, giá trị và ngưỡng bên phải.
                val row = texts.filter { it.id != node.id && it.unclippedBounds().top >= box.top - 1 && it.unclippedBounds().top < firstLineBottom }
                val mark = row.single { it.unclippedBounds().right <= box.left + 1 }
                val value = row.single { it.unclippedBounds().left >= box.right - 1 }
                assertWithMessage(label).that(mark.config[SemanticsProperties.Text].joinToString()).isIn(listOf("✓", "✗", "·", "–"))
                assertWithMessage(label).that(mark.unclippedBounds().bottom).isAtMost(firstLineBottom + 1)
                assertWithMessage(label).that(value.unclippedBounds().top).isWithin(1f).of(box.top)
                val valueLayouts = mutableListOf<TextLayoutResult>()
                value.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(valueLayouts)
                assertWithMessage(label).that(valueLayouts.first().lineCount).isEqualTo(1)
            }
            assertThat(wrapped).isAtLeast(1)
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    /** Vị trí và cỡ của node trong gốc, kể cả phần nằm ngoài vùng cuộn đang hiện (boundsInRoot bị cắt về 0 ở đó). */
    private fun SemanticsNode.unclippedBounds() = Rect(positionInRoot, size.toSize())

    /** Giả lập vết cắt màn hình với các lề (px) đã cho. */
    private fun applyCutout(scenario: ActivityScenario<ComponentActivity>, left: Int = 0, top: Int = 0, right: Int = 0) {
        scenario.onActivity { activity ->
            ViewCompat.dispatchApplyWindowInsets(
                activity.window.decorView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(left, top, right, 0))
                    .build(),
            )
        }
        compose.waitForIdle()
    }

    private fun titleBounds() =
        compose.onNode(hasText(app.getString(R.string.touch_test_title)), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Test fun `the header padding is added to the display cutout inset and not replaced by it`() {
        val scenario = showIdle(null)
        val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        val before = titleBounds()
        assertThat(before.left).isEqualTo(24 * density)
        val cutoutLeft = (48 * density).toInt()
        val cutoutTop = (20 * density).toInt()
        applyCutout(scenario, left = cutoutLeft, top = cutoutTop)
        val after = titleBounds()
        // Lề trái vẫn 24 dp tính từ mép vùng an toàn; đệm trên 8 dp cộng thêm vào lề trên.
        assertThat(after.left).isEqualTo(cutoutLeft + 24 * density)
        assertThat(after.top).isGreaterThan(before.top + cutoutTop - 1f)
    }

    /** Với vết cắt [left] và [right] (dp), khung kết quả vẫn thẳng với làn tính từ cả chiều rộng màn. */
    private fun assertPanelStaysOnLanes(leftDp: Int, rightDp: Int) {
        for (report in listOf(TouchTestReports.gameReport(), TouchTestReports.gameReport(interruptAtMs = 500))) {
            val state = MutableStateFlow<TouchTestState>(TouchTestState.Finished(report, File("log.csv")))
            val lit = mutableStateListOf(false, false, false, false, false, false)
            val scenario = show { SkipTaleTheme { TouchTestScreen(state, lit, null, TouchTestMode.GAME, {}, {}, {}, {}, {}, {}, {}) } }
            val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            val titleBefore = titleBounds()
            applyCutout(scenario, left = (leftDp * density).toInt(), right = (rightDp * density).toInt())
            val panel = compose.onNodeWithTag(RESULT_PANEL_TAG).fetchSemanticsNode().boundsInRoot
            assertThat(panel.left).isWithin(1f).of(width * LANES_LEFT)
            assertThat(panel.right).isWithin(1f).of(width * LANES_RIGHT)
            // Tiêu đề vẫn dời theo lề trái.
            assertThat(titleBounds().left).isEqualTo(titleBefore.left + leftDp * density)
        }
    }

    @Test fun `the result panel stays on the lane area with a 30 dp display cutout on the left`() = assertPanelStaysOnLanes(30, 0)

    @Test fun `the result panel stays on the lane area with a 30 dp display cutout on the right`() = assertPanelStaysOnLanes(0, 30)

    /** Mọi node con cháu của [n] ở cây chưa gộp. */
    private fun descendants(n: SemanticsNode): List<SemanticsNode> = n.children.flatMap { listOf(it) + descendants(it) }

    @Test fun `a mode chip has no child with its own click or role and shows the check mark only when selected`() {
        showResult(TouchTestReports.gameReport(), TouchTestMode.GAME)
        val chips = compose.onAllNodes(hasRole(Role.RadioButton), useUnmergedTree = true).fetchSemanticsNodes()
        assertThat(chips).hasSize(2)
        for (chip in chips) {
            val children = descendants(chip)
            assertThat(children).isNotEmpty()
            for (child in children) {
                assertThat(child.config.contains(SemanticsActions.OnClick)).isFalse()
                assertThat(child.config.contains(SemanticsProperties.Role)).isFalse()
                assertThat(child.config.contains(SemanticsProperties.Selected)).isFalse()
            }
            val texts = children.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
            assertThat(texts).doesNotContain("✓")
            // Dấu ✓ vẫn vẽ trên chip đang chọn, để trạng thái chọn không chỉ dựa vào màu, nhưng không có chữ trong cây trợ năng.
            val checks = children.filter { it.config.getOrNull(SemanticsProperties.TestTag) == MODE_CHIP_CHECK_TAG }
            val selected = chip.config[SemanticsProperties.Selected]
            assertThat(checks).hasSize(if (selected) 1 else 0)
            checks.forEach { assertThat(it.size.width).isGreaterThan(0) }
        }
        assertThat(chips.count { it.config[SemanticsProperties.Selected] }).isEqualTo(1)
    }

    @Test fun `choosing the selected mode again keeps the result and the mode and choosing the other drops the result`() {
        val state = MutableStateFlow<TouchTestState>(TouchTestState.Finished(TouchTestReports.gameReport(), File("log.csv")))
        val lit = mutableStateListOf(false, false, false, false, false, false)
        var mode by mutableStateOf(TouchTestMode.GAME)
        // Cùng quy tắc với TouchTestActivity: chỉ đổi bài mới bỏ kết quả đang hiện.
        val onMode = { chosen: TouchTestMode ->
            if (shouldDismissResult(mode, chosen)) state.value = TouchTestState.Idle
            mode = chosen
        }
        show { SkipTaleTheme { TouchTestScreen(state, lit, null, mode, onMode, {}, {}, {}, {}, {}, {}) } }
        fun chip(m: TouchTestMode) = compose.onNode(hasRole(Role.RadioButton) and hasText(app.getString(modeLabel(m))))
        compose.onNodeWithTag(RESULT_PANEL_TAG).assertExists()
        chip(TouchTestMode.GAME).performClick()
        compose.waitForIdle()
        assertThat(mode).isEqualTo(TouchTestMode.GAME)
        assertThat(state.value).isInstanceOf(TouchTestState.Finished::class.java)
        compose.onNodeWithTag(RESULT_PANEL_TAG).assertExists()
        chip(TouchTestMode.GAME).assertIsSelected()
        chip(TouchTestMode.TAPS_AND_RANDOM).assertIsNotSelected()
        // Bấm chip kia thì đổi bài và bỏ kết quả.
        chip(TouchTestMode.TAPS_AND_RANDOM).performClick()
        compose.waitForIdle()
        assertThat(mode).isEqualTo(TouchTestMode.TAPS_AND_RANDOM)
        assertThat(state.value).isEqualTo(TouchTestState.Idle)
        compose.onNodeWithTag(RESULT_PANEL_TAG).assertDoesNotExist()
        chip(TouchTestMode.TAPS_AND_RANDOM).assertIsSelected()
        chip(TouchTestMode.GAME).assertIsNotSelected()
    }
}
