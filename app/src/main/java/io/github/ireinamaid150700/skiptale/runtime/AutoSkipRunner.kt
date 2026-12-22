package io.github.ireinamaid150700.skiptale.runtime

import android.os.SystemClock
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.diag.SceneAnnotator
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipEngine
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.PickupBlacklist
import io.github.ireinamaid150700.skiptale.core.engine.TapReason
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.game.RunConditions
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.vision.DialogueDetector
import io.github.ireinamaid150700.skiptale.input.TouchInput
import io.github.ireinamaid150700.skiptale.log.AppLog
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.opencv.core.Mat
import kotlin.coroutines.cancellation.CancellationException

/**
 * Vòng lặp AutoSkip: mỗi [tick] kiểm tra điều kiện chạy, lấy một khung, nhận diện, hỏi engine
 * rồi chạm (nếu có). Chỉ chạy trên một coroutine: [engine] không an toàn khi gọi từ nhiều luồng.
 *
 * @param frames khung BGR mới nhất, hoặc `null` khi chưa có khung mới. Runner giải phóng mọi khung nhận được.
 * @param touch chạm trên màn hình thật; gọi từ luồng của coroutine (Accessibility tự khóa bên trong).
 * @param settings đọc lại ở mỗi khung, để thay đổi cài đặt có hiệu lực ngay.
 */
class AutoSkipRunner(
    private val frames: () -> Mat?,
    private val touch: TouchInput,
    private val settings: () -> AutoSkipSettings,
    private val detector: DialogueDetector = DialogueDetector(),
    private val engine: AutoSkipEngine = AutoSkipEngine(),
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val pickupText: (Mat, Box) -> String = PickupTextRecognizer::read,
) {
    /** Giá trị `scene.talk` của khung trước; `null` trước khung đầu tiên. */
    private var lastTalk: Boolean? = null

    /**
     * Bỏ khung kế tiếp mà không xử lý. Lúc bị chặn runner không lấy khung, nên khung đầu tiên lấy được sau đó
     * có thể là ảnh cũ còn trong ImageReader (từ trước khi bị chặn); chạm theo ảnh cũ có thể trúng chỗ sai.
     */
    private var discardNextFrame = true

    /** Chạy [tick] liên tục cho tới khi coroutine bị hủy. */
    suspend fun run() {
        while (currentCoroutineContext().isActive) {
            delay(tick())
        }
    }

    /**
     * Xử lý một khung và trả số ms cần chờ trước lần gọi kế tiếp. Không ném lỗi, trừ
     * [CancellationException]: lỗi khác được log và trả [ERROR_INTERVAL_MS].
     */
    fun tick(): Long {
        var frame: Mat? = null
        try {
            SkipTaleAccessibilityService.instance?.refreshForeground()

            val blocking = RunConditions(
                enabled = AppState.autoSkipEnabled.value,
                accessibilityConnected = AppState.accessibilityConnected.value,
                captureActive = AppState.captureActive.value,
                gameForeground = AppState.gameForeground.value,
            ).blockingStatus()
            if (blocking != null) {
                engine.reset()
                discardNextFrame = true
                publishStatus(blocking)
                return BLOCKED_INTERVAL_MS
            }

            val current = frames() ?: return NO_FRAME_INTERVAL_MS
            frame = current
            // Khung rỗng không được vào FrameRing (LogExporter sẽ ném lỗi khi ghi nó).
            if (current.empty()) return NO_FRAME_INTERVAL_MS
            if (discardNextFrame) {
                discardNextFrame = false
                return NO_FRAME_INTERVAL_MS
            }

            val currentSettings = settings()
            val scene = detector.detect(current)
            val step = engine.step(
                scene,
                current.cols(),
                current.rows(),
                currentSettings,
                clock(),
            )

            val tap = step.tap
            if (tap != null) {
                val blockedPickup = tap.reason == TapReason.PICKUP && scene.pickups.isNotEmpty() && run {
                    val text = pickupText(current, scene.pickups.first())
                    val skipped = PickupBlacklist.shouldSkip(
                        ocrText = text,
                        mode = currentSettings.pickupFilterMode,
                        customBlacklist = currentSettings.pickupBlacklist,
                        customWhitelist = currentSettings.pickupWhitelist,
                    )
                    if (skipped) AppLog.i("pickup skipped (${currentSettings.pickupFilterMode}): $text")
                    skipped
                }
                if (!blockedPickup) {
                    // Kiểm tra lại cửa sổ active ngay trước khi chạm: nếu người dùng vừa thoát ra màn hình chính
                    // trong lúc đang nhận diện khung hình cũ thì bỏ chạm ngay.
                    SkipTaleAccessibilityService.instance?.refreshForeground()
                    if (!AppState.autoSkipEnabled.value || !AppState.gameForeground.value) {
                        AppLog.i("tap ${tap.reason} skipped: left game foreground")
                    } else {
                        // geometry về null khi service chụp vừa dừng: bỏ lần chạm này thay vì ném NPE.
                        val geometry = AppState.geometry
                        if (geometry == null) {
                            AppLog.w("tap ${tap.reason} skipped: no geometry")
                        } else {
                            val screen = geometry.toScreen(tap.point)
                            val ok = touch.tap(screen)
                            AppLog.i(
                                "tap ${tap.reason} frame=${tap.point.x},${tap.point.y} " +
                                    "screen=${screen.x},${screen.y} ok=$ok",
                            )
                        }
                    }
                }
            }

            if (tap != null || scene.talk != lastTalk) {
                AppState.frameRing.push(SceneAnnotator.annotate(current, scene, tap))
            }
            lastTalk = scene.talk

            publishStatus(step.status)
            return step.nextIntervalMs
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // AppLog.e ghi logcat trước rồi mới ghi file; lỗi ghi file không được làm dừng runner.
            runCatching { AppLog.e("tick failed", t) }
            return ERROR_INTERVAL_MS
        } finally {
            // Mỗi khung do frames() cấp được giải phóng đúng một lần, ở đây.
            frame?.release()
        }
    }

    /** Gán trạng thái và log khi đổi, để theo dõi qua logcat (đèn báo chưa có ở Task 16). */
    private fun publishStatus(status: RunnerStatus) {
        if (AppState.status.value != status) {
            AppState.status.value = status
            AppLog.i("status=$status")
        }
    }

    companion object {
        /** Chờ khi bị chặn (tắt, thiếu quyền, không ở game). */
        const val BLOCKED_INTERVAL_MS = 500L

        /** Chờ khi chưa có khung mới hoặc khung rỗng. */
        const val NO_FRAME_INTERVAL_MS = 100L

        /** Chờ sau một tick lỗi. */
        const val ERROR_INTERVAL_MS = 500L
    }
}
