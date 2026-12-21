package io.github.ireinamaid150700.skiptale.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.home.HomeState
import io.github.ireinamaid150700.skiptale.core.home.SecondaryRow
import io.github.ireinamaid150700.skiptale.permission.ACCESSIBILITY_GRACE_MS
import io.github.ireinamaid150700.skiptale.permission.PermissionReader
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

class SetupSectionTest : UiTestBase() {

    private val calls = mutableListOf<String>()
    private val actions = SetupActions(
        openAccessibility = { calls += "accessibility" },
        openHelp = { calls += "help" },
        start = { calls += "start" },
        stop = { calls += "stop" },
        openDiagnostics = { calls += "diagnostics" },
        askNotifications = { calls += "ask" },
        openNotificationSettings = { calls += "settings" },
    )

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private val lead = "Còn 2 bước để tự tua hội thoại Genshin"
    private val stop = "Dừng chia sẻ màn hình"

    private fun setup(
        home: HomeState,
        secondary: SecondaryRow? = null,
        sharing: Boolean = false,
        showHelpLink: Boolean = true,
    ) = show { SkipTaleTheme { SetupSection(SetupUiState(home, secondary, sharing, showHelpLink), actions) } }

    private fun assertShown(vararg texts: String) = texts.forEach { compose.onNodeWithText(it).assertExists() }

    private fun assertAbsent(vararg texts: String) =
        texts.forEach { compose.onAllNodesWithText(it).assertCountEquals(0) }

    private fun assertButtons(vararg expected: Pair<String, String>) {
        compose.onAllNodes(isButton).assertCountEquals(expected.size)
        calls.clear()
        expected.forEach { compose.onNodeWithText(it.first).performClick() }
        assertThat(calls).containsExactlyElementsIn(expected.map { it.second }).inOrder()
    }

    @Test fun `S1 needs accessibility`() {
        setup(HomeState.NEED_ACCESSIBILITY)
        assertShown("SkipTale", lead, "Bật Trợ năng", "Chia sẻ màn hình", "Làm sau bước 1")
        assertAbsent("Bắt đầu", stop)
        assertButtons("Mở cài đặt Trợ năng" to "accessibility", "Không bật được? Xem\u00A0cách\u00A0sửa" to "help")
    }

    @Test fun `S1 while sharing can still stop`() {
        setup(HomeState.NEED_ACCESSIBILITY, sharing = true)
        assertShown("Đang chia sẻ màn hình")
        assertAbsent(lead, "Làm sau bước 1")
        compose.onNodeWithText(stop).performClick()
        assertThat(calls).containsExactly("stop")
    }

    @Test fun `S1 hides the help link before Android 13`() {
        setup(HomeState.NEED_ACCESSIBILITY, showHelpLink = false)
        assertAbsent("Không bật được? Xem\u00A0cách\u00A0sửa")
    }

    @Test fun `S3 accessibility not responding`() {
        setup(HomeState.ACCESSIBILITY_NOT_RESPONDING)
        assertShown("Trợ năng không phản hồi")
        assertButtons("Mở cài đặt Trợ năng" to "accessibility")
        setup(HomeState.ACCESSIBILITY_NOT_RESPONDING, sharing = true)
        assertButtons("Mở cài đặt Trợ năng" to "accessibility", stop to "stop")
    }

    @Test fun `S4 ready`() {
        setup(HomeState.READY)
        assertShown("Đang tắt", "Khi Android hỏi, hãy chọn chia sẻ toàn bộ màn\u00A0hình.")
        assertAbsent(lead)
        assertButtons("Bắt đầu" to "start")
    }

    @Test fun `S5 starting`() {
        setup(HomeState.STARTING)
        assertShown("Đang khởi động")
        compose.onNodeWithText("Đang mở…").assertIsNotEnabled().performClick()
        assertThat(calls).isEmpty()
    }

    @Test fun `S6 auto skip off`() {
        setup(HomeState.AUTO_SKIP_OFF, SecondaryRow.ALL_GRANTED, sharing = true)
        assertShown("Sẵn sàng")
        assertButtons(stop to "stop")
    }

    @Test fun `S7 auto skip on`() {
        setup(HomeState.AUTO_SKIP_ON, SecondaryRow.ALL_GRANTED, sharing = true)
        assertShown("Tự tua đang bật")
        assertButtons(stop to "stop")
    }

    @Test fun `S8 refused`() {
        setup(HomeState.CAPTURE_REFUSED)
        assertShown("Chưa chia sẻ màn hình")
        assertButtons("Thử lại" to "start")
    }

    @Test fun `S9 failed`() {
        setup(HomeState.START_FAILED)
        assertShown("Không khởi động được")
        assertButtons("Thử lại" to "start", "Mở Chẩn đoán" to "diagnostics")
    }

    @Test fun `S10 stopped by system`() {
        setup(HomeState.STOPPED_BY_SYSTEM)
        assertShown("Đã dừng chia sẻ màn hình")
        assertButtons("Bắt đầu lại" to "start")
    }

    @Test fun `notification rows are clickable`() {
        setup(HomeState.READY, SecondaryRow.ASK_NOTIFICATIONS)
        assertShown("Để dừng nhanh từ thanh thông báo", "Chưa bật")
        compose.onNodeWithText("Thông báo").performClick()
        setup(HomeState.READY, SecondaryRow.NOTIFICATIONS_BLOCKED)
        assertShown("Bật trong cài đặt của máy", "Đã chặn")
        compose.onNodeWithText("Thông báo").performClick()
        assertThat(calls).containsExactly("ask", "settings").inOrder()
    }

