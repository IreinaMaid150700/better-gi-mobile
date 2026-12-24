package io.github.ireinamaid150700.skiptale.ui

import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Màn 360×792dp, 1dp = 3px, trên Android 16. Dùng [Application] thường để không nạp OpenCV cho Android. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h792dp-port-480dpi")
abstract class UiTestBase {

    @get:Rule
    val compose = createEmptyComposeRule()

    protected val app: Application get() = ApplicationProvider.getApplicationContext()

    private var contentScenario: ActivityScenario<ComponentActivity>? = null

    /** [AppState] sống theo tiến trình, nên phải trả về mặc định giữa các test. */
    @Before
    fun resetAppState() {
        AppState.setCaptureState(CaptureState.IDLE)
        AppState.autoSkipEnabled.value = false
        AppState.accessibilityConnected.value = false
    }

    @After
    fun closeContent() {
        closeShown()
        resetAppState()
    }

    private fun closeShown() {
        contentScenario?.close()
        contentScenario = null
    }

    /** Bật hoặc tắt SkipTale trong cài đặt Trợ năng của máy; không nối dịch vụ. */
    fun setAccessibilityInSettings(enabled: Boolean) {
        val name = ComponentName(app, SkipTaleAccessibilityService::class.java).flattenToShortString()
        Settings.Secure.putString(
            app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (enabled) name else "",
        )
    }

    fun setNotificationsEnabled(enabled: Boolean) =
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(enabled)

    /** Mở [MainActivity] với thanh hệ thống giả lập. */
    fun launch(statusBarDp: Int = 40, navBarDp: Int = 24, block: (ActivityScenario<MainActivity>) -> Unit) {
        closeShown()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            applyInsets(scenario, statusBarDp, navBarDp)
            block(scenario)
        }
    }

    fun applyInsets(scenario: ActivityScenario<out ComponentActivity>, statusBarDp: Int = 40, navBarDp: Int = 24) {
        scenario.onActivity { activity ->
            ViewCompat.dispatchApplyWindowInsets(
                activity.window.decorView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarDp * PX_PER_DP, 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navBarDp * PX_PER_DP))
                    .build(),
            )
        }
        compose.waitForIdle()
    }

    /** Hiện [content] trong một activity trống, để test từng thành phần. */
    fun show(content: @Composable () -> Unit): ActivityScenario<ComponentActivity> {
        closeShown()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        return ActivityScenario.launch(ComponentActivity::class.java).also { scenario ->
            contentScenario = scenario
            scenario.onActivity { it.setContent(content = content) }
            compose.waitForIdle()
        }
    }

    /** Ghi màn hình hiện tại ra `app/build/shots/<name>.png`. */
    fun shoot(scenario: ActivityScenario<out ComponentActivity>, name: String) {
        compose.waitForIdle()
        scenario.onActivity { activity ->
            val file = File("build/shots/$name.png").apply { parentFile?.mkdirs() }
            file.outputStream().use {
                activity.window.decorView.drawToBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    /** Để vòng quay chạy thật trong [block]: mặc định test dừng mọi animation vô hạn ở khung đầu. */
    fun withSpinners(block: () -> Unit) {
        compose.mainClock.autoAdvance = false
        try {
            block()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** Chạy [block] ở bản sáng, bản tối và cỡ chữ 130%; tham số là hậu tố tên ảnh. */
    fun forEachVariant(block: (String) -> Unit) {
        try {
            block("light")
            RuntimeEnvironment.setQualifiers("+night")
            block("dark")
            RuntimeEnvironment.setQualifiers("+notnight")
            RuntimeEnvironment.setFontScale(1.3f)
            block("font130")
        } finally {
            RuntimeEnvironment.setQualifiers("+notnight")
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    /**
     * Không chữ nào trên màn hình bị cắt. Không dùng thẳng `hasVisualOverflow`: chữ một dòng ngắn hơn chỗ được cấp
     * có khung đoạn văn rộng bằng chỗ được cấp, nên cờ đó báo tràn ngang dù từng dòng vẫn nằm gọn trong node.
     */
    fun assertNoClippedText() {
        val nodes = compose.onAllNodes(hasTextLayout, useUnmergedTree = true).fetchSemanticsNodes()
        assertThat(nodes).isNotEmpty()
        nodes.forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            layouts.forEach { assertWithMessage(it.layoutInput.text.text).that(isClipped(it)).isFalse() }
        }
    }

    /** Màu chữ của node, đọc từ kết quả bố cục chữ (node phải có chữ). */
    fun SemanticsNode.textColor(): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.first().layoutInput.style.color
    }

    private fun isClipped(layout: TextLayoutResult): Boolean = layout.didOverflowHeight ||
        (0 until layout.lineCount).any { line ->
            layout.isLineEllipsized(line) ||
                layout.getLineRight(line) - layout.getLineLeft(line) > layout.size.width + 1
        }

    private val hasTextLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    companion object {
        const val PX_PER_DP = 3
    }
}
