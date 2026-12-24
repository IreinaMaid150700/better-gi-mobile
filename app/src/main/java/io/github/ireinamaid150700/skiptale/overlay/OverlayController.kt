package io.github.ireinamaid150700.skiptale.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.capture.ScreenMetrics
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.game.BubbleOwner
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.game.bubbleOwner
import io.github.ireinamaid150700.skiptale.core.geometry.BubblePlacement
import io.github.ireinamaid150700.skiptale.core.geometry.ScreenBox
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.core.music.MusicShownState
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.music.MeasureStatus
import io.github.ireinamaid150700.skiptale.music.MusicMeasure
import io.github.ireinamaid150700.skiptale.music.MusicPlay
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Nút nổi: một bong bóng trắng [BUBBLE_DP] dp, một icon ở giữa báo trạng thái của phần đang nhận cú chạm ([bubbleOwner]).
 * Chạm: bật/tắt tự động; khi công cụ Đo 千音雅集 đang bật thì bắt đầu hoặc dừng một lần đo; ở chế độ 千音雅集 hoặc khi công
 * cụ Tự chơi thử đang bật thì chuyển cho [MusicPlay]. Giữ lâu: mở SkipTale. Kéo: đổi vị trí, không lưu; mỗi lần hiện
 * đặt lại ở vị trí mặc định ([BubblePlacement.defaultPosition]). Ở chế độ 千音雅集, thả nút sau khi kéo hoặc bắt đầu chơi
 * mà nút giao vùng cấm thì nút về vị trí mặc định. Vị trí nút được ghi vào [AppState.bubbleBounds].
 * Nhờ `FLAG_LAYOUT_IN_SCREEN` và `layoutInDisplayCutoutMode` (ALWAYS từ API 30, SHORT_EDGES từ API 28), `lp.x`, `lp.y` và
 * [AppState.bubbleBounds] là tọa độ màn hình thật, không bị đẩy lệch bởi tai thỏ.
 * Cửa sổ `TYPE_ACCESSIBILITY_OVERLAY` của [service] nên không cần quyền hiển thị đè.
 * Mọi hàm gọi trên main thread, sau `onServiceConnected`.
 */
class OverlayController(private val service: AccessibilityService) {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null

    /** Coroutine theo dõi [AppState] để đổi icon; tạo ở [show], hủy ở [hide]. */
    private var scope: CoroutineScope? = null