    @Test fun `all granted row is not clickable`() {
        setup(HomeState.READY, SecondaryRow.ALL_GRANTED)
        compose.onNodeWithText("Quyền: đã đủ").assertHasNoClickAction()
    }

    // ---- Qua MainActivity: nối dữ liệu, vị trí nút, ảnh ----

    private class Case(
        val code: String,
        val mainButton: String,
        val capture: CaptureState = CaptureState.IDLE,
        val enabled: Boolean = true,
        val connected: Boolean = true,
        val autoSkip: Boolean = false,
        val notifications: Boolean = true,
        val asked: Boolean = false,
    )

    private val cases = listOf(
        Case("s1", "Mở cài đặt Trợ năng", enabled = false, connected = false, notifications = false),
        Case("s1-sharing", "Mở cài đặt Trợ năng", CaptureState.RUNNING, enabled = false, connected = false, notifications = false),
        Case("s3", "Mở cài đặt Trợ năng", connected = false, notifications = false),
        Case("s3-sharing", "Mở cài đặt Trợ năng", CaptureState.RUNNING, connected = false, notifications = false),
        Case("s4", "Bắt đầu"),
        Case("s4-notifications-off", "Bắt đầu", notifications = false),
        Case("s4-notifications-blocked", "Bắt đầu", notifications = false, asked = true),
        Case("s5", "Đang mở…", CaptureState.STARTING),
        Case("s6", stop, CaptureState.RUNNING),
        Case("s7", stop, CaptureState.RUNNING, autoSkip = true),
        Case("s8", "Thử lại", CaptureState.REFUSED),
        Case("s9", "Thử lại", CaptureState.START_FAILED),
        Case("s10", "Bắt đầu lại", CaptureState.STOPPED_BY_SYSTEM),
    )

    private fun launchCase(case: Case, block: (ActivityScenario<MainActivity>) -> Unit) {
        setAccessibilityInSettings(case.enabled)
        setNotificationsEnabled(case.notifications)
        app.getSharedPreferences("ui_state", 0).edit().clear().commit()
        if (case.asked) PermissionReader(app).markNotificationsAsked()
        AppState.accessibilityConnected.value = case.connected
        AppState.setCaptureState(case.capture)
        AppState.autoSkipEnabled.value = case.autoSkip
        launch { scenario ->
            if (case.enabled && !case.connected) {
                ShadowLooper.idleMainLooper(ACCESSIBILITY_GRACE_MS, TimeUnit.MILLISECONDS)
                compose.waitForIdle()
            }
            block(scenario)
        }
    }

    private fun mainButtonBottom(case: Case) =
        compose.onNode(isButton and hasText(case.mainButton)).fetchSemanticsNode().boundsInRoot.bottom

    @Test fun `main button is above the menu without scrolling`() = cases.forEach { case ->
        launchCase(case) {
            assertWithMessage(case.code).that(mainButtonBottom(case)).isAtMost((792f - 24 - 80) * PX_PER_DP)
        }
    }

    @Test fun `no clipped text at font 130`() {
        RuntimeEnvironment.setFontScale(1.3f)
        cases.forEach { case ->
            launchCase(case) {
                assertNoClippedText()
                compose.onNode(isButton and hasText(case.mainButton)).performScrollTo()
            }
        }
    }

    @Test fun `failed start leads to diagnostics`() =
        launchCase(cases.single { it.code == "s9" }) {
            compose.onNodeWithText("Mở Chẩn đoán").performClick()
            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("Chẩn đoán"))
                .assertIsSelected()
        }

    /** Vùng liveRegion chỉ đọc lại khi chính node đó đổi chữ; thay node mới thì TalkBack im lặng. */
    @Test fun `status card keeps its node when the state changes`() {
        var home by mutableStateOf(HomeState.AUTO_SKIP_OFF)
        show { SkipTaleTheme { SetupSection(SetupUiState(home, null, sharing = true, showHelpLink = true), actions) } }
        val before = compose.onNodeWithText("Sẵn sàng").fetchSemanticsNode().id
        home = HomeState.AUTO_SKIP_ON
        assertThat(compose.onNodeWithText("Tự tua đang bật").fetchSemanticsNode().id).isEqualTo(before)
        home = HomeState.STOPPED_BY_SYSTEM
        assertThat(compose.onNodeWithText("Đã dừng chia sẻ màn hình").fetchSemanticsNode().id).isEqualTo(before)
    }

    @Test fun `blocked notifications fall back to app info`() {
        // Chỉ khai trang thông tin ứng dụng: máy giả này không có màn cài đặt thông báo.
        val appInfo = ComponentName("com.android.settings", "AppInfo")
        shadowOf(app.packageManager).addActivityIfNotPresent(appInfo)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            appInfo,
            IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("package")
            },
        )
        shadowOf(app).checkActivities(true)
        launchCase(cases.single { it.code == "s4-notifications-blocked" }) { scenario ->
            compose.onNodeWithText("Thông báo").performClick()
            scenario.onActivity {
                assertThat(shadowOf(it).nextStartedActivity.action).isEqualTo(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            }
        }
    }

    @Test fun `bubble toggle changes the card at once`() =
        launchCase(cases.single { it.code == "s6" }) {
            AppState.autoSkipEnabled.value = true
            compose.waitForIdle()
            compose.onNodeWithText("Tự tua đang bật").assertExists()
        }

    @Test fun shots() = forEachVariant { variant ->
        cases.forEach { case ->
            withSpinners {
                launchCase(case) {
                    compose.mainClock.advanceTimeBy(700)
                    shoot(it, "setup-${case.code}-$variant")
                }
            }
        }
    }
}
