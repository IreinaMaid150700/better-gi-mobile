package io.github.ireinamaid150700.skiptale.a11y

import android.app.Application
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.game.GamePackages
import io.github.ireinamaid150700.skiptale.core.game.ScreenWindow
import io.github.ireinamaid150700.skiptale.core.game.WindowKind
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Danh sách cửa sổ và trạng thái máy đọc qua dịch vụ Trợ năng, chuyển sang dạng luật che UID dùng. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w792dp-h360dp-land-480dpi")
class ServiceCoverEnvironmentTest {

    private val service = Robolectric.setupService(SkipTaleAccessibilityService::class.java)
    private val env = ServiceCoverEnvironment(service, active = { service.activePackage() })

    private fun window(pkg: String?, type: Int, bounds: Rect, active: Boolean = false) =
        AccessibilityWindowInfo.obtain().also { w ->
            shadowOf(w).setType(type)
            shadowOf(w).setBoundsInScreen(bounds)
            shadowOf(w).setActive(active)
            if (pkg != null) shadowOf(w).setRoot(AccessibilityNodeInfo.obtain().apply { packageName = pkg })
        }

    @Test fun `reads kind, bounds and active flag of each window, and the package of application windows only`() {
        shadowOf(service).setWindows(
            listOf(
                window("com.google.android.inputmethod.latin", AccessibilityWindowInfo.TYPE_INPUT_METHOD, Rect(0, 600, 2376, 1080)),
                window(GamePackages.GLOBAL, AccessibilityWindowInfo.TYPE_APPLICATION, Rect(0, 0, 2376, 1080), active = true),
                window("com.android.systemui", AccessibilityWindowInfo.TYPE_SYSTEM, Rect(0, 0, 2376, 80)),
                window(service.packageName, AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY, Rect(2200, 500, 2376, 676)),
                window("com.android.systemui", AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER, Rect(1170, 0, 1206, 1080)),
                window(null, AccessibilityWindowInfo.TYPE_MAGNIFICATION_OVERLAY, Rect(0, 0, 10, 10)),
            ),
        )
        assertThat(env.windows()).containsExactly(
            ScreenWindow(null, WindowKind.INPUT_METHOD, 0, 600, 2376, 1080),
            ScreenWindow(GamePackages.GLOBAL, WindowKind.APPLICATION, 0, 0, 2376, 1080, active = true),
            ScreenWindow(null, WindowKind.SYSTEM, 0, 0, 2376, 80),
            ScreenWindow(null, WindowKind.ACCESSIBILITY_OVERLAY, 2200, 500, 2376, 676),
            ScreenWindow(null, WindowKind.SPLIT_SCREEN_DIVIDER, 1170, 0, 1206, 1080),
            ScreenWindow(null, WindowKind.OTHER, 0, 0, 10, 10),
        ).inOrder()
    }

    @Test fun `active package comes from the active window root`() {
        shadowOf(service).setRootInActiveWindow(AccessibilityNodeInfo.obtain().apply { packageName = GamePackages.GLOBAL })
        assertThat(env.activePackage()).isEqualTo(GamePackages.GLOBAL)
        shadowOf(service).setRootInActiveWindow(null)
        assertThat(env.activePackage()).isNull()
    }

    @Test fun `locked while the keyguard is up or the screen is off`() {
        val power = shadowOf(service.getSystemService(PowerManager::class.java))
        val keyguard = shadowOf(service.getSystemService(KeyguardManager::class.java))
        power.setIsInteractive(true)
        keyguard.setKeyguardLocked(false)
        assertThat(env.isLockedOrScreenOff()).isFalse()
        assertThat(env.isScreenOn()).isTrue()

        keyguard.setKeyguardLocked(true)
        assertThat(env.isLockedOrScreenOff()).isTrue()

        keyguard.setKeyguardLocked(false)
        power.setIsInteractive(false)
        assertThat(env.isLockedOrScreenOff()).isTrue()
        assertThat(env.isScreenOn()).isFalse()
    }

    @Test fun `screen size is the real landscape size`() {
        val screen = env.screen()
        assertThat(screen.width).isGreaterThan(screen.height)
    }
}
