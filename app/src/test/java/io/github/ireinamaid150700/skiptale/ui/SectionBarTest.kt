package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class SectionBarTest : UiTestBase() {

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun tabBounds() = compose.onAllNodes(isTab).assertCountEquals(4).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun assertTabsAbove(navBarDp: Int) = launch(navBarDp = navBarDp) {
        tabBounds().forEach { assertThat(it.bottom).isAtMost((792f - navBarDp) * PX_PER_DP) }
    }

    @Test fun `four tabs above gesture bar`() = assertTabsAbove(24)

    @Test fun `four tabs above three button bar`() = assertTabsAbove(48)

    @Test fun `title below status bar`() = launch {
        val top = compose.onAllNodesWithText("Thiết lập").fetchSemanticsNodes().minOf { it.boundsInRoot.top }
        assertThat(top).isAtLeast(40f * PX_PER_DP)
    }

    private fun assertBarHeight(fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        launch { tabBounds().forEach { assertThat(it.height).isEqualTo(80f * PX_PER_DP) } }
    }

    @Test fun `bar height at font 130`() = assertBarHeight(1.3f)

    @Test fun `bar height at font 200`() = assertBarHeight(2f)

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