    /** WindowManager của chính Accessibility service (mang token của service). */
    private val windowManager: WindowManager
        get() = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    fun show() {
        if (root != null) return
        val size = dp(BUBBLE_DP)
        val (startX, startY) = startPosition(size)
        val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
            // Tọa độ tính trên cả màn hình thật; không cho hệ thống đẩy cửa sổ ra khỏi vùng tai thỏ (như UidCoverController).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val icon = ImageView(service).apply {
            layoutParams = FrameLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER)
        }
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(service.getColor(R.color.st_bubble_background))
        }
        val bubble = FrameLayout(service).apply {
            background = circle
            addView(icon)
            setOnClickListener { onBubbleClick() }
            // Thao tác tay do BubbleTouchListener xử lý hết; listener này để TalkBack biết có hành động giữ lâu.
            setOnLongClickListener {
                openApp(requestCapture = false)
                true
            }
            setOnTouchListener(BubbleTouchListener(lp))
        }
        windowManager.addView(bubble, lp)
        root = bubble
        params = lp
        publishBounds()
        observeStatus(bubble, circle, icon)
        observePlaying()
    }

    /** Ghi vị trí hiện tại của nút vào [AppState.bubbleBounds]; nút không hiện thì ghi `null`. */
    private fun publishBounds() {
        val lp = params
        AppState.bubbleBounds.value =
            if (lp == null || root?.visibility != View.VISIBLE) null else ScreenBox(lp.x, lp.y, lp.x + lp.width, lp.y + lp.height)
    }

    fun hide() {
        scope?.cancel()
        scope = null
        mainHandler.removeCallbacksAndMessages(null)
        val view = root ?: return
        root = null
        params = null
        publishBounds()
        try {
            windowManager.removeView(view)
        } catch (e: IllegalArgumentException) {
            AppLog.w("overlay already removed")
        }
    }

    /**
     * Đưa nút nổi lên trên mọi cửa sổ phủ khác của app (mảng che UID), giữ nguyên vị trí người dùng đã kéo.
     * Cửa sổ cùng loại thêm sau nằm trên, nên gỡ rồi thêm lại với cùng tham số.
     */
    fun raise() {
        val view = root ?: return
        val lp = params ?: return
        try {
            windowManager.removeViewImmediate(view)
            windowManager.addView(view, lp)
        } catch (e: RuntimeException) {
            AppLog.e("overlay raise failed", e)
        }
    }

    /**
     * Ẩn ([visible] = false) hoặc hiện lại nút nổi mà không gỡ cửa sổ, để giữ vị trí người dùng đã kéo.
     * Cửa sổ có view gốc `GONE` không được vẽ và không nhận chạm. Chưa [show] thì không làm gì.
     */
    fun setVisible(visible: Boolean) {
        root?.visibility = if (visible) View.VISIBLE else View.GONE
        publishBounds()
    }

    /**
     * Vị trí khi hiện ([BubblePlacement.defaultPosition]): mép phải nút cách mép phải màn 24 dp, tâm nút ở giữa chiều cao
     * của màn hình ngang, vì game chạy ngang. Lúc máy đang dọc, nút nằm ngoài màn hình và hiện lại khi xoay ngang.
     */
    private fun startPosition(sizePx: Int): Pair<Int, Int> = placement().defaultPosition(sizePx)

    /** Màn ngang: cạnh dài là chiều rộng, cạnh ngắn là chiều cao, kể cả khi máy đang dọc. */
    private fun placement(): BubblePlacement {
        val (w, h) = ScreenMetrics.realSize(service)
        return BubblePlacement(max(w, h), min(w, h), service.resources.displayMetrics.density)
    }

    /** Phần đang nhận cú chạm là phiên tự chơi, nên vùng cấm của nút nổi có hiệu lực. */
    private fun forbiddenZonesApply(): Boolean =
        bubbleOwner(SettingsRepository.get(service).mode.value, AppState.exclusiveTool.value) == BubbleOwner.MUSIC_PLAY

    /**
     * Nút đang giao vùng cấm thì đưa về vị trí mặc định và ghi một dòng log ([reason] là lúc nào). Chỉ xét khi máy đang
     * ngang và phần nhận chạm là phiên tự chơi; ghi lại [AppState.bubbleBounds] sau khi đổi vị trí.
     */
    private fun resetIfForbidden(reason: String) {
        val view = root ?: return
        val lp = params ?: return
        val (w, h) = ScreenMetrics.realSize(service)
        if (w <= h || !forbiddenZonesApply()) return
        val placement = placement()
        if (!placement.intersectsForbidden(lp.x, lp.y, lp.width)) return
        val (x, y) = placement.defaultPosition(lp.width)
        AppLog.i("bubble in a forbidden zone at ${lp.x},${lp.y} ($reason): back to default $x,$y")
        lp.x = x
        lp.y = y
        try {
            windowManager.updateViewLayout(view, lp)
        } catch (e: IllegalArgumentException) {
            AppLog.w("overlay already removed")
        }
        publishBounds()
    }

    /** Phiên tự chơi chuyển sang đang chơi mà nút đang giao vùng cấm thì nút về vị trí mặc định. */
    private fun observePlaying() {
        val s = scope ?: return
        s.launch {
            AppState.musicSession.collect { session ->
                if (session == MusicSessionState.PLAYING) resetIfForbidden("start of play")
            }
        }
    }

    /**
     * Icon, màu, viền và nhãn đọc màn hình bám theo phần đang nhận cú chạm ([bubbleStyle]), trong suốt thời gian nút nổi
     * hiện.
     */
    private fun observeStatus(bubble: View, background: GradientDrawable, icon: ImageView) {
        val s = CoroutineScope(Dispatchers.Main).also { scope = it }
        s.launch {
            combine(
                AppState.shownStatus,
                AppState.exclusiveTool,
                AppState.measureStatus,
                SettingsRepository.get(service).mode,
                AppState.musicShownState,
                ::bubbleStyle,
            ).collect { style ->
                val color = service.getColor(style.color)
                icon.setImageResource(style.icon)
                icon.imageTintList = ColorStateList.valueOf(color)
                icon.imageTintMode = PorterDuff.Mode.SRC_IN
                background.setStroke(dp(BORDER_DP), color)
                bubble.contentDescription = service.getString(style.label)
            }
        }
    }

    /**
     * Bật/tắt tự động. Bật mà chưa chụp màn hình thì mở MainActivity để tự mở hộp thoại xin quyền.
     * Công cụ Đo đang bật thì chuyển cho [MusicMeasure]; phiên tự chơi nhận cú chạm thì chuyển cho [MusicPlay]. Hai trường
     * hợp đó AutoSkip giữ nguyên tắt.
     */
    private fun onBubbleClick() {
        when (bubbleOwner(SettingsRepository.get(service).mode.value, AppState.exclusiveTool.value)) {
            BubbleOwner.MUSIC_MEASURE -> {
                MusicMeasure.onBubbleClick(service)
                return
            }
            BubbleOwner.MUSIC_PLAY -> {
                MusicPlay.onBubbleClick(service)
                return
            }
            BubbleOwner.AUTO_SKIP -> Unit
        }
        val turnOn = !AppState.autoSkipEnabled.value
        AppState.autoSkipEnabled.value = turnOn
        if (turnOn && !AppState.captureActive.value) openApp(requestCapture = true)
    }

    private fun openApp(requestCapture: Boolean) {
        service.startActivity(
            Intent(service, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_REQUEST_CAPTURE, requestCapture),
        )
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).roundToInt()

    /**
     * Phân biệt chạm, giữ lâu và kéo. Mọi sự kiện đều được tiêu thụ để không lọt xuống game.
     * Chạm gọi [View.performClick], nên TalkBack cũng bật/tắt được qua cùng một đường.
     */
    @SuppressLint("ClickableViewAccessibility")
    private inner class BubbleTouchListener(private val lp: WindowManager.LayoutParams) : View.OnTouchListener {
        private val touchSlop = ViewConfiguration.get(service).scaledTouchSlop
        private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var maxX = 0
        private var maxY = 0
        private var dragging = false
        private var longPressed = false

        private val openAppOnLongPress = Runnable {
            longPressed = true
            openApp(requestCapture = false)
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    longPressed = false
                    val (w, h) = ScreenMetrics.realSize(service)
                    maxX = max(0, w - v.width)
                    maxY = max(0, h - v.height)
                    mainHandler.postDelayed(openAppOnLongPress, longPressTimeout)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        mainHandler.removeCallbacks(openAppOnLongPress)
                    }
                    if (dragging) {
                        lp.x = (startX + dx.roundToInt()).coerceIn(0, maxX)
                        lp.y = (startY + dy.roundToInt()).coerceIn(0, maxY)
                        windowManager.updateViewLayout(v, lp)
                        publishBounds()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(openAppOnLongPress)
                    if (dragging) resetIfForbidden("drop") else if (!longPressed) v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> mainHandler.removeCallbacks(openAppOnLongPress)
            }
            return true
        }
    }

    private companion object {
        const val BUBBLE_DP = 56
        const val ICON_DP = 24
        const val BORDER_DP = 2
    }
}

