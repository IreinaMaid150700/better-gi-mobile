package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import org.junit.Test

class HideUidNavigationTest : UiTestBase() {
    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    /** Trợ năng mặc định chưa bật: bật Che UID thì có cảnh báo, và nút của nó đưa về mục Thiết lập. */
    @Test fun `open setup from the warning switches to setup`() {
        val repository = SettingsRepository.get(app)
        val before = repository.hideUid.value
        try {
            launch {
                compose.onNode(isTab and hasText("AutoSkip")).performClick()
                compose.onNodeWithText("Che UID ở góc dưới bên\u00A0phải").performScrollTo().performClick()
                compose.onNodeWithText("Mở Thiết lập").performScrollTo().performClick()
                compose.onNode(isTab and hasText("Thiết lập")).assertIsSelected()
            }
        } finally {
            repository.setHideUid(before)
        }
    }
}
