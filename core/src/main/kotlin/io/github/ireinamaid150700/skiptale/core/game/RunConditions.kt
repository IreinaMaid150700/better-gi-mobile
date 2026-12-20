package io.github.ireinamaid150700.skiptale.core.game

/**
 * Điều kiện để runner được nhận diện và chạm.
 *
 * @property enabled người dùng bật AutoSkip.
 * @property accessibilityConnected dịch vụ Trợ năng đang kết nối (cần để chạm).
 * @property captureActive service chụp màn hình đang chạy.
 * @property gameForeground app đang mở là Genshin.
 */
data class RunConditions(
    val enabled: Boolean,
    val accessibilityConnected: Boolean,
    val captureActive: Boolean,
    val gameForeground: Boolean,
) {
    /**
     * Trạng thái chặn runner, xét theo thứ tự [RunnerStatus.OFF], [RunnerStatus.NEED_ACCESSIBILITY],
     * [RunnerStatus.NEED_CAPTURE], [RunnerStatus.PAUSED_NOT_GAME]; `null` khi mọi điều kiện đều ổn.
     */
    fun blockingStatus(): RunnerStatus? = when {
        !enabled -> RunnerStatus.OFF
        !accessibilityConnected -> RunnerStatus.NEED_ACCESSIBILITY
        !captureActive -> RunnerStatus.NEED_CAPTURE
        !gameForeground -> RunnerStatus.PAUSED_NOT_GAME
        else -> null
    }
}
