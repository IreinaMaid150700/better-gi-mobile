package io.github.ireinamaid150700.skiptale.overlay

import android.app.Application
import android.content.Context
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.music.MeasurePhase
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.core.music.MusicShownState
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.music.MeasureStatus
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
        AppState.setExclusiveTool(ExclusiveTool.NONE)
        AppState.measureStatus.value = MeasureStatus.Idle
        AppState.musicSession.value = MusicSessionState.READY
        AppState.switchMode(SettingsRepository.get(app), AppMode.AUTO_SKIP)
        AppState.autoSkipEnabled.value = false
        SettingsRepository.resetForTest()
    }

    private fun assertStyles() = RunnerStatus.entries.forEach { status ->
        val (color, label) = expected.getValue(status)
        assertWithMessage("$status").that(app.getColor(bubbleColor(status))).isEqualTo(color.toInt())
        assertWithMessage("$status").that(app.getString(bubbleLabel(status))).isEqualTo(label)
    }

    @Test fun `color and label of each status`() = assertStyles()

    @Test @Config(qualifiers = "night") fun `same colors in dark mode`() = assertStyles()

    private val measureReady = "Đo 千音雅集: chạm để bắt đầu đo, giữ lâu để mở SkipTale"
    private val measureRunning = "Đang đo 千音雅集: chạm để dừng, giữ lâu để mở SkipTale"
    private val running = MeasureStatus.Running(startedAtMillis = 0, phase = MeasurePhase.RECORDING)

    @Test fun `measure tool styles the bubble while it is on`() {
        val ready = bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.MUSIC_MEASURE, MeasureStatus.Idle)
        assertThat(app.getString(ready.label)).isEqualTo(measureReady)
        assertThat(app.getColor(ready.color)).isEqualTo(0xFF00639B.toInt())
        val busy = bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.MUSIC_MEASURE, running)
        assertThat(app.getString(busy.label)).isEqualTo(measureRunning)
        assertThat(app.getColor(busy.color)).isEqualTo(0xFFB3261E.toInt())
        val autoSkip = bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.NONE, running)
        assertThat(autoSkip).isEqualTo(BubbleStyle(R.drawable.ic_status_idle, R.color.st_bubble_idle, R.string.overlay_idle))
    }

    @Test fun `the bubble says stopping in grey while a measure is being stopped`() {
        val stopping = bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.MUSIC_MEASURE, MeasureStatus.Stopping)
        assertThat(app.getString(stopping.label)).isEqualTo("Đang dừng đo 千音雅集: chờ lưu xong, giữ lâu để mở SkipTale")
        assertThat(app.getColor(stopping.color)).isEqualTo(0xFF5F6368.toInt())
    }

    @Test fun `tap with the measure tool on asks for capture and leaves auto skip off`() = withBubble { bubble ->
        AppState.setExclusiveTool(ExclusiveTool.MUSIC_MEASURE)
        ShadowLooper.idleMainLooper()
        assertThat(bubble.contentDescription).isEqualTo(measureReady)
        bubble.performClick()
        ShadowLooper.idleMainLooper()
        assertThat(AppState.autoSkipEnabled.value).isFalse()
        val intent = shadowOf(app).nextStartedActivity
        assertThat(intent.component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(intent.getBooleanExtra(MainActivity.EXTRA_REQUEST_CAPTURE, false)).isTrue()
    }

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
    private val musicExpected = mapOf(
        MusicShownState.READY to Triple(R.drawable.ic_play_circle, 0xFF1B6E35, "SkipTale: sẵn sàng tự chơi nhạc. Chạm để bắt đầu, giữ để mở app."),
        MusicShownState.PLAYING to Triple(R.drawable.ic_music_note, 0xFF4B53BC, "SkipTale: đang tự chơi nhạc. Chạm để dừng, giữ để mở app."),
        MusicShownState.PAUSED to Triple(
            R.drawable.ic_status_pause, 0xFF8A5100,
            "SkipTale: đã tạm dừng vì game không còn ở phía trước. Quay lại game rồi chạm để chơi tiếp, giữ để mở app.",
        ),
        MusicShownState.NEED_CAPTURE to Triple(R.drawable.ic_status_error, 0xFFB3261E, "SkipTale: chưa chia sẻ màn hình. Chạm hoặc giữ để mở app."),
    )

    @Test fun `music mode and the music play test tool show the four music states`() {
        for ((state, expected) in musicExpected) {
            val (icon, color, label) = expected
            for (style in listOf(
                bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.NONE, MeasureStatus.Idle, AppMode.MUSIC, state),
                bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.MUSIC_PLAY_TEST, MeasureStatus.Idle, AppMode.AUTO_SKIP, state),
            )) {
                assertWithMessage("$state").that(style.icon).isEqualTo(icon)
                assertWithMessage("$state").that(app.getColor(style.color)).isEqualTo(color.toInt())
                assertWithMessage("$state").that(app.getString(style.label)).isEqualTo(label)
            }
        }
    }

    @Test fun `auto skip mode keeps the auto skip styles and the measure tool wins over music mode`() {
        val autoSkip = bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.NONE, MeasureStatus.Idle, AppMode.AUTO_SKIP, MusicShownState.PLAYING)
        assertThat(autoSkip).isEqualTo(BubbleStyle(R.drawable.ic_status_idle, R.color.st_bubble_idle, R.string.overlay_idle))
        val measure = bubbleStyle(RunnerStatus.IDLE, ExclusiveTool.MUSIC_MEASURE, MeasureStatus.Idle, AppMode.MUSIC, MusicShownState.PLAYING)
        assertThat(app.getString(measure.label)).isEqualTo(measureReady)
    }

    @Test fun `in music mode the bubble shows the music state and a tap never turns auto skip on`() = withBubble { bubble ->
        AppState.switchMode(SettingsRepository.get(app), AppMode.MUSIC)
        ShadowLooper.idleMainLooper()
        assertThat(bubble.contentDescription).isEqualTo(musicExpected.getValue(MusicShownState.NEED_CAPTURE).third)
        AppState.setCaptureState(CaptureState.RUNNING)
        ShadowLooper.idleMainLooper()
        assertThat(bubble.contentDescription).isEqualTo(musicExpected.getValue(MusicShownState.READY).third)
        bubble.performClick()
        ShadowLooper.idleMainLooper()
        assertThat(AppState.autoSkipEnabled.value).isFalse()
    }

    @Test fun `the bubble publishes its screen bounds while shown and clears them when hidden`() {
        val service = Robolectric.buildService(SkipTaleAccessibilityService::class.java).create().get()
        val overlay = OverlayController(service)
        overlay.show()
        ShadowLooper.idleMainLooper()
        val size = (56 * service.resources.displayMetrics.density).toInt()
        val bounds = requireNotNull(AppState.bubbleBounds.value)
        assertThat(bounds.right - bounds.left).isEqualTo(size)
        assertThat(bounds.bottom - bounds.top).isEqualTo(size)
        overlay.setVisible(false)
        assertThat(AppState.bubbleBounds.value).isNull()
        overlay.setVisible(true)
        assertThat(AppState.bubbleBounds.value).isEqualTo(bounds)
        overlay.hide()
        assertThat(AppState.bubbleBounds.value).isNull()
    }
}
