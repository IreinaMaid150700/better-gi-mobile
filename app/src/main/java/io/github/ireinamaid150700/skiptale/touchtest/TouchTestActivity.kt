package io.github.ireinamaid150700.skiptale.touchtest

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.app.KeyguardManager
import android.provider.Settings
import android.view.Display
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.BuildConfig
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.capture.ScreenMetrics
import io.github.ireinamaid150700.skiptale.core.touch.BATCH_WINDOW_MS
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchAction
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchRecord
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import java.util.concurrent.CompletableFuture
import kotlin.math.hypot

/** Lúc ghi log, chờ lần đọc thuộc tính ColorOS thêm tối đa chừng này nếu chưa xong, ms. */
private const val COLOR_OS_WAIT_MS = 2_000L

/**
 * Màn Thử chạm (issue 8): nằm ngang, che thanh hệ thống, giữ màn hình sáng, xin tần số màn hình cao nhất.
 * Ghi mọi sự kiện chạm ở [dispatchTouchEvent] (trước giao diện), chuyển cho [TouchTestSession], và báo Không hợp lệ
 * khi bị đưa ra nền, tắt màn hình, mất focus, có cuộc gọi, hay bị tạo lại giữa chừng.
 * Màn này không phải game, nên AutoSkip tự tạm dừng khi nó đang mở.
 */
class TouchTestActivity : ComponentActivity() {

    /** Điểm chạm của 6 làn, tọa độ màn hình thật; `null` khi giao diện chưa đo xong. */
    private var lanes by mutableStateOf<List<LanePoint>?>(null)

    /** Vùng nút Dừng trên màn hình thật. */
    private var stopButton: Rect = Rect.Zero

    /** Làn đang bị chạm, để vẽ sáng. */
    private val lit = mutableStateListOf(false, false, false, false, false, false)
    private val pointerLane = HashMap<Int, Int>()

    private var message by mutableStateOf<StartBlock?>(null)

    /** Các bài sẽ chạy ở lần Bắt đầu kế tiếp. */
    private var mode by mutableStateOf(TouchTestMode.TAPS_AND_RANDOM)