/** Icon, màu (icon và viền) và nhãn đọc màn hình của nút nổi. */
internal data class BubbleStyle(@DrawableRes val icon: Int, @ColorRes val color: Int, @StringRes val label: Int)

/**
 * Kiểu nút nổi theo phần đang nhận cú chạm ([bubbleOwner] của [mode] và [tool]): công cụ Đo theo [measure], phiên tự chơi
 * theo [music] ([musicBubbleStyle]), còn lại theo trạng thái AutoSkip [status].
 */
internal fun bubbleStyle(
    status: RunnerStatus,
    tool: ExclusiveTool,
    measure: MeasureStatus,
    mode: AppMode = AppMode.AUTO_SKIP,
    music: MusicShownState = MusicShownState.READY,
): BubbleStyle = when (bubbleOwner(mode, tool)) {
    BubbleOwner.MUSIC_MEASURE -> when (measure) {
        is MeasureStatus.Running ->
            BubbleStyle(R.drawable.ic_photo_camera, R.color.st_bubble_measure_running, R.string.overlay_measure_running)
        is MeasureStatus.Stopping ->
            BubbleStyle(R.drawable.ic_photo_camera, R.color.st_bubble_measure_stopping, R.string.overlay_measure_stopping)
        else -> BubbleStyle(R.drawable.ic_photo_camera, R.color.st_bubble_measure_ready, R.string.overlay_measure_ready)
    }
    BubbleOwner.MUSIC_PLAY -> musicBubbleStyle(music)
    BubbleOwner.AUTO_SKIP -> BubbleStyle(bubbleIcon(status), bubbleColor(status), bubbleLabel(status))
}

