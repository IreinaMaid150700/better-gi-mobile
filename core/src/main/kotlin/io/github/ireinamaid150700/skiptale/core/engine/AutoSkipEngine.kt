package io.github.ireinamaid150700.skiptale.core.engine

import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import io.github.ireinamaid150700.skiptale.core.vision.Scene
import kotlin.random.Random

/** Lý do của một lần chạm. */
enum class TapReason { ADVANCE, EXCLAMATION, ORANGE, OPTION_FIRST, OPTION_LAST, OPTION_RANDOM, BLACK_SCREEN }

/** Một lần chạm tại [point] trên khung chuẩn hóa. */
data class Tap(val point: FramePoint, val reason: TapReason)

/** Kết quả một bước: chạm tối đa một lần ([tap]), trạng thái, và khoảng chờ tới khung kế tiếp (ms). */
data class EngineStep(val tap: Tap?, val status: RunnerStatus, val nextIntervalMs: Long)

/**
 * Quyết định chạm cho từng khung hình theo spec mục 4.
 *
 * Thứ tự chọn: chấm than, rồi bong bóng chữ cam, rồi theo [AutoSkipSettings.optionStrategy].
 * Với [OptionStrategy.NONE], khi lựa chọn đang hiện thì không chạm gì, kể cả điểm tua.
 * Màn đen chỉ xét khi không ở hội thoại. Không an toàn khi gọi từ nhiều luồng cùng lúc.
 *
 * @param random nguồn ngẫu nhiên cho [OptionStrategy.RANDOM]; test truyền `Random(seed)` để kết quả cố định.
 */
class AutoSkipEngine(private val random: Random = Random.Default) {
    private var lastTalkAt: Long? = null
    private var lastAdvanceTap: Long? = null
    private var lastOptionTap: Long? = null
    private var lastBlackTap: Long? = null
    private var optionsSince: Long? = null

    /** Xử lý [scene] của khung [frameWidth] × [frameHeight] tại thời điểm [nowMs]. */
    fun step(scene: Scene, frameWidth: Int, frameHeight: Int, settings: AutoSkipSettings, nowMs: Long): EngineStep {
        val now = nowMs
        val adv = TapPoints.advance(frameWidth, frameHeight)
        if (!scene.talk) {
            optionsSince = null
            val tap = if (scene.isClickableBlack && elapsed(lastBlackTap, now) >= BLACK_TAP_COOLDOWN_MS)
                Tap(adv, TapReason.BLACK_SCREEN).also { lastBlackTap = now } else null
            val fast = lastTalkAt != null && now - lastTalkAt!! <= ACTIVE_WINDOW_MS
            return EngineStep(tap, RunnerStatus.IDLE, if (fast) FAST_INTERVAL_MS else IDLE_INTERVAL_MS)
        }
        lastTalkAt = now
        if (scene.hasOptions) {
            if (settings.optionStrategy == OptionStrategy.NONE) {
                optionsSince = null
                return EngineStep(null, RunnerStatus.WAITING_USER_OPTION, FAST_INTERVAL_MS)
            }
            val since = optionsSince ?: now.also { optionsSince = it }
            if (now - since < settings.delayBeforeChooseMs || elapsed(lastOptionTap, now) < OPTION_TAP_COOLDOWN_MS)
                return EngineStep(null, RunnerStatus.IN_TALK, FAST_INTERVAL_MS)
            val tap = scene.exclamation?.let { Tap(it.center, TapReason.EXCLAMATION) }
                ?: scene.bubbles.firstOrNull { it.orange }?.let { Tap(it.box.center, TapReason.ORANGE) }
                ?: when (settings.optionStrategy) {
                    OptionStrategy.FIRST -> Tap(scene.bubbles.first().box.center, TapReason.OPTION_FIRST)
                    OptionStrategy.RANDOM -> Tap(scene.bubbles.random(random).box.center, TapReason.OPTION_RANDOM)
                    else -> Tap(scene.bubbles.last().box.center, TapReason.OPTION_LAST)
                }
            lastOptionTap = now; optionsSince = null
            return EngineStep(tap, RunnerStatus.IN_TALK, FAST_INTERVAL_MS)
        }
        optionsSince = null
        val tap = if (settings.quickSkip && elapsed(lastAdvanceTap, now) >= ADVANCE_MIN_GAP_MS)
            Tap(adv, TapReason.ADVANCE).also { lastAdvanceTap = now } else null
        return EngineStep(tap, RunnerStatus.IN_TALK, FAST_INTERVAL_MS)
    }

    /** Xóa mọi mốc thời gian, như lúc mới tạo. */
    fun reset() {
        lastTalkAt = null
        lastAdvanceTap = null
        lastOptionTap = null
        lastBlackTap = null
        optionsSince = null
    }

    private fun elapsed(t: Long?, now: Long): Long = if (t == null) Long.MAX_VALUE else now - t

    companion object {
        /** Hai lần chạm tua cách nhau ít nhất (ms). */
        const val ADVANCE_MIN_GAP_MS = 200L

        /** Hai lần chạm lựa chọn cách nhau ít nhất (ms). */
        const val OPTION_TAP_COOLDOWN_MS = 800L

        /** Hai lần chạm màn đen cách nhau ít nhất (ms). */
        const val BLACK_TAP_COOLDOWN_MS = 1200L

        /** Giữ tần suất nhanh trong khoảng này (ms) kể từ lần cuối thấy hội thoại. */
        const val ACTIVE_WINDOW_MS = 10_000L

        /** Khoảng chụp khi đang hoặc vừa hội thoại (ms). */
        const val FAST_INTERVAL_MS = 100L

        /** Khoảng chụp khi rảnh (ms). */
        const val IDLE_INTERVAL_MS = 500L
    }
}
