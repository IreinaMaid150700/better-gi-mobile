package io.github.ireinamaid150700.skiptale

import androidx.annotation.MainThread
import io.github.ireinamaid150700.skiptale.core.diag.FrameRing
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.game.ForegroundTracker
import io.github.ireinamaid150700.skiptale.core.game.RunConditions
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.game.shownRunnerStatus
import io.github.ireinamaid150700.skiptale.core.geometry.CaptureGeometry
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.music.MeasureStatus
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

    @Volatile
    var geometry: CaptureGeometry? = null
}
