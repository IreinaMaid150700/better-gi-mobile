package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.CardTone
import io.github.ireinamaid150700.skiptale.ui.components.InfoRow
import io.github.ireinamaid150700.skiptale.ui.components.InlineMessage
import io.github.ireinamaid150700.skiptale.ui.components.LinkRow
import io.github.ireinamaid150700.skiptale.ui.components.RadioRow
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard
import io.github.ireinamaid150700.skiptale.ui.components.StatusCard
import io.github.ireinamaid150700.skiptale.ui.components.StepCard
import io.github.ireinamaid150700.skiptale.ui.components.SwitchRow
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.Assert.assertThrows
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class ComponentsTest : UiTestBase() {

    private val long = "Một dòng chữ rất dài để chắc chắn phải xuống dòng ở màn hình hẹp và cỡ chữ lớn"

    private fun SemanticsNodeInteraction.bounds() = fetchSemanticsNode().boundsInRoot

    private fun showAll(text: String = "") = show {
        SkipTaleTheme {
            ScreenColumn("Tiêu đề$text") {
                SectionCard("Thẻ$text", trailing = "1,5 giây") {
                    AppButton("Đặc$text", {})
                    AppButton("Viền$text", {}, kind = ButtonKind.OUTLINED, icon = R.drawable.ic_photo_camera)
                    AppButton("Chữ$text", {}, kind = ButtonKind.TEXT)
                    AppButton("Tải$text", {}, loading = true)
                    RadioRow("Radio$text", selected = true, onSelect = {})
                    InlineMessage("Lỗi$text")
                }
                StepCard(1, "Bước$text", "Nội dung$text", active = true)
                StatusCard(CardTone.ERROR, R.drawable.ic_status_error, "Trạng thái$text", "Mô tả$text") {
                    AppButton("Chữ trên thẻ lỗi$text", {}, kind = ButtonKind.TEXT)
                }
                SwitchRow("Công tắc$text", checked = true, onCheckedChange = {})
                LinkRow("Liên kết$text", R.drawable.ic_chevron_right, {}, subtitle = "Phụ đề$text", value = "Chưa bật")
                InfoRow("Thông tin$text", R.drawable.ic_status_idle)
            }
        }
    }

    @Test fun `touch targets and full width buttons`() {
        showAll()
        // 360dp trừ lề trang 16 và đệm thẻ 16 ở hai bên.
        listOf("Đặc", "Viền", "Chữ", "Tải").forEach {
            val bounds = compose.onNodeWithText(it).bounds()
            assertThat(bounds.height).isAtLeast(48f * PX_PER_DP)
            assertThat(bounds.width).isEqualTo(296f * PX_PER_DP)
        }
        assertThat(compose.onNodeWithText("Radio").bounds().height).isAtLeast(48f * PX_PER_DP)
        listOf("Công tắc", "Liên kết", "Thông tin").forEach {
            // Đọc size, không đọc bounds: dòng cuối có thể nằm ngoài màn hình và bị cắt trong bounds.
            assertThat(compose.onNodeWithText(it).fetchSemanticsNode().size.height).isAtLeast(56 * PX_PER_DP)
        }
    }

    @Test fun `long text is not clipped at font 130`() {
        RuntimeEnvironment.setFontScale(1.3f)
        showAll(" $long")
        assertNoClippedText()
    }

    @Test fun `clipped text is detected`() {
        show { Text(long, Modifier.width(100.dp).height(30.dp), fontSize = 16.sp) }
        assertThrows(AssertionError::class.java) { assertNoClippedText() }
        show { Text(long, Modifier.width(100.dp), fontSize = 16.sp, maxLines = 1, softWrap = false) }
        assertThrows(AssertionError::class.java) { assertNoClippedText() }
    }

    @Test fun `loading button ignores clicks`() {
        var clicks = 0
        show { SkipTaleTheme { AppButton("Đang mở…", { clicks++ }, loading = true) } }
        compose.onNodeWithText("Đang mở…").assertIsNotEnabled().performClick()
        assertThat(clicks).isEqualTo(0)
    }

    @Test fun `status card is a polite live region`() {
        showAll()
        compose.onNodeWithText("Trạng thái")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test fun `screen title is a heading`() {
        showAll()
        compose.onNodeWithText("Tiêu đề").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test fun `switch row toggles from its label`() {
        var checked by mutableStateOf(false)
        show { SkipTaleTheme { SwitchRow("Tua nhanh", checked, { checked = it }) } }
        compose.onAllNodes(isToggleable()).assertCountEquals(1)
        compose.onNodeWithText("Tua nhanh").assertIsOff().performClick().assertIsOn()
    }

    @Test fun `each row is one node`() {
        showAll()
        compose.onNodeWithText("Liên kết").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        // Phụ đề và giá trị nằm trong cùng mục với tiêu đề.
        val link = compose.onNodeWithText("Liên kết").fetchSemanticsNode().id
        assertThat(compose.onNodeWithText("Phụ đề").fetchSemanticsNode().id).isEqualTo(link)
        assertThat(compose.onNodeWithText("Chưa bật").fetchSemanticsNode().id).isEqualTo(link)
        compose.onAllNodesWithText("Radio").assertCountEquals(1)
        compose.onNodeWithText("Thông tin").assertHasNoClickAction()
    }

    @Test fun shots() = forEachVariant { variant ->
        shoot(showAll(), "components-$variant")
    }
}
