package io.github.ireinamaid150700.skiptale.overlay

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.geometry.ScreenBox
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Vị trí nút nổi trên màn của chủ: 792×360 dp, mật độ 3,0, nút 56 dp = 168 px (đặc tả Designer mục 4.1). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w792dp-h360dp-land-480dpi")
class BubblePositionTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val defaultBox = ScreenBox(2136, 456, 2304, 624) // x 712..768 dp, y 152..208 dp

    @Before @After fun reset() {
        AppState.autoSkipEnabled.value = false
        AppState.setCaptureState(CaptureState.IDLE)
        AppState.setExclusiveTool(ExclusiveTool.NONE)
        AppState.musicSession.value = MusicSessionState.READY
        SettingsRepository.resetForTest()
        AppState.switchMode(SettingsRepository.get(app), AppMode.AUTO_SKIP)
    }

    private fun withBubble(block: (OverlayController, View) -> Unit) {
        val service = Robolectric.buildService(SkipTaleAccessibilityService::class.java).create().get()
        val overlay = OverlayController(service)
        overlay.show()
        ShadowLooper.idleMainLooper()
        val windows = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        block(overlay, Shadow.extract<ShadowWindowManagerImpl>(windows).views.single())
        overlay.hide()
    }

    /** Kéo nút theo ([dx], [dy]) px rồi thả. */
    private fun drag(bubble: View, dx: Float, dy: Float) {
        val t = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) =
            bubble.dispatchTouchEvent(MotionEvent.obtain(t, t, action, x, y, 0).also { it.source = 0 })
        send(MotionEvent.ACTION_DOWN, 50f, 50f)
        send(MotionEvent.ACTION_MOVE, 50f + dx / 2, 50f + dy / 2)
        send(MotionEvent.ACTION_MOVE, 50f + dx, 50f + dy)
        send(MotionEvent.ACTION_UP, 50f + dx, 50f + dy)
        ShadowLooper.idleMainLooper()
    }

    private fun bounds() = requireNotNull(AppState.bubbleBounds.value)

    private fun logs() = ShadowLog.getLogsForTag(AppLog.TAG).map { it.msg }

    @Test fun `the bubble starts 24 dp from the right edge at half the height in both modes`() {
        for (mode in AppMode.entries) {
            AppState.switchMode(SettingsRepository.get(app), mode)
            withBubble { _, _ -> assertThat(bounds()).isEqualTo(defaultBox) }
        }
    }

    @Test fun `in music mode a drop in the lanes sends the bubble back to the default and logs it`() = withBubble { _, bubble ->
        AppState.switchMode(SettingsRepository.get(app), AppMode.MUSIC)
        ShadowLog.clear()
        drag(bubble, dx = -1000f, dy = 0f)
        assertThat(bounds()).isEqualTo(defaultBox)
        assertThat(logs().filter { it.contains("forbidden zone") }).hasSize(1)
    }

    @Test fun `in music mode drops on the pause button the bottom strip and the edges are sent back`() = withBubble { _, bubble ->
        AppState.switchMode(SettingsRepository.get(app), AppMode.MUSIC)
        // Nút tạm dừng của game: y <= 90 dp, x từ 662 dp.
        drag(bubble, dx = -30f, dy = -420f)
        assertThat(bounds()).isEqualTo(defaultBox)
        // Dải dưới: y >= 306 dp.
        drag(bubble, dx = -30f, dy = 300f)
        assertThat(bounds()).isEqualTo(defaultBox)
        // Mép phải 24 dp: kéo sát mép.
        drag(bubble, dx = 500f, dy = 0f)
        assertThat(bounds()).isEqualTo(defaultBox)
    }

    @Test fun `in music mode a drop inside the safe area stays where it is`() = withBubble { _, bubble ->
        AppState.switchMode(SettingsRepository.get(app), AppMode.MUSIC)
        drag(bubble, dx = -90f, dy = 60f) // 30 dp trái, 20 dp xuống: x 682..738 dp, y 172..228 dp
        assertThat(bounds()).isEqualTo(ScreenBox(2046, 516, 2214, 684))
        assertThat(logs().filter { it.contains("forbidden zone") }).isEmpty()
    }

    @Test fun `in auto skip mode the bubble may be dropped anywhere`() = withBubble { _, bubble ->
        drag(bubble, dx = -1000f, dy = 0f)
        assertThat(bounds().left).isEqualTo(1136)
    }

    @Test fun `the bubble in a forbidden zone goes back to default when play starts`() = withBubble { _, bubble ->
        drag(bubble, dx = -1000f, dy = 0f)
        assertThat(bounds().left).isEqualTo(1136)
        AppState.switchMode(SettingsRepository.get(app), AppMode.MUSIC)
        ShadowLooper.idleMainLooper()
        // Đổi chế độ thì giữ nguyên vị trí đã kéo; chỉ khi bắt đầu chơi mới về mặc định.
        assertThat(bounds().left).isEqualTo(1136)
        AppState.musicSession.value = MusicSessionState.PLAYING
        ShadowLooper.idleMainLooper()
        assertThat(bounds()).isEqualTo(defaultBox)
        assertThat(logs().any { it.contains("forbidden zone") && it.contains("start of play") }).isTrue()
    }

    @Test fun `starting play with the bubble in a safe spot does not move it`() = withBubble { _, bubble ->
        AppState.switchMode(SettingsRepository.get(app), AppMode.MUSIC)
        drag(bubble, dx = -90f, dy = 60f)
        val before = bounds()
        AppState.musicSession.value = MusicSessionState.PLAYING
        ShadowLooper.idleMainLooper()
        assertThat(bounds()).isEqualTo(before)
    }

    @Test fun `switching the mode keeps the window and the dragged position and only changes the icon`() = withBubble { overlay, bubble ->
        drag(bubble, dx = -90f, dy = 60f)
        val moved = bounds()
        val labelBefore = bubble.contentDescription
        AppState.switchMode(SettingsRepository.get(app), AppMode.MUSIC)
        ShadowLooper.idleMainLooper()
        assertThat(bounds()).isEqualTo(moved)
        assertThat(bubble.contentDescription).isNotEqualTo(labelBefore)
        val windows = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        assertThat(Shadow.extract<ShadowWindowManagerImpl>(windows).views).containsExactly(bubble)
        overlay.setVisible(true)
        assertThat(bounds()).isEqualTo(moved)
    }

    @Test fun `the bubble window lays out on the real screen and ignores the display cutout`() = withBubble { _, bubble ->
        val lp = bubble.layoutParams as WindowManager.LayoutParams
        assertThat(lp.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN).isNotEqualTo(0)
        assertThat(lp.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS).isNotEqualTo(0)
        assertThat(lp.layoutInDisplayCutoutMode)
            .isEqualTo(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS)
    }
}
