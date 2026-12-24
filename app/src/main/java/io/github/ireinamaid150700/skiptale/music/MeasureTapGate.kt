package io.github.ireinamaid150700.skiptale.music

/**
 * Quyết định một lần chạm nút nổi khi công cụ Đo đang bật, để chạm dồn không bắt đầu một lần đo thừa.
 *
 * Chạm trong [quietMs] sau một lần bắt đầu, sau một lần chạm dừng, hay sau lúc lần đo kết thúc ([onRunFinished]) đều bị
 * bỏ qua. Chạm lúc lần đo đang dừng (đang dọn dẹp, nút đã đổi sang "đang dừng") cũng bị bỏ qua, dù muộn tới đâu. Chỉ dùng
 * trên main thread.
 */
internal class MeasureTapGate(private val quietMs: Long = QUIET_MS) {

    /** Lần đo hiện tại lúc chạm. */
    enum class Run { NONE, RUNNING, STOPPING }

    enum class Action { START, STOP, IGNORE }

    private var quietUntilMs: Long? = null

    /** Chạm lúc [nowMs] (đồng hồ đơn điệu) khi lần đo đang ở [run]. */
    fun onTap(nowMs: Long, run: Run): Action {
        val quiet = quietUntilMs?.let { nowMs < it } == true
        val action = when {
            quiet -> Action.IGNORE
            run == Run.NONE -> Action.START
            run == Run.RUNNING -> Action.STOP
            else -> Action.IGNORE
        }
        if (action != Action.IGNORE) quietUntilMs = nowMs + quietMs
        return action
    }

    /** Lần đo đã kết thúc hẳn lúc [nowMs], vì bất kỳ lý do gì. */
    fun onRunFinished(nowMs: Long) {
        quietUntilMs = nowMs + quietMs
    }

    companion object {
        /** Khoảng chặn chạm sau khi bắt đầu hoặc dừng. */
        const val QUIET_MS = 1_500L
    }
}
