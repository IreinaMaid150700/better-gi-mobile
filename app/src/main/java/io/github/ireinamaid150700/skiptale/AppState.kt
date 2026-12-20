package io.github.ireinamaid150700.skiptale

import io.github.ireinamaid150700.skiptale.core.game.ForegroundTracker
import io.github.ireinamaid150700.skiptale.core.geometry.CaptureGeometry
import kotlinx.coroutines.flow.MutableStateFlow

/** Trạng thái dùng chung giữa Accessibility service, service chụp màn hình và giao diện. */
object AppState {
    val autoSkipEnabled = MutableStateFlow(false)
    val tuaOnly = MutableStateFlow(false)
    val accessibilityConnected = MutableStateFlow(false)
    val captureActive = MutableStateFlow(false)
    val gameForeground = MutableStateFlow(false)
    val foregroundPackage = MutableStateFlow<String?>(null)

    val foregroundTracker = ForegroundTracker()

    @Volatile
    var geometry: CaptureGeometry? = null
}
