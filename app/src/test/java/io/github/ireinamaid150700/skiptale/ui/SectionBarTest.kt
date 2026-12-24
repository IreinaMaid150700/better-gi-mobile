package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class SectionBarTest : UiTestBase() {

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun tabBounds() = compose.onAllNodes(isTab).assertCountEquals(5).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun assertTabsAbove(navBarDp: Int) = launch(navBarDp = navBarDp) {
        tabBounds().forEach { assertThat(it.bottom).isAtMost((792f - navBarDp) * PX_PER_DP) }
    }

    @Test fun `five tabs above gesture bar`() = assertTabsAbove(24)

    @Test fun `five tabs above three button bar`() = assertTabsAbove(48)

    @Test fun `title below status bar`() = launch {
        val title = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        val top = compose.onNode(title).fetchSemanticsNode().boundsInRoot.top
        assertThat(top).isAtLeast(40f * PX_PER_DP)
    }

    /**
     * Với 5 mục, một nhãn có thể xuống 2 dòng ở chữ 130% (đặc tả Designer mục 1), nên menu cao hơn 80dp một chút. Không mục nào
     * cao quá [maxDp], và không chữ nào bị cắt.
     */
    private fun assertBarHeight(fontScale: Float, maxDp: Int) {
        RuntimeEnvironment.setFontScale(fontScale)
        launch {
            val heights = tabBounds().map { it.height }
            assertThat(heights.min()).isAtLeast(80f * PX_PER_DP)
            assertThat(heights.max()).isAtMost(maxDp.toFloat() * PX_PER_DP)
            assertNoClippedText()
        }
    }

    @Test fun `bar height at font 100`() = assertBarHeight(1f, 80)

    @Test fun `bar height at font 130`() = assertBarHeight(1.3f, 88)

    @Test fun `bar height at font 200`() = assertBarHeight(2f, 88)

    @Test fun `music tab sits between autoskip and diagnostics`() = launch {
        val labels = compose.onAllNodes(isTab).fetchSemanticsNodes().map {
            it.config[SemanticsProperties.Text].joinToString("") { t -> t.text }
        }
        assertThat(labels).containsExactly("Thiết lập", "AutoSkip", "千音雅集", "Chẩn đoán", "Giới thiệu").inOrder()
    }

    @Test fun `setup is the default section`() = launch {
        compose.onNode(isTab and hasText("Thiết lập")).assertIsSelected()
    }

    @Test fun `section survives recreate`() = launch { scenario ->
        compose.onNode(isTab and hasText("Chẩn đoán")).performClick()
        scenario.recreate()
        compose.onNode(isTab and hasText("Chẩn đoán")).assertIsSelected()
    }

    @Test fun `autoskip tab has short label`() = launch {
        compose.onNode(isTab and hasText("AutoSkip")).performClick().assertIsSelected()
    }

    @Test fun shots() = forEachVariant { variant -> launch { shoot(it, "nav-$variant") } }
}
