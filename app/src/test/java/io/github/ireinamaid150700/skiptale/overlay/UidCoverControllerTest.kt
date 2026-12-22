package io.github.ireinamaid150700.skiptale.overlay

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.game.GamePackages
import io.github.ireinamaid150700.skiptale.core.game.ScreenShape
import io.github.ireinamaid150700.skiptale.core.game.ScreenWindow
import io.github.ireinamaid150700.skiptale.core.game.WindowKind
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration

/**
 * Mảng che UID nhìn từ ngoài: công tắc, trạng thái Trợ năng, danh sách cửa sổ và kích thước màn hình đi vào;
 * kiểm cửa sổ thật trong WindowManager của Robolectric.
 *
 * Nguồn của danh sách cửa sổ ghi ở từng hàm dữ liệu cuối file: "máy ảo" là log `uid cover windows` lấy trên máy ảo
 * Android 17 (API 37) với một app mang gói của Genshin; "tự đặt" là dữ liệu chưa có log thật.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [36], application = Application::class)
class UidCoverControllerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val enabled = MutableStateFlow(false)
    private val env = FakeEnvironment()
    private val tracking = mutableListOf<Boolean>()
    private var controller: UidCoverController? = null

    /** Độ lệch giả lập giữa vị trí xin và vị trí hệ thống đặt thật, như máy bỏ qua chế độ tai thỏ. */
    private var platformShift = 0 to 0

    /** Sau lần chỉnh đầu, máy có còn lệch không (máy cứng đầu). */
    private var shiftIgnoresCorrection = false

    @Before fun reset() {
        ShadowWindowManagerImpl.reset()
        ShadowLog.clear()
        AppState.autoSkipEnabled.value = false
        AppState.setCaptureState(CaptureState.IDLE)
    }

    @After fun stop() { controller?.stop() }

    private fun start(ctx: Context = context, bubble: OverlayController? = null): UidCoverController =
        UidCoverController(ctx, enabled, env, windowTracking = { tracking += it }, bubble = bubble, locate = ::fakeLocate)
            .also { controller = it; it.start(); idle() }

    private fun fakeLocate(v: View): IntArray {
        val lp = v.layoutParams as WindowManager.LayoutParams
        if (shiftIgnoresCorrection) {
            // Máy đặt cửa sổ ở vị trí cố định lệch so với vùng UID, mặc kệ lần chỉnh.
            val (w, h) = env.width to env.height
            return intArrayOf(w - lp.width + platformShift.first, h - lp.height + platformShift.second)
        }
        return intArrayOf(lp.x + platformShift.first, lp.y + platformShift.second)
    }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Android báo danh sách cửa sổ đổi. */
    private fun event() { controller!!.onWindowsChanged(); idle() }

    private fun allViews(): List<View> = Shadow.extract<ShadowWindowManagerImpl>(
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager,
    ).views

    private fun coverViews(): List<View> = allViews().filter { it.lp.title == UidCoverController.WINDOW_TITLE }
    private fun cover(): View = coverViews().single()
    private fun shown(): Boolean = coverViews().any { it.visibility == View.VISIBLE }
    private val View.lp get() = layoutParams as WindowManager.LayoutParams
    private fun rect(v: View) = listOf(v.lp.x, v.lp.y, v.lp.width, v.lp.height)
    private fun logs() = ShadowLog.getLogsForTag(AppLog.TAG).map { it.msg }

    /** Đang chơi, mảng che đang hiện. */
    private fun playing(): UidCoverController {
        env.windows = listOf(game())
        enabled.value = true
        return start().also { assertThat(shown()).isTrue() }
    }

    // --- ba điều kiện ---

    @Test fun `shows when switch on, accessibility connected and the game fills the screen`() {
        playing()
    }

    @Test fun `shows while auto skip is off and screen sharing is not running`() {
        AppState.autoSkipEnabled.value = false
        AppState.setCaptureState(CaptureState.IDLE)
        playing()
    }

    @Test fun `switch off shows nothing`() {
        env.windows = listOf(game())
        start()
        assertThat(coverViews()).isEmpty()
    }

    @Test fun `game not on screen shows nothing`() {
        env.windows = listOf(launcher())
        enabled.value = true
        start()
        assertThat(shown()).isFalse()
    }

    @Test fun `accessibility disconnecting leaves no window behind`() {
        playing().stop()
        controller = null
        assertThat(coverViews()).isEmpty()
    }

    @Test fun `switching off removes the window at once`() {
        playing()
        enabled.value = false
        idle()
        assertThat(coverViews()).isEmpty()
    }

    @Test fun `toggling many times never makes two covers`() {
        playing()
        repeat(3) {
            enabled.value = false; idle()
            enabled.value = true; idle()
        }
        assertThat(coverViews()).hasSize(1)
        assertThat(shown()).isTrue()
    }

    // --- giữ ---

    @Test fun `keeps the cover under a floating window`() {
        playing()
        env.windows = listOf(floatingApp(active = true), game(active = false))
        event()
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover with the keyboard open`() {
        playing()
        env.windows = listOf(bubble(), keyboard(), game())
        event()
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover when the game opens a short input window above the keyboard`() {
        playing()
        env.windows = listOf(bubble(), keyboard(), gameInput(), game(active = false))
        event()
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover when only the game's input window is listed`() {
        playing()
        env.windows = listOf(bubble(), keyboard(), gameInput())
        event()
        idle(2_000)
        assertThat(shown()).isTrue()
    }

    @Test fun `after unlocking with only the game's input window listed the cover shows`() {
        playing()
        env.windows = listOf(bubble(), keyboard(), gameInput())
        event()
        env.locked = true
        env.screenOn = false
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        idle()
        assertThat(shown()).isFalse()
        env.locked = false
        env.screenOn = true
        context.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        idle()
        assertThat(shown()).isTrue()
    }

    @Test fun `connecting or switching on with only the game's input window listed shows the cover`() {
        env.windows = listOf(keyboard(), gameInput())
        enabled.value = true
        start()
        assertThat(shown()).isTrue()

        enabled.value = false; idle()
        enabled.value = true; idle()
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover under full-screen system dialogs such as the share sheet`() {
        listOf(
            "android",
            "com.android.intentresolver",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
        ).forEach { pkg ->
            ShadowWindowManagerImpl.reset()
            controller?.stop()
            playing()
            env.windows = listOf(bubble(), fullScreenApp(pkg))
            env.active = pkg
            event()
            assertWithMessage(pkg).that(shown()).isTrue()
            env.active = null
        }
    }

    @Test fun `keeps the cover under a small game assistant panel`() {
        playing()
        env.windows = listOf(bubble(), assistantPanel())
        event()
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover under a permission dialog`() {
        playing()
        env.windows = listOf(bubble(), permissionDialog())
        env.active = null
        event()
        idle(2_500)
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover under a permission dialog whose package is readable`() {
        playing()
        env.windows = listOf(namedPermissionDialog())
        event()
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover while quick settings closes and the game is active before it is listed again`() {
        playing()
        env.windows = listOf(bubble(), systemToast(), notificationShade(active = false))
        env.active = GamePackages.GLOBAL
        event()
        assertThat(shown()).isTrue()
    }

    @Test fun `keeps the cover while the notification shade stays open past 2 seconds`() {
        playing()
        env.windows = listOf(notificationShade())
        event()
        idle(2_500)
        assertThat(shown()).isTrue()
    }

    @Test fun `a system overlay does not bring the cover up when it was not showing`() {
        env.windows = listOf(notificationShade())
        enabled.value = true
        start()
        idle(1_000)
        assertThat(shown()).isFalse()
    }

    @Test fun `unreadable window list keeps the last state`() {
        playing()
        env.windows = null
        event()
        idle(1_000)
        assertThat(shown()).isTrue()
    }

    @Test fun `unreadable active window keeps the last state when the game left the list`() {
        playing()
        env.windows = listOf(ScreenWindow(null, WindowKind.APPLICATION, 0, 0, 2376, 1080))
        env.active = null
        event()
        assertThat(shown()).isTrue()
    }

    // --- ẩn ---

    @Test fun `hides on the home screen`() {
        playing()
        env.windows = listOf(launcher())
        event()
        assertThat(shown()).isFalse()
    }

    @Test fun `hides when Play Store opens full screen from the notification shade`() {
        playing()
        env.windows = listOf(bubble(), notificationShade())
        event()
        env.windows = listOf(bubble(), fullScreenApp("com.android.vending"))
        event()
        assertThat(shown()).isFalse()
    }

    @Test fun `hides when the game assistant opens full screen`() {
        playing()
        env.windows = listOf(bubble(), fullScreenApp("com.oplus.games"))
        event()
        assertThat(shown()).isFalse()
    }

    @Test fun `releasing the notification shade after 3 seconds does not hide the cover`() {
        playing()
        env.windows = listOf(bubble(), notificationShade())
        event()
        idle(3_000)
        assertThat(shown()).isTrue()
        // Máy ảo: thả thanh thông báo, game active lại khoảng 160 ms trước khi trở lại danh sách.
        env.windows = listOf(bubble(), systemToast(), notificationShade(active = false))
        env.active = GamePackages.GLOBAL
        event()
        idle(160)
        assertThat(shown()).isTrue()
        env.windows = listOf(bubble(), game())
        env.active = null
        event()
        assertThat(shown()).isTrue()
    }

    @Test fun `game still active after it left the window list keeps the cover for at most 1 second`() {
        playing()
        env.windows = listOf(launcher(active = false))
        env.active = GamePackages.GLOBAL
        event()
        idle(990)
        assertThat(shown()).isTrue()
        idle(20)
        assertThat(shown()).isFalse()
    }

    @Test fun `the 1 second limit starts again each time the game comes back to the list`() {
        playing()
        env.windows = listOf(launcher(active = false))
        env.active = GamePackages.GLOBAL
        event()
        idle(700)
        env.windows = listOf(game()); env.active = null
        event()
        env.windows = listOf(launcher(active = false)); env.active = GamePackages.GLOBAL
        event()
        idle(700)
        assertThat(shown()).isTrue()
    }

    @Test fun `hides in recents`() {
        playing()
        env.windows = listOf(game(left = 258, top = 173, right = 1889, bottom = 907, active = false), launcher())
        event()
        assertThat(shown()).isFalse()
    }

    @Test fun `hides when another app fills the screen`() {
        playing()
        env.windows = listOf(otherApp())
        event()
        assertThat(shown()).isFalse()
    }

    @Test fun `hides when the phone locks`() {
        playing()
        env.locked = true
        env.screenOn = false
        env.windows = listOf(keyguard())
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        idle()
        assertThat(shown()).isFalse()
    }

    @Test fun `hides when the game is in split screen`() {
        playing()
        env.windows = listOf(game(right = 1188), divider(), otherApp(left = 1188))
        event()
        assertThat(shown()).isFalse()
    }

    @Test fun `hides when the game is in a floating window`() {
        playing()
        env.windows = listOf(game(left = 400, top = 200, right = 1500, bottom = 800), launcher(active = false))
        event()
        assertThat(shown()).isFalse()
    }

    @Test fun `a missed window event is corrected within 500 ms`() {
        playing()
        env.windows = listOf(launcher())
        idle(UidCoverController.POLL_MS)
        assertThat(shown()).isFalse()
        env.windows = listOf(game())
        idle(UidCoverController.POLL_MS)
        assertThat(shown()).isTrue()
    }

    @Test fun `no periodic checks while the screen is off, and checks again when it comes on`() {
        playing()
        env.locked = true
        env.screenOn = false
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        idle()
        env.locked = false
        env.windows = listOf(game())
        idle(2_000)
        assertThat(shown()).isFalse()
        env.screenOn = true
        context.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        idle()
        assertThat(shown()).isTrue()
    }

    // --- cửa sổ ---

    @Test fun `window takes no touch, no focus, is opaque and not hidden from screenshots`() {
        playing()
        val lp = cover().lp
        assertThat(lp.type).isEqualTo(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        assertThat(lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).isNotEqualTo(0)
        assertThat(lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isNotEqualTo(0)
        assertThat(lp.flags and WindowManager.LayoutParams.FLAG_SECURE).isEqualTo(0)
        assertThat(lp.alpha).isEqualTo(1f)
        assertThat(lp.windowAnimations).isEqualTo(0)
        assertThat(lp.layoutInDisplayCutoutMode)
            .isEqualTo(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS)
        val bg = cover().background as GradientDrawable
        assertThat(bg.color!!.defaultColor).isEqualTo(0xFF50586B.toInt())
    }

    @Test fun `accessibility services do not see the cover`() {
        playing()
        assertThat(cover().importantForAccessibility).isEqualTo(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
        assertThat(cover().contentDescription).isNull()
    }

    @Test fun `covers 16 percent by 6 percent of the bottom right corner at each aspect ratio`() {
        // Kết quả mong đợi lấy từ UidMaskTest và số đo khảo sát; ở 2376x1080 vùng này đã đo là trùm kín chữ UID thật.
        mapOf(
            (1920 to 1080) to listOf(1613, 1016, 307, 64),
            (2376 to 1080) to listOf(1996, 1016, 380, 64),
            (2400 to 1080) to listOf(2016, 1016, 384, 64),
            (2520 to 1080) to listOf(2117, 1016, 403, 64),
        ).forEach { (size, expected) ->
            ShadowWindowManagerImpl.reset()
            env.width = size.first
            env.height = size.second
            controller?.stop()
            playing()
            idle(UidCoverController.POLL_MS)
            assertThat(rect(cover())).isEqualTo(expected)
        }
    }

    @Test fun `corrects once when the system shifts the window for a cutout, on either side`() {
        listOf(120 to 0, -80 to 0, 0 to 0).forEach { shift ->
            ShadowWindowManagerImpl.reset()
            controller?.stop()
            platformShift = shift
            playing()
            idle(UidCoverController.POLL_MS)
            idle(UidCoverController.POLL_MS)
            val real = fakeLocate(cover())
            assertThat(real.toList()).isEqualTo(listOf(1996, 1016))
            assertThat(cover().lp.x).isEqualTo(1996 - shift.first)
        }
    }

    @Test fun `a 180 degree turn reads the position again and keeps corrections per rotation`() {
        env.rotation = 1
        platformShift = 120 to 0
        playing()
        repeat(2) { idle(UidCoverController.POLL_MS) }
        assertThat(cover().lp.x).isEqualTo(1996 - 120)

        // Xoay ngược: tai thỏ sang bên kia, máy không còn lệch.
        env.rotation = 3
        platformShift = 0 to 0
        repeat(2) { idle(UidCoverController.POLL_MS) }
        assertThat(fakeLocate(cover()).toList()).isEqualTo(listOf(1996, 1016))
        assertThat(cover().lp.x).isEqualTo(1996)

        // Xoay lại: dùng lại độ chỉnh đã học cho hướng này.
        env.rotation = 1
        platformShift = 120 to 0
        repeat(2) { idle(UidCoverController.POLL_MS) }
        assertThat(fakeLocate(cover()).toList()).isEqualTo(listOf(1996, 1016))
        assertThat(logs().count { it.contains("correcting") }).isEqualTo(1)
    }

    @Test fun `still shifted after one correction keeps the cover and logs an error`() {
        platformShift = 120 to 0
        shiftIgnoresCorrection = true
        playing()
        repeat(4) { idle(UidCoverController.POLL_MS) }
        assertThat(shown()).isTrue()
        assertThat(logs().count { it.startsWith("uid cover still off") }).isEqualTo(1)
        assertThat(logs().count { it.contains("correcting") }).isEqualTo(1)
    }

    @Test fun `waits for landscape and recomputes after rotation or a resolution change`() {
        env.width = 1080
        env.height = 2376
        env.windows = listOf(game(right = 1080, bottom = 2376))
        enabled.value = true
        start()
        assertThat(shown()).isFalse()

        env.width = 2376
        env.height = 1080
        env.windows = listOf(game())
        idle(UidCoverController.POLL_MS)
        assertThat(shown()).isTrue()
        assertThat(rect(cover())).isEqualTo(listOf(1996, 1016, 380, 64))

        env.width = 1920
        env.windows = listOf(game())
        idle(UidCoverController.POLL_MS)
        assertThat(rect(cover())).isEqualTo(listOf(1613, 1016, 307, 64))
    }

    @Test fun `window list events are tracked only while the switch is on`() {
        env.windows = listOf(game())
        start()
        assertThat(tracking).doesNotContain(true)
        enabled.value = true; idle()
        enabled.value = false; idle()
        assertThat(tracking).containsExactly(true, false).inOrder()
    }

    @Test fun `logs show, hide and the real position without any UID`() {
        playing()
        idle(UidCoverController.POLL_MS)
        env.windows = listOf(launcher())
        event()
        val text = logs()
        assertThat(text.any { it.startsWith("uid cover shown") }).isTrue()
        assertThat(text.any { it.startsWith("uid cover hidden") }).isTrue()
        assertThat(text.any { it.startsWith("uid cover at 1996,1016") }).isTrue()
        text.forEach { assertThat(it).doesNotContainMatch("[0-9]{9}") }
    }

    @Test fun `logs the kind and frame of the active window when the cover shows or hides`() {
        playing()
        env.windows = listOf(bubble(), fullScreenApp("com.android.vending"))
        event()
        assertThat(logs().single { it.startsWith("uid cover shown") }).contains("activeWindow=APPLICATION:2376x1080@0,0")
        assertThat(logs().single { it.startsWith("uid cover hidden") })
            .contains("active=com.android.vending activeWindow=APPLICATION:2376x1080@0,0")
    }

    @Test fun `logs name only the game and the active package, and only when the cover changes`() {
        env.windows = listOf(bubble(), floatingApp(active = false), game())
        enabled.value = true
        start()
        env.windows = listOf(bubble(), keyboard(), game())
        event()
        env.windows = listOf(bubble(), floatingApp(active = true), game(active = false))
        event()
        env.windows = listOf(otherApp())
        event()
        val coverLines = logs().filter { it.startsWith("uid cover") }
        coverLines.forEach {
            assertThat(it).doesNotContain("com.example.chat")
            assertThat(it).doesNotContain("com.google.android.inputmethod.latin")
            assertThat(it).doesNotContain("io.github.ireinamaid150700.skiptale")
        }
        assertThat(coverLines.filter { it.contains("windows") }).isEmpty()
        assertThat(coverLines.single { it.startsWith("uid cover shown") }).contains(GamePackages.GLOBAL)
        assertThat(coverLines.single { it.startsWith("uid cover hidden") }).contains("active=com.example.video")
    }

    // --- nút nổi ---

    @Test fun `bubble stays above the cover and keeps its dragged position`() {
        val service = Robolectric.setupService(SkipTaleAccessibilityService::class.java)
        val bubble = OverlayController(service).apply { show() }
        idle()
        val bubbleView = allViews().single { it.lp.title != UidCoverController.WINDOW_TITLE }
        val before = bubbleView.lp.x to bubbleView.lp.y
        drag(bubbleView, dx = -300f, dy = -200f)
        val dragged = bubbleView.lp.x to bubbleView.lp.y
        assertThat(dragged).isNotEqualTo(before)

        env.windows = listOf(game())
        enabled.value = true
        start(service, bubble)
        assertThat(shown()).isTrue()
        assertAboveCover(bubbleView, dragged)

        env.windows = listOf(launcher()); event()
        env.windows = listOf(game()); event()
        assertThat(shown()).isTrue()
        assertAboveCover(bubbleView, dragged)

        enabled.value = false; idle()
        enabled.value = true; idle()
        assertAboveCover(bubbleView, dragged)
        bubble.hide()
    }

    private fun assertAboveCover(bubbleView: View, dragged: Pair<Int, Int>) {
        val views = allViews()
        assertThat(views.indexOf(bubbleView)).isGreaterThan(views.indexOf(cover()))
        assertThat(bubbleView.lp.x to bubbleView.lp.y).isEqualTo(dragged)
    }

    private fun drag(v: View, dx: Float, dy: Float) {
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 500f, 500f, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, 500f + dx, 500f + dy, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 500f + dx, 500f + dy, 0))
        idle()
    }

    // --- dữ liệu: danh sách cửa sổ ---
    // "máy ảo": lấy từ log `uid cover windows` trên máy ảo Android 17 (API 37), màn 2400x1080 khi ngang, app giả mang gói
    // của Genshin. "tự đặt": chưa có log thật. Kích thước theo màn của [env].

    /** Máy ảo. */
    private fun game(left: Int = 0, top: Int = 0, right: Int = env.width, bottom: Int = env.height, active: Boolean = true) =
        ScreenWindow(GamePackages.GLOBAL, WindowKind.APPLICATION, left, top, right, bottom, active)

    /** Máy ảo: nút nổi của SkipTale. Mảng che không có trong danh sách vì không nhận chạm. */
    private fun bubble() =
        ScreenWindow("io.github.ireinamaid150700.skiptale", WindowKind.ACCESSIBILITY_OVERLAY, 2253, 466, 2400, 613)

    /** Máy ảo: màn hình chính và màn Đa nhiệm của Pixel. */
    private fun launcher(active: Boolean = true) =
        ScreenWindow("com.google.android.apps.nexuslauncher", WindowKind.APPLICATION, 0, 0, env.width, env.height, active)

    /** Tự đặt. */
    private fun otherApp(left: Int = 0) =
        ScreenWindow("com.example.video", WindowKind.APPLICATION, left, 0, env.width, env.height, active = true)

    /** Tự đặt. */
    private fun floatingApp(active: Boolean) =
        ScreenWindow("com.example.chat", WindowKind.APPLICATION, 1500, 100, 2200, 700, active)

    /** Máy ảo: Gboard chiếm cả màn khi ngang, game vẫn active. */
    private fun keyboard() =
        ScreenWindow("com.google.android.inputmethod.latin", WindowKind.INPUT_METHOD, 0, 0, env.width, env.height)

    /** Máy ảo: hộp thoại quyền Camera; Android không cho đọc gói, cửa sổ active cũng đọc ra null. */
    private fun permissionDialog() = ScreenWindow(null, WindowKind.APPLICATION, 420, 56, 1979, 1024)

    /** Tự đặt: máy cho đọc gói của hộp thoại quyền; khung lấy theo máy ảo. */
    private fun namedPermissionDialog() =
        ScreenWindow("com.google.android.permissioncontroller", WindowKind.APPLICATION, 420, 56, 1979, 1024, active = true)

    /** Tự đặt: ô nhập chữ của game là cửa sổ riêng, rộng hết màn, thấp, nằm trên bàn phím (Unity thường làm vậy). */
    private fun gameInput() =
        ScreenWindow(GamePackages.GLOBAL, WindowKind.APPLICATION, 0, 950, env.width, env.height, active = true)

    /** Tự đặt: một app toàn màn hình thuộc danh sách giữ (Play Store, trợ lý game). */
    private fun fullScreenApp(pkg: String) =
        ScreenWindow(pkg, WindowKind.APPLICATION, 0, 0, env.width, env.height, active = true)

    /** Tự đặt: bảng nhỏ của trợ lý game OPPO trượt ra từ cạnh phải. */
    private fun assistantPanel() =
        ScreenWindow("com.oplus.games", WindowKind.APPLICATION, env.width - 600, 0, env.width, env.height, active = true)

    /** Máy ảo: thanh thông báo hoặc cài đặt nhanh kéo xuống hết; game rời danh sách. */
    private fun notificationShade(active: Boolean = true) =
        ScreenWindow("com.android.systemui", WindowKind.SYSTEM, 0, 0, env.width, env.height, active)

    /** Máy ảo: cửa sổ nhỏ của systemui hiện lúc mở cài đặt nhanh. */
    private fun systemToast() = ScreenWindow("com.android.systemui", WindowKind.APPLICATION, 1847, 873, 2358, 1002)

    /** Tự đặt. */
    private fun keyguard() =
        ScreenWindow("com.android.systemui", WindowKind.SYSTEM, 0, 0, env.width, env.height, active = true)

    /** Tự đặt. */
    private fun divider() =
        ScreenWindow("com.android.systemui", WindowKind.SPLIT_SCREEN_DIVIDER, 1170, 0, 1206, env.height)

    class FakeEnvironment : CoverEnvironment {
        var width = 2376
        var height = 1080
        var windows: List<ScreenWindow>? = emptyList()
        var active: String? = null
        var rotation = 1
        var locked = false
        var screenOn = true
        override fun windows(): List<ScreenWindow>? = windows
        override fun isScreenOn(): Boolean = screenOn
        override fun activePackage(): String? = active ?: windows?.firstOrNull { it.active }?.packageName
        override fun isLockedOrScreenOff(): Boolean = locked
        override fun screen(): ScreenShape = ScreenShape(width, height, rotation)
    }
}
