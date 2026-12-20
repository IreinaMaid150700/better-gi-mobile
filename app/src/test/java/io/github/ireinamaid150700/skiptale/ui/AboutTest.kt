package io.github.ireinamaid150700.skiptale.ui

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.BuildConfig
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

class AboutTest : UiTestBase() {

    private val openFailed = "Không mở được trang web"

    private fun launchAbout(block: (ActivityScenario<MainActivity>) -> Unit) = launch {
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("Giới thiệu")).performClick()
        block(it)
    }

    @Test fun `risk comes before the version`() = launchAbout {
        val risk = compose.onNodeWithText("Dùng có rủi ro").fetchSemanticsNode().boundsInRoot
        val version = compose.onNodeWithText("Phiên bản ${BuildConfig.VERSION_NAME}").fetchSemanticsNode().boundsInRoot
        assertThat(risk.bottom).isLessThan(version.top)
    }

    @Test fun `link opens the BetterGI page`() = launchAbout { scenario ->
        compose.onNodeWithText("Mở trang BetterGI").performClick()
        scenario.onActivity {
            val intent = shadowOf(it).nextStartedActivity
            assertThat(intent.action).isEqualTo(Intent.ACTION_VIEW)
            assertThat(intent.dataString).isEqualTo("https://github.com/babalae/better-genshin-impact")
        }
        compose.onAllNodesWithText(openFailed).assertCountEquals(0)
    }

    @Test fun `no browser shows a message instead of crashing`() {
        shadowOf(app).checkActivities(true)
        launchAbout {
            compose.onNodeWithText("Mở trang BetterGI").performClick()
            compose.onNodeWithText(openFailed).assertExists()
        }
    }

    @Test fun `no clipped text at font 130`() {
        RuntimeEnvironment.setFontScale(1.3f)
        launchAbout { assertNoClippedText() }
    }

    @Test fun shots() = forEachVariant { variant -> launchAbout { shoot(it, "about-$variant") } }
}
