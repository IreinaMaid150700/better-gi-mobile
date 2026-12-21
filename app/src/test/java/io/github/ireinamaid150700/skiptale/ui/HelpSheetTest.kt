package io.github.ireinamaid150700.skiptale.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.permission.ACCESSIBILITY_GRACE_MS
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

class HelpSheetTest : UiTestBase() {

    private val title = "Không bật được Trợ năng?"
    private val link = "Không bật được? Xem\u00A0cách\u00A0sửa"

    @Before fun resetSession() {
        HelpSession.openedSettings = false
        HelpSession.autoShown = false
        setAccessibilityInSettings(false)
        setNotificationsEnabled(false)
    }

    private fun assertSheet(visible: Boolean) =
        compose.onAllNodesWithText(title).assertCountEquals(if (visible) 1 else 0)

    private fun ActivityScenario<MainActivity>.leaveAndReturn() {
        moveToState(Lifecycle.State.CREATED)
        moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    private fun ActivityScenario<MainActivity>.visitAccessibilitySettings() {
        compose.onNodeWithText("Mở cài đặt Trợ năng").performClick()
        onActivity {
            assertThat(shadowOf(it).nextStartedActivity.action).isEqualTo(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
        leaveAndReturn()
    }

    private fun dismiss() {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
    }

    @Test fun `opens by itself once when accessibility stays off`() = launch { scenario ->
        scenario.visitAccessibilitySettings()
        assertSheet(visible = true)
        dismiss()
        assertSheet(visible = false)
        scenario.visitAccessibilitySettings()
        assertSheet(visible = false)
    }

    @Test fun `does not open when the user only left the app`() = launch { scenario ->
        scenario.leaveAndReturn()
        assertSheet(visible = false)
    }

    /** S3 bảo "Tắt SkipTale rồi bật lại": quay về lúc mới tắt xong không phải là bị Android chặn. */
    @Test fun `does not open after turning a dead service off`() {
        setAccessibilityInSettings(true)
        launch { scenario ->
            ShadowLooper.idleMainLooper(ACCESSIBILITY_GRACE_MS, TimeUnit.MILLISECONDS)
            compose.waitForIdle()
            compose.onNodeWithText("Mở cài đặt Trợ năng").performClick()
            setAccessibilityInSettings(false)
            scenario.leaveAndReturn()
            assertSheet(visible = false)
        }
    }

    @Test fun `link always opens the sheet`() = launch {
        HelpSession.autoShown = true
        compose.onNodeWithText(link).performClick()
        assertSheet(visible = true)
    }

    @Test fun `sheet survives recreate`() = launch { scenario ->
        compose.onNodeWithText(link).performClick()
        scenario.recreate()
        compose.waitForIdle()
        assertSheet(visible = true)
    }

    @Test fun `closes when accessibility is turned on`() = launch { scenario ->
        compose.onNodeWithText(link).performClick()
        setAccessibilityInSettings(true)
        scenario.leaveAndReturn()
        assertSheet(visible = false)
    }

    @Test fun `closes when the service connects`() = launch {
        compose.onNodeWithText(link).performClick()
        AppState.accessibilityConnected.value = true
        compose.waitForIdle()
        assertSheet(visible = false)
    }

    @Test fun `buttons do what they say`() {
        val calls = mutableListOf<String>()
        show { SkipTaleTheme { HelpSheetContent({ calls += "info" }, { calls += "accessibility" }) } }
        compose.onNodeWithText("Mở thông tin ứng dụng").performClick()
        compose.onNodeWithText("Mở cài đặt Trợ năng").performClick()
        assertThat(calls).containsExactly("info", "accessibility").inOrder()
    }

    @Test fun `last button is reachable at font 130`() {
        RuntimeEnvironment.setFontScale(1.3f)
        // Thấp hơn nội dung, để chắc chắn phải cuộn.
        show { SkipTaleTheme { Box(Modifier.height(400.dp)) { HelpSheetContent({}, {}) } } }
        assertNoClippedText()
        compose.onNodeWithText("Mở cài đặt Trợ năng").performScrollTo().assertIsDisplayed()
    }

    /** Bảng nằm ở cửa sổ riêng: vẽ cửa sổ đó đè lên ảnh activity. */
    @Test fun shots() = forEachVariant { variant ->
        launch { scenario ->
            compose.onNodeWithText(link).performClick()
            compose.waitForIdle()
            scenario.onActivity { activity ->
                val shot = activity.window.decorView.drawToBitmap().copy(Bitmap.Config.ARGB_8888, true)
                val dialog = ShadowDialog.getLatestDialog().window!!.decorView
                Canvas(shot).drawBitmap(dialog.drawToBitmap(), 0f, 0f, null)
                File("build/shots").mkdirs()
                File("build/shots/help-$variant.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }
}
