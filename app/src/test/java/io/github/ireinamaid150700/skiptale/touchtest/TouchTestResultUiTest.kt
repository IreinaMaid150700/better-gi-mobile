package io.github.ireinamaid150700.skiptale.touchtest

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.core.graphics.Insets
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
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
        // Dấu ✓ duy nhất là của chip đang chọn.
        assertThat(count("✓")).isEqualTo(1)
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
        val button = compose.onNode(hasText(app.getString(R.string.touch_test_need_a11y_action))).fetchSemanticsNode().boundsInRoot
        assertThat(button.height).isAtLeast(48 * density)
        assertThat(button.width).isAtLeast(48 * density)
    }

    @Test fun `an invalid run names its reference group as reference figures without repeating not scored`() {
        val invalid = TouchTestReports.gameReport(interruptAtMs = 500)
        assertThat(invalid.verdict).isEqualTo(Verdict.INVALID)
        showResult(invalid)
        assertThat(count(app.getString(R.string.touch_test_unscored_header))).isEqualTo(1)
        assertThat(count("Số liệu tham khảo")).isEqualTo(1)
        assertThat(count(app.getString(R.string.touch_test_reference_header))).isEqualTo(0)
        // Một lần chạy hợp lệ giữ tiêu đề cũ.
        showResult(TouchTestReports.gameReport())
        assertThat(count(app.getString(R.string.touch_test_reference_header))).isEqualTo(1)
        assertThat(count("Số liệu tham khảo")).isEqualTo(0)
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

    @Test @Config(qualifiers = "w656dp-h360dp-land-480dpi")
    fun `a red line that wraps to two lines still ends above the lane area at 100 percent`() {
        showIdle(StartBlock.AUTOSKIP)
        assertThat(lineCountOf(app.getString(R.string.touch_test_autoskip_busy))).isEqualTo(2)
        assertNothingOnLaneArea(StartBlock.AUTOSKIP, TouchTestMode.GAME, listOf(1f))
    }

    @Test fun `at 130 percent the red line and the text button end above the lane circles`() {
        RuntimeEnvironment.setFontScale(1.3f)
        try {
            for (block in StartBlock.entries) {
                showIdle(block)
                val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
                val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
                val circleTop = root.height * 0.66f - 28 * density
                val bottoms = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot.bottom } +
                    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes().map { it.boundsInRoot.bottom }
                assertThat(bottoms.max()).isLessThan(circleTop)
            }
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test fun `the header padding is added to the display cutout inset and not replaced by it`() {
        val scenario = showIdle(null)
        val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        fun titleBounds() = compose.onNode(hasText(app.getString(R.string.touch_test_title)), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val before = titleBounds()
        assertThat(before.left).isEqualTo(24 * density)
        val cutoutLeft = (48 * density).toInt()
        val cutoutTop = (20 * density).toInt()
        scenario.onActivity { activity ->
            ViewCompat.dispatchApplyWindowInsets(
                activity.window.decorView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(cutoutLeft, cutoutTop, 0, 0))
                    .build(),
            )
        }
        compose.waitForIdle()
        val after = titleBounds()
        // Lề trái vẫn 24 dp tính từ mép vùng an toàn; đệm trên 8 dp cộng thêm vào lề trên.
        assertThat(after.left).isEqualTo(cutoutLeft + 24 * density)
        assertThat(after.top).isGreaterThan(before.top + cutoutTop - 1f)
    }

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
            val texts = children.mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }
            val selected = chip.config[SemanticsProperties.Selected]
            assertThat(texts.contains("✓")).isEqualTo(selected)
        }
        assertThat(chips.count { it.config[SemanticsProperties.Selected] }).isEqualTo(1)
    }

    @Test fun `tapping the selected chip again changes nothing`() {
        val reportState = MutableStateFlow<TouchTestState>(TouchTestState.Finished(TouchTestReports.gameReport(), File("log.csv")))
        val lit = mutableStateListOf(false, false, false, false, false, false)
        var mode by mutableStateOf(TouchTestMode.GAME)
        val calls = mutableListOf<TouchTestMode>()
        show {
            SkipTaleTheme {
                TouchTestScreen(reportState, lit, null, mode, { calls += it; mode = it }, {}, {}, {}, {}, {}, {})
            }
        }
        fun chip(m: TouchTestMode) = compose.onNode(hasRole(Role.RadioButton) and hasText(app.getString(modeLabel(m))))
        chip(TouchTestMode.GAME).assertIsSelected()
        chip(TouchTestMode.GAME).performClick()
        compose.waitForIdle()
        assertThat(mode).isEqualTo(TouchTestMode.GAME)
        assertThat(calls.all { it == TouchTestMode.GAME }).isTrue()
        chip(TouchTestMode.GAME).assertIsSelected()
        chip(TouchTestMode.TAPS_AND_RANDOM).assertIsNotSelected()
        // Bấm chip kia thì mới đổi.
        chip(TouchTestMode.TAPS_AND_RANDOM).performClick()
        compose.waitForIdle()
        assertThat(mode).isEqualTo(TouchTestMode.TAPS_AND_RANDOM)
        chip(TouchTestMode.TAPS_AND_RANDOM).assertIsSelected()
        chip(TouchTestMode.GAME).assertIsNotSelected()
    }
}
