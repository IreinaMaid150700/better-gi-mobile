package io.github.ireinamaid150700.skiptale.overlay

import android.app.Application
import android.content.Context
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BubbleStyleTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private val off = "SkipTale: tự tua đang tắt. Chạm để bật, giữ để mở app."
    private val need = "SkipTale: chưa chia sẻ màn hình. Chạm để tắt tự tua, giữ để mở app."
    private val idle = "SkipTale: đang chờ hội thoại. Chạm để tắt tự tua, giữ để mở app."
    private val expected = mapOf(
        RunnerStatus.OFF to (0xFF5F6368 to off),
        RunnerStatus.NEED_ACCESSIBILITY to (0xFFB3261E to need),
        RunnerStatus.NEED_CAPTURE to (0xFFB3261E to need),
        RunnerStatus.PAUSED_NOT_GAME to
            (0xFF8A5100 to "SkipTale: tạm dừng vì chưa ở trong game. Chạm để tắt tự tua, giữ để mở app."),
        RunnerStatus.IDLE to (0xFF1B6E35 to idle),
        RunnerStatus.IN_TALK to (0xFF4B53BC to "SkipTale: đang trong hội thoại. Chạm để tắt tự tua, giữ để mở app."),
        RunnerStatus.WAITING_USER_OPTION to
            (0xFFAD1478 to "SkipTale: đang chờ bạn chọn câu trả lời. Chạm để tắt tự tua, giữ để mở app."),
    )

    @Before @After fun reset() {
        AppState.autoSkipEnabled.value = false
        AppState.accessibilityConnected.value = false
        AppState.gameForeground.value = false
        AppState.status.value = RunnerStatus.OFF
        AppState.setCaptureState(CaptureState.IDLE)
    }

    private fun assertStyles() = RunnerStatus.entries.forEach { status ->
        val (color, label) = expected.getValue(status)
        assertWithMessage("$status").that(app.getColor(bubbleColor(status))).isEqualTo(color.toInt())
        assertWithMessage("$status").that(app.getString(bubbleLabel(status))).isEqualTo(label)
    }

    @Test fun `color and label of each status`() = assertStyles()

    @Test @Config(qualifiers = "night") fun `same colors in dark mode`() = assertStyles()

    private fun withBubble(block: (View) -> Unit) {
        val service = Robolectric.buildService(SkipTaleAccessibilityService::class.java).create().get()
        val overlay = OverlayController(service)
        overlay.show()
        ShadowLooper.idleMainLooper()
        val windows = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        block(Shadow.extract<ShadowWindowManagerImpl>(windows).views.single())
        overlay.hide()
    }

    @Test fun `label follows the state`() = withBubble { bubble ->
        assertThat(bubble.contentDescription).isEqualTo(off)
        AppState.autoSkipEnabled.value = true
        ShadowLooper.idleMainLooper()
        assertThat(bubble.contentDescription).isEqualTo(need)
        // Đủ điều kiện mà runner chưa kịp ghi gì: không được còn báo lỗi.
        AppState.status.value = RunnerStatus.NEED_CAPTURE
        AppState.accessibilityConnected.value = true
        AppState.gameForeground.value = true
        AppState.setCaptureState(CaptureState.RUNNING)
        ShadowLooper.idleMainLooper()
        assertThat(bubble.contentDescription).isEqualTo(idle)
    }

    @Test fun `talkback long press opens the app`() = withBubble { bubble ->
        assertThat(bubble.isLongClickable).isTrue()
        assertThat(bubble.performLongClick()).isTrue()
        val intent = shadowOf(app).nextStartedActivity
        assertThat(intent.component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(intent.getBooleanExtra(MainActivity.EXTRA_REQUEST_CAPTURE, true)).isFalse()
    }
}
