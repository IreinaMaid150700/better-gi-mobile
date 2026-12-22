package io.github.ireinamaid150700.skiptale.a11y

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.accessibility.AccessibilityWindowInfo
import io.github.ireinamaid150700.skiptale.capture.ScreenMetrics
import io.github.ireinamaid150700.skiptale.core.game.ScreenShape
import io.github.ireinamaid150700.skiptale.core.game.ScreenWindow
import io.github.ireinamaid150700.skiptale.core.game.WindowKind
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.overlay.CoverEnvironment

/**
 * Những gì mảng che UID đọc từ hệ thống, lấy qua dịch vụ Trợ năng.
 * Mỗi cửa sổ chỉ lấy loại, khung trên màn hình và cờ active; tên gói chỉ đọc cho cửa sổ ứng dụng, vì luật chỉ cần ở đó.
 * Không đọc nội dung bên trong cửa sổ.
 */
class ServiceCoverEnvironment(
    private val service: AccessibilityService,
    private val active: () -> String?,
) : CoverEnvironment {

    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val power = service.getSystemService(PowerManager::class.java)
    private val displays = service.getSystemService(DisplayManager::class.java)

    /** Lần đọc trước có lỗi không: chỉ ghi log khi chuyển từ đọc được sang lỗi, để không lặp mỗi 500 ms. */
    private var readFailing = false

    override fun windows(): List<ScreenWindow>? = try {
        service.windows.map { it.toScreenWindow() }.also { readFailing = false }
    } catch (e: RuntimeException) {
        if (!readFailing) AppLog.w("uid cover windows unreadable: ${e.javaClass.simpleName}")
        readFailing = true
        null
    }

    override fun activePackage(): String? = active()

    override fun isLockedOrScreenOff(): Boolean = keyguard.isKeyguardLocked || !power.isInteractive

    override fun isScreenOn(): Boolean = power.isInteractive

    override fun screen(): ScreenShape {
        val (w, h) = ScreenMetrics.realSize(service)
        return ScreenShape(w, h, displays.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0)
    }
}

/** Đọc gốc cửa sổ (một lần gọi IPC) chỉ khi là cửa sổ ứng dụng; loại khác để tên gói `null`. */
internal fun AccessibilityWindowInfo.toScreenWindow(): ScreenWindow {
    val bounds = Rect().also { getBoundsInScreen(it) }
    val kind = windowKind(type)
    val pkg = if (kind == WindowKind.APPLICATION) {
        val node = root
        node?.packageName?.toString().also {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) node?.recycle()
        }
    } else {
        null
    }
    return ScreenWindow(pkg, kind, bounds.left, bounds.top, bounds.right, bounds.bottom, isActive)
}

internal fun windowKind(type: Int): WindowKind = when (type) {
    AccessibilityWindowInfo.TYPE_APPLICATION -> WindowKind.APPLICATION
    AccessibilityWindowInfo.TYPE_INPUT_METHOD -> WindowKind.INPUT_METHOD
    AccessibilityWindowInfo.TYPE_SYSTEM -> WindowKind.SYSTEM
    AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> WindowKind.ACCESSIBILITY_OVERLAY
    AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER -> WindowKind.SPLIT_SCREEN_DIVIDER
    else -> WindowKind.OTHER
}
