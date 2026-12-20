package io.github.ireinamaid150700.skiptale.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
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

    @After
    fun closeContent() {
        contentScenario?.close()
    }

    /** Mở [MainActivity] với thanh hệ thống giả lập. */
    fun launch(statusBarDp: Int = 40, navBarDp: Int = 24, block: (ActivityScenario<MainActivity>) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            applyInsets(scenario, statusBarDp, navBarDp)
            block(scenario)
        }
    }

    fun applyInsets(scenario: ActivityScenario<MainActivity>, statusBarDp: Int = 40, navBarDp: Int = 24) {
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
        contentScenario?.close()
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

    companion object {
        const val PX_PER_DP = 3
    }
}