/** Bốn trạng thái nút nổi của phiên tự chơi (đặc tả Designer mục 4): icon, màu dùng lại màu đã có, nhãn đọc màn hình. */
internal fun musicBubbleStyle(state: MusicShownState): BubbleStyle = when (state) {
    MusicShownState.READY -> BubbleStyle(R.drawable.ic_play_circle, R.color.st_bubble_idle, R.string.overlay_music_ready)
    MusicShownState.PLAYING -> BubbleStyle(R.drawable.ic_music_note, R.color.st_bubble_talk, R.string.overlay_music_playing)
    MusicShownState.PAUSED -> BubbleStyle(R.drawable.ic_status_pause, R.color.st_bubble_paused, R.string.overlay_music_paused)
    MusicShownState.NEED_CAPTURE -> BubbleStyle(R.drawable.ic_status_error, R.color.st_bubble_need, R.string.overlay_music_need)
}

/** Icon theo trạng thái AutoSkip. */
@DrawableRes
internal fun bubbleIcon(status: RunnerStatus): Int = when (status) {
    RunnerStatus.OFF -> R.drawable.ic_status_off
    RunnerStatus.NEED_ACCESSIBILITY, RunnerStatus.NEED_CAPTURE -> R.drawable.ic_status_error
    RunnerStatus.PAUSED_NOT_GAME -> R.drawable.ic_status_pause
    RunnerStatus.IDLE -> R.drawable.ic_status_idle
    RunnerStatus.IN_TALK -> R.drawable.ic_status_talk
    RunnerStatus.WAITING_USER_OPTION -> R.drawable.ic_status_option
}

/** Nhãn đọc màn hình: trạng thái, rồi chạm và giữ sẽ làm gì. */
@StringRes
internal fun bubbleLabel(status: RunnerStatus): Int = when (status) {
    RunnerStatus.OFF -> R.string.overlay_off
    RunnerStatus.NEED_ACCESSIBILITY, RunnerStatus.NEED_CAPTURE -> R.string.overlay_need
    RunnerStatus.PAUSED_NOT_GAME -> R.string.overlay_paused
    RunnerStatus.IDLE -> R.string.overlay_idle
    RunnerStatus.IN_TALK -> R.string.overlay_talk
    RunnerStatus.WAITING_USER_OPTION -> R.string.overlay_waiting
}

/** Màu của icon và viền. */
@ColorRes
internal fun bubbleColor(status: RunnerStatus): Int = when (status) {
    RunnerStatus.OFF -> R.color.st_bubble_off
    RunnerStatus.NEED_ACCESSIBILITY, RunnerStatus.NEED_CAPTURE -> R.color.st_bubble_need
    RunnerStatus.PAUSED_NOT_GAME -> R.color.st_bubble_paused
    RunnerStatus.IDLE -> R.color.st_bubble_idle
    RunnerStatus.IN_TALK -> R.color.st_bubble_talk
    RunnerStatus.WAITING_USER_OPTION -> R.color.st_bubble_waiting
}
