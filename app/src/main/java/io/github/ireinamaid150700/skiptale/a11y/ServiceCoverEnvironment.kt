package io.github.ireinamaid150700.skiptale.a11y

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityWindowInfo
import io.github.ireinamaid150700.skiptale.capture.ScreenMetrics
import io.github.ireinamaid150700.skiptale.core.game.ScreenWindow
import io.github.ireinamaid150700.skiptale.core.game.WindowKind
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.overlay.CoverEnvironment

/**
 * Những gì mảng che UID đọc từ hệ thống, lấy qua dịch vụ Trợ năng.
 * Mỗi cửa sổ chỉ lấy tên gói, loại, khung trên màn hình và cờ active; không đọc nội dung bên trong.
 */
class ServiceCoverEnvironment(
    private val service: AccessibilityService,
    private val active: () -> String?,
) : CoverEnvironment {

    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val power = service.getSystemService(PowerManager::class.java)

    override fun windows(): List<ScreenWindow>? = try {
        service.windows.map { it.toScreenWindow() }
    } catch (e: RuntimeException) {
        AppLog.w("uid cover windows unreadable: ${e.javaClass.simpleName}")
        null
    }

    override fun activePackage(): String? = active()

    override fun isLocked(): Boolean = keyguard.isKeyguardLocked || !power.isInteractive

    override fun isScreenOn(): Boolean = power.isInteractive

    override fun screenSize(): Pair<Int, Int> = ScreenMetrics.realSize(service)
}

internal fun AccessibilityWindowInfo.toScreenWindow(): ScreenWindow {
    val bounds = Rect().also { getBoundsInScreen(it) }
    val node = root
    val pkg = node?.packageName?.toString()
    @Suppress("DEPRECATION")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) node?.recycle()
    return ScreenWindow(pkg, windowKind(type), bounds.left, bounds.top, bounds.right, bounds.bottom, isActive)
}

internal fun windowKind(type: Int): WindowKind = when (type) {
    AccessibilityWindowInfo.TYPE_APPLICATION -> WindowKind.APPLICATION
    AccessibilityWindowInfo.TYPE_INPUT_METHOD -> WindowKind.INPUT_METHOD
    AccessibilityWindowInfo.TYPE_SYSTEM -> WindowKind.SYSTEM
    AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> WindowKind.ACCESSIBILITY_OVERLAY
    AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER -> WindowKind.SPLIT_SCREEN_DIVIDER
    else -> WindowKind.OTHER
}
