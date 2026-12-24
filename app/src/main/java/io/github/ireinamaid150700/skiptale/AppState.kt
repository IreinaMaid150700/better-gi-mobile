package io.github.ireinamaid150700.skiptale

import androidx.annotation.MainThread
import io.github.ireinamaid150700.skiptale.core.diag.FrameRing
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.game.ForegroundTracker
import io.github.ireinamaid150700.skiptale.core.game.RunConditions
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.game.shownRunnerStatus
import io.github.ireinamaid150700.skiptale.core.geometry.CaptureGeometry
import io.github.ireinamaid150700.skiptale.core.geometry.ScreenBox
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.music.MusicLastRun
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.core.music.MusicShownState
import io.github.ireinamaid150700.skiptale.core.music.play.PlayRunInfo
import io.github.ireinamaid150700.skiptale.core.music.shownMusicState
import io.github.ireinamaid150700.skiptale.music.MeasureStatus
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Trạng thái dùng chung giữa Accessibility service, service chụp màn hình và giao diện. */
object AppState {
    val autoSkipEnabled = MutableStateFlow(false)
    val accessibilityConnected = MutableStateFlow(false)

    private val _captureState = MutableStateFlow(CaptureState.IDLE)
    private val _captureActive = MutableStateFlow(false)

    /** Phiên chia sẻ màn hình; chỉ đổi qua [setCaptureState]. */
    val captureState: StateFlow<CaptureState> = _captureState.asStateFlow()

    /** Đúng khi [captureState] là [CaptureState.RUNNING]. */
    val captureActive: StateFlow<Boolean> = _captureActive.asStateFlow()

    val gameForeground = MutableStateFlow(false)
    val foregroundPackage = MutableStateFlow<String?>(null)

    @MainThread
    fun setCaptureState(next: CaptureState) {
        _captureState.value = next
        _captureActive.value = next == CaptureState.RUNNING
    }

    /** Trạng thái runner AutoSkip (đèn báo); service chụp gán [RunnerStatus.NEED_CAPTURE] khi dừng. */
    val status = MutableStateFlow<RunnerStatus>(RunnerStatus.OFF)

    /** Trạng thái hiện trên nút nổi, xem [shownRunnerStatus]. */
    val shownStatus: Flow<RunnerStatus> =
        combine(autoSkipEnabled, accessibilityConnected, captureActive, gameForeground, status) {
                enabled, accessibility, capturing, game, runner ->
            shownRunnerStatus(RunConditions(enabled, accessibility, capturing, game), runner)
        }.distinctUntilChanged()

    /** 5 khung gần nhất đã vẽ kết quả nhận diện (chưa che UID), đóng vào file xuất log. */
    val frameRing = FrameRing(5)

    /** Yêu cầu chụp ảnh mẫu (nút Chụp mẫu ở mục Chẩn đoán); [io.github.ireinamaid150700.skiptale.capture.ScreenCaptureService] xử lý. */
    val sampleRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Mỗi yêu cầu trong [sampleRequests] được trả đúng một kết quả: đã lưu ảnh hay không. */
    val sampleResults = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    val foregroundTracker = ForegroundTracker()

    private val _exclusiveTool = MutableStateFlow(ExclusiveTool.NONE)

    /**
     * Công cụ đang dùng riêng chụp và chạm (xem [ExclusiveTool]); chỉ đổi qua [setExclusiveTool]. Không lưu, nên mở lại
     * app thì luôn là [ExclusiveTool.NONE].
     */
    val exclusiveTool: StateFlow<ExclusiveTool> = _exclusiveTool.asStateFlow()

    /** Bật một công cụ thì AutoSkip tắt luôn; nút nổi không bật lại được AutoSkip cho tới khi về [ExclusiveTool.NONE]. */
    @MainThread
    fun setExclusiveTool(tool: ExclusiveTool) {
        if (tool != ExclusiveTool.NONE) autoSkipEnabled.value = false
        _exclusiveTool.value = tool
    }

    /** Trạng thái của công cụ Đo 千音雅集, cho mục Chẩn đoán và nút nổi. */
    val measureStatus = MutableStateFlow<MeasureStatus>(MeasureStatus.Idle)

    /**
     * Đổi chế độ (nút "Dùng chế độ này"): dừng cả hai chế độ rồi đặt chế độ mới ở trạng thái chưa bắt đầu. AutoSkip tắt
     * ở đây; phiên tự chơi tự dừng khi chế độ đổi (xem [io.github.ireinamaid150700.skiptale.music.MusicPlay]). Cửa sổ nút
     * nổi không bị tạo lại nên vị trí đã kéo được giữ.
     */
    @MainThread
    fun switchMode(settings: SettingsRepository, mode: AppMode) {
        autoSkipEnabled.value = false
        settings.setMode(mode)
    }

    /** Trạng thái phiên tự chơi; chỉ [io.github.ireinamaid150700.skiptale.music.MusicPlay] ghi. */
    val musicSession = MutableStateFlow(MusicSessionState.READY)

    /**
     * Lần chơi gần nhất kể từ khi app khởi động, cho thẻ "Lần chơi gần nhất"; `null` tới lần bắt đầu đầu tiên. Chỉ
     * [io.github.ireinamaid150700.skiptale.music.MusicPlay] ghi.
     */
    val musicLastRun = MutableStateFlow<MusicLastRun?>(null)

    /** Trạng thái tự chơi hiện trên nút nổi và thẻ trạng thái, xem [shownMusicState]. */
    val musicShownState: Flow<MusicShownState> =
        combine(captureActive, musicSession, ::shownMusicState).distinctUntilChanged()

    /**
     * Ngắt thử cho lần chơi kế tiếp của công cụ Tự chơi thử. Tự tắt sau một lần chơi ngắt thử tới hết bài, vì ngắt thử là
     * một lần chơi riêng. Không lưu.
     */
    val musicBreakTest = MutableStateFlow(false)

    /** Lần chơi vừa kết thúc của công cụ Tự chơi thử, cho mục Chẩn đoán; `null` tới lần đầu kể từ khi app khởi động. */
    val musicTestLastRun = MutableStateFlow<PlayRunInfo?>(null)

    /**
     * Hình chữ nhật của nút nổi trên màn hình (px, cùng hệ tọa độ với cử chỉ); `null` khi nút không hiện. Do nút nổi
     * ghi mỗi lần hiện, kéo hay ẩn. Cú chạm của app rơi vào đây phải bị bỏ, để không chạm trúng chính nút nổi.
     */
    val bubbleBounds = MutableStateFlow<ScreenBox?>(null)

    @Volatile
    var geometry: CaptureGeometry? = null
}
