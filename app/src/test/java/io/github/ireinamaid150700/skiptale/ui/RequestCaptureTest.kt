package io.github.ireinamaid150700.skiptale.ui

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import org.junit.Test

class RequestCaptureTest : UiTestBase() {
    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    /** Nút nổi mở app đang ở mục khác: `singleTop` đưa intent vào `onNewIntent`. */
    @Test fun `new intent returns to setup and asks`() {
        AppState.setCaptureState(CaptureState.IDLE)
        launch { scenario ->
            compose.onNode(isTab and hasText("Giới thiệu")).performClick()
            scenario.onActivity {
                val launchIntent = it.intent
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
                    it, Intent(it, MainActivity::class.java).putExtra(MainActivity.EXTRA_REQUEST_CAPTURE, true),
                )
                // ActivityScenario nhận ra activity qua intent lúc mở; không trả lại thì close() chờ mãi.
                it.intent = launchIntent
            }
            compose.onNode(isTab and hasText("Thiết lập")).assertIsSelected()
            assertThat(AppState.captureState.value).isEqualTo(CaptureState.REQUESTING)
        }
    }
}