    /** Thuộc tính ColorOS, đọc một lần trên luồng nền khi màn mở; lấy kết quả lúc ghi log (xem [colorOsHeader]). */
    private lateinit var colorOsProps: CompletableFuture<Map<String, String>>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Activity bị tạo lại giữa lúc chạy: lần chạy đó không còn tin được.
        if (savedInstanceState != null && TouchTestSession.active) TouchTestSession.stop(InvalidReason.RECREATED)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        requestHighestRefreshRate()
        hideSystemBars()
        colorOsProps = CompletableFuture.supplyAsync { readSystemProps(COLOR_OS_PROPS) }
        setContent {
            SkipTaleTheme {
                TouchTestScreen(
                    state = TouchTestSession.state,
                    lit = lit,
                    block = message,
                    mode = mode,
                    onMode = {
                        // Kết quả đang hiện là của bài cũ: đổi bài thì về trạng thái chờ, để Chạy lại không chạy bài khác với kết quả đang xem.
                        if (shouldDismissResult(mode, it)) TouchTestSession.dismissResult()
                        mode = it
                    },
                    onLanes = { lanes = it },
                    onStopButton = { stopButton = it },
                    onStart = ::startTest,
                    onStop = { TouchTestSession.stop(InvalidReason.USER_STOPPED) },
                    onOpenAccessibility = ::openAccessibilitySettings,
                    onClose = ::finish,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
    }

    override fun onPause() {
        if (TouchTestSession.active) TouchTestSession.stop(pauseReason(isChangingConfigurations, inCall(), screenOff()))
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        } else if (TouchTestSession.active) {
            TouchTestSession.stop(focusLossReason(isChangingConfigurations, inCall(), screenOff()))
        }
    }

    override fun onDestroy() {
        if (isFinishing) TouchTestSession.showBubble()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val handled = System.nanoTime()
        recordTouch(ev, handled)
        return super.dispatchTouchEvent(ev)
    }

    private fun startTest() {
        val points = lanes ?: return
        val accessibilityOn = AppState.accessibilityConnected.value && SkipTaleAccessibilityService.instance != null
        if (!accessibilityOn) {
            message = startBlockFor(accessibilityOn = false, autoSkipBusy = false)
            return
        }
        SkipTaleAccessibilityService.instance?.refreshForeground()
        val autoSkip = when {
            !AppState.autoSkipEnabled.value -> "off"
            !AppState.gameForeground.value -> "paused_not_game"
            else -> null
        }
        val block = startBlockFor(accessibilityOn = true, autoSkipBusy = autoSkip == null)
        if (block != null) {
            // Không xảy ra khi màn này đang mở; phòng khi trạng thái game còn cũ.
            AppLog.w("touch test refused: AutoSkip sees the game in foreground")
            message = block
            return
        }
        // block == null nghĩa là autoSkip khác null; toán tử ?: chỉ để trình biên dịch biết điều đó.
        val autoSkipMode = autoSkip ?: return
        message = null
        lit.indices.forEach { lit[it] = false }
        pointerLane.clear()
        val props = colorOsProps
        TouchTestSession.start(this, mode, points, header(), autoSkipMode, ::currentRefreshRate) {
            colorOsHeader(props, COLOR_OS_WAIT_MS)
        }
    }

    private fun screenOff(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(KeyguardManager::class.java)
        return power?.isInteractive == false || keyguard?.isKeyguardLocked == true
    }

    private fun inCall(): Boolean {
        val mode = getSystemService(AudioManager::class.java)?.mode
        return mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    /** Biến [ev] thành các [TouchRecord] (xem KDoc của kiểu đó) và chuyển cho phiên đang chạy. */
    private fun recordTouch(ev: MotionEvent, handledNanos: Long) {
        val action = when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> TouchAction.DOWN
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> TouchAction.UP
            MotionEvent.ACTION_MOVE -> TouchAction.MOVE
            MotionEvent.ACTION_CANCEL -> TouchAction.CANCEL
            else -> return
        }
        val eventNanos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ev.eventTimeNanos else ev.eventTime * 1_000_000
        val indexes = when (action) {
            TouchAction.DOWN, TouchAction.UP -> listOf(ev.actionIndex)
            else -> (0 until ev.pointerCount).toList()
        }
        val points = lanes
        for (i in indexes) {
            val x = rawX(ev, i)
            val y = rawY(ev, i)
            var lane: Int? = null
            var distance = 0f
            points?.forEachIndexed { index, p ->
                val d = hypot(p.x - x, p.y - y)
                if (lane == null || d < distance) {
                    lane = index
                    distance = d
                }
            }
            val record = TouchRecord(
                part = null,
                eventNanos = eventNanos,
                handledNanos = handledNanos,
                action = action,
                pointerId = ev.getPointerId(i),
                pointerCount = ev.pointerCount,
                x = x,
                y = y,
                lane = lane,
                distancePx = distance,
                deviceId = ev.deviceId,
                toolType = ev.getToolType(i),
                flags = ev.flags,
                pressure = ev.getPressure(i),
            )
            if (TouchTestSession.active) TouchTestSession.onTouch(record, stopButton.contains(androidx.compose.ui.geometry.Offset(x, y)))
            light(record)
        }
    }

    private fun light(record: TouchRecord) {
        when (record.action) {
            TouchAction.DOWN -> record.lane?.let { pointerLane[record.pointerId] = it }
            TouchAction.UP -> pointerLane.remove(record.pointerId)
            TouchAction.CANCEL -> pointerLane.clear()
            TouchAction.MOVE -> Unit
        }
        val active = pointerLane.values.toSet()
        lit.indices.forEach { if (lit[it] != (it in active)) lit[it] = it in active }
    }

    private fun rawX(ev: MotionEvent, i: Int): Float =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ev.getRawX(i) else ev.getX(i) + (ev.rawX - ev.x)

    private fun rawY(ev: MotionEvent, i: Int): Float =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ev.getRawY(i) else ev.getY(i) + (ev.rawY - ev.y)

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplay(): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay

    private fun currentRefreshRate(): Float = currentDisplay()?.refreshRate ?: 0f

    /** Chọn chế độ màn hình có tần số cao nhất, cùng độ phân giải với chế độ hiện tại. */
    private fun requestHighestRefreshRate() {
        val display = currentDisplay() ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    private fun header(): List<Pair<String, String>> {
        val (w, h) = ScreenMetrics.realSize(this)
        val display = currentDisplay()
        return listOf(
            "device.manufacturer" to Build.MANUFACTURER,
            "device.model" to Build.MODEL,
            "device.device" to Build.DEVICE,
            "android.release" to Build.VERSION.RELEASE,
            "android.sdk" to Build.VERSION.SDK_INT.toString(),
            "rom.display" to Build.DISPLAY,
            "rom.incremental" to Build.VERSION.INCREMENTAL,
        ) + listOf(
            "screen.real" to "${w}x$h",
            "screen.densityDpi" to ScreenMetrics.densityDpi(this).toString(),
            "display.modes" to display?.supportedModes?.joinToString(" ") { "${it.physicalWidth}x${it.physicalHeight}@${it.refreshRate}" }.orEmpty(),
            "display.preferredModeId" to window.attributes.preferredDisplayModeId.toString(),
            "batch.window.ms" to BATCH_WINDOW_MS.toString(),
            "accessibility.flag.supported" to TouchTestSession.accessibilityFlagSupported.toString(),
            "app.versionName" to BuildConfig.VERSION_NAME,
            "app.versionCode" to BuildConfig.VERSION_CODE.toString(),
        )
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            AppLog.e("no accessibility settings", e)
        }
    }
}

/**
 * Lý do dừng khi màn thử rời tiền cảnh (`onPause`). [recreating] (`isChangingConfigurations`) đứng trước: khi activity
 * bị tạo lại, `onPause` chạy trước `onCreate` của bản mới, nên không được ghi thành bị đưa ra nền.
 */
internal fun pauseReason(recreating: Boolean, inCall: Boolean, screenOff: Boolean): InvalidReason = when {
    recreating -> InvalidReason.RECREATED
    inCall -> InvalidReason.INCOMING_CALL
    screenOff -> InvalidReason.SCREEN_OFF
    else -> InvalidReason.BACKGROUND
}

/**
 * Lý do dừng khi màn thử mất focus, thứ tự như [pauseReason]. Mất focus không chỉ do thanh thông báo, nên các trường
 * hợp còn lại ghi chung là [InvalidReason.FOCUS_LOST].
 */
internal fun focusLossReason(recreating: Boolean, inCall: Boolean, screenOff: Boolean): InvalidReason = when {
    recreating -> InvalidReason.RECREATED
    inCall -> InvalidReason.INCOMING_CALL
    screenOff -> InvalidReason.SCREEN_OFF
    else -> InvalidReason.FOCUS_LOST
}

/** Lý do nút Bắt đầu không chạy. */
enum class StartBlock { ACCESSIBILITY, AUTOSKIP }

/** Lý do chặn nút Bắt đầu, hoặc null nếu chạy được. Trợ năng tắt được báo trước AutoSkip đang chạy, nên chỉ có một dòng đỏ. */
internal fun startBlockFor(accessibilityOn: Boolean, autoSkipBusy: Boolean): StartBlock? = when {
    !accessibilityOn -> StartBlock.ACCESSIBILITY
    autoSkipBusy -> StartBlock.AUTOSKIP
    else -> null
}

/** Chọn bài [chosen] khi đang ở [current]: chỉ khi đổi bài mới bỏ kết quả đang hiện; bấm lại bài đang chọn thì không đổi gì. */
internal fun shouldDismissResult(current: TouchTestMode, chosen: TouchTestMode): Boolean = chosen != current
