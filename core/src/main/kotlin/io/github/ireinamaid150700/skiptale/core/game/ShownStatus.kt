package io.github.ireinamaid150700.skiptale.core.game

/**
 * Trạng thái đưa lên nút nổi. [runnerStatus] chỉ do runner ghi, và runner bắt đầu trễ vài giây sau khi chụp,
 * nên nó có thể còn giữ giá trị cũ: điều kiện hiện tại xét trước, rồi chỉ tin hai trạng thái hội thoại.
 */
fun shownRunnerStatus(conditions: RunConditions, runnerStatus: RunnerStatus): RunnerStatus =
    conditions.blockingStatus() ?: when (runnerStatus) {
        RunnerStatus.IN_TALK, RunnerStatus.WAITING_USER_OPTION -> runnerStatus
        else -> RunnerStatus.IDLE
    }
