package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.core.music.MusicWarning

/** Toast trong game của phiên tự chơi (đặc tả Designer giai đoạn 2, mục 4, 4.2 và 5). */
enum class PlayToast {
    /** `music_no_lanes_toast`: bấm bắt đầu mà không thấy 6 cột. */
    NO_LANES,

    /** `music_resume_no_lanes_toast`: bấm chơi tiếp, game ở phía trước mà không thấy 6 cột. */
    RESUME_NO_LANES,

    /** `music_resume_hint`: bấm chơi tiếp khi game chưa ở phía trước. */
    RESUME_HINT,

    /** `music_gesture_toast`: từ 3 cử chỉ bị Android hủy trong 5 giây khi đang chơi. */
    GESTURES_CANCELLED,

    /** `music_background_toast`: một ứng dụng hệ thống đã biết đẩy game ra nền. */
    PUSHED_TO_BACKGROUND,
}

/** Vì sao một lần chơi kết thúc. */
enum class SessionStopReason {
    /** Chủ chạm nút nổi lúc đang chơi: lưu khung màn kết quả. */
    USER,

    /** Mất Trợ năng. */
    ACCESSIBILITY_OFF,

    /** Mất chia sẻ màn hình. */
    CAPTURE_STOPPED,

    /** Đổi chế độ, hoặc tắt công cụ Tự chơi thử: nút nổi không còn thuộc phiên tự chơi. */
    OWNER_CHANGED,
}

/** Việc phần chạy của app phải làm sau mỗi lần gọi [PlaySession]. */
sealed interface SessionAction {
    /** Mở SkipTale để xin quyền chụp màn hình; không bắt đầu chơi. */
    data object RequestCapture : SessionAction

    /** Tìm 6 cột trên các khung tới rồi gọi [PlaySession.onLanes]. [resume]: để chơi tiếp sau tạm dừng. */
    data class FindLanes(val resume: Boolean) : SessionAction

    /** Bắt đầu một lần chơi mới: đếm nốt về 0, xóa cảnh báo cũ. */
    data object Start : SessionAction

    /** Chơi tiếp lần chơi đang tạm dừng, giữ số đếm. Làn vừa tìm lại được dùng cho phần còn lại của lần chơi. */
    data object Resume : SessionAction

    /** Ngừng chạm (nhả mọi làn) vì game rời phía trước; lần chơi vẫn mở. */
    data object Pause : SessionAction

    /** Kết thúc lần chơi đang mở. */
    data class Stop(val reason: SessionStopReason) : SessionAction

    data class Toast(val toast: PlayToast) : SessionAction

    /** Dòng cảnh báo của lần chơi đổi (thẻ "Lần chơi gần nhất"). */
    data class Warn(val warning: MusicWarning) : SessionAction

    /** Cú chạm nút nổi bị bỏ qua; chỉ ghi log. */
    data class TapIgnored(val why: String) : SessionAction
}

/**
 * Phiên tự chơi 千音雅集 (đặc tả Designer giai đoạn 2, mục 4 và 5; kế hoạch #13 và #16): trạng thái Sẵn sàng, Đang chơi,
 * Tạm dừng; Thiếu quyền là trạng thái hiển thị khi chưa chia sẻ màn hình (xem `shownMusicState`). Chỉ có logic, không có
 * việc của Android; mọi mốc thời gian là ms của cùng một đồng hồ đơn điệu. Không an toàn đa luồng: gọi từ một luồng.
 *
 * Chạm nút nổi:
 * - Chưa chia sẻ màn hình: mở app xin quyền, không bắt đầu.
 * - Sẵn sàng: tìm 6 cột. Thấy thì bắt đầu; không thấy (kể cả khi game chưa ở phía trước) thì giữ Sẵn sàng và Toast.
 * - Đang chơi: dừng ngay, về Sẵn sàng.
 * - Tạm dừng, game ở phía trước: tìm lại 6 cột. Thấy thì chơi tiếp; không thấy thì giữ Tạm dừng và Toast.
 * - Tạm dừng, game chưa ở phía trước: không đổi, Toast gợi ý.
 * - Đang tìm cột, hoặc chưa qua [TAP_GATE_MS] kể từ lúc bắt đầu, chơi tiếp hay dừng: bỏ qua.
 *
 * Game rời phía trước liên tục từ [AWAY_DEBOUNCE_MS] thì Đang chơi thành Tạm dừng; game quay lại không tự chơi tiếp. Mất
 * Trợ năng, mất chia sẻ màn hình, đổi chế độ hay tắt công cụ thì kết thúc lần chơi và về Sẵn sàng.
 *
 * Cảnh báo (mục 5): từ [CANCEL_WARN_COUNT] cử chỉ bị hủy trong [CANCEL_WARN_WINDOW_MS] khi đang chơi, hoặc game bị một gói
 * trong [systemPackages] đẩy ra nền. Mỗi lần bắt đầu từ Sẵn sàng có nhiều nhất một Toast cảnh báo; dòng cảnh báo giữ
 * [MusicWarning.PushedToBackground] khi có cả hai.
 *
 * @param systemPackages gói ứng dụng hệ thống mà khi lên phía trước thì coi là đã đẩy game ra nền.
 */
class PlaySession(private val systemPackages: Set<String> = SYSTEM_PUSH_PACKAGES) {

    var state: MusicSessionState = MusicSessionState.READY
        private set

    /** Đang chờ kết quả tìm cột ([SessionAction.FindLanes]). */
    var searching: Boolean = false
        private set

    /** Dòng cảnh báo của lần chơi đang mở hoặc vừa xong; xóa khi bắt đầu lần mới. */
    var warning: MusicWarning? = null
        private set

    private var searchForResume = false
    private var gateUntilMs = Long.MIN_VALUE
    private var awaySinceMs: Long? = null
    private var awayPackage: String? = null
    private var warnToastShown = false
    private var cancelsInRun = 0
    private val recentCancels = ArrayDeque<Long>()

    /**
     * Chủ chạm nút nổi lúc [nowMs]. [captureReady]: đang chia sẻ màn hình; [gameForeground]: game đang ở phía trước
     * (theo gói, chưa lọc rung).
     */
    fun onTap(nowMs: Long, captureReady: Boolean, gameForeground: Boolean): List<SessionAction> {
        if (!captureReady) return listOf(SessionAction.RequestCapture)
        if (searching) return listOf(SessionAction.TapIgnored("still finding lanes"))
        if (nowMs < gateUntilMs) return listOf(SessionAction.TapIgnored("within ${TAP_GATE_MS} ms of start, resume or stop"))
        return when (state) {
            MusicSessionState.READY -> search(resume = false)
            MusicSessionState.PLAYING -> {
                state = MusicSessionState.READY
                gateUntilMs = nowMs + TAP_GATE_MS
                listOf(SessionAction.Stop(SessionStopReason.USER))
            }
            MusicSessionState.PAUSED ->
                if (gameForeground) search(resume = true) else listOf(SessionAction.Toast(PlayToast.RESUME_HINT))
        }
    }

    private fun search(resume: Boolean): List<SessionAction> {
        searching = true
        searchForResume = resume
        return listOf(SessionAction.FindLanes(resume))
    }

    /** Kết quả tìm cột lúc [nowMs]. Không có lần tìm nào đang chờ (đã bị hủy vì mất quyền...) thì bỏ qua. */
    fun onLanes(found: Boolean, nowMs: Long): List<SessionAction> {
        if (!searching) return emptyList()
        searching = false
        if (!found) {
            return listOf(SessionAction.Toast(if (searchForResume) PlayToast.RESUME_NO_LANES else PlayToast.NO_LANES))
        }
        state = MusicSessionState.PLAYING
        gateUntilMs = nowMs + TAP_GATE_MS
        awaySinceMs = null
        awayPackage = null
        if (searchForResume) return listOf(SessionAction.Resume)
        warning = null
        warnToastShown = false
        cancelsInRun = 0
        recentCancels.clear()
        return listOf(SessionAction.Start)
    }

    /**
     * Gói ở phía trước đổi lúc [nowMs]: [gameForeground] là game, [foregroundPackage] là gói đang ở phía trước. Tạm dừng
     * chỉ xảy ra ở [onTick] khi game đã rời liên tục từ [AWAY_DEBOUNCE_MS].
     */
    fun onForeground(gameForeground: Boolean, foregroundPackage: String?, nowMs: Long): List<SessionAction> {
        if (gameForeground) {
            awaySinceMs = null
            awayPackage = null
            return emptyList()
        }
        if (awaySinceMs == null) awaySinceMs = nowMs
        awayPackage = foregroundPackage
        return onTick(nowMs)
    }

    /** Gọi đều đặn (vài trăm ms một lần) để lọc rung lúc game rời phía trước. */
    fun onTick(nowMs: Long): List<SessionAction> {
        val since = awaySinceMs ?: return emptyList()
        if (state != MusicSessionState.PLAYING || nowMs - since < AWAY_DEBOUNCE_MS) return emptyList()
        state = MusicSessionState.PAUSED
        val out = mutableListOf<SessionAction>(SessionAction.Pause)
        val pkg = awayPackage
        if (pkg != null && pkg in systemPackages) {
            val pushed = MusicWarning.PushedToBackground(pkg)
            if (warning != pushed) {
                warning = pushed
                out += SessionAction.Warn(pushed)
            }
            if (!warnToastShown) {
                warnToastShown = true
                out += SessionAction.Toast(PlayToast.PUSHED_TO_BACKGROUND)
            }
        }
        return out
    }

    /** Một cử chỉ của lần chơi bị Android hủy (`onCancelled`) lúc [nowMs]. Chỉ tính khi đang chơi. */
    fun onGestureCancelled(nowMs: Long): List<SessionAction> {
        if (state != MusicSessionState.PLAYING) return emptyList()
        cancelsInRun++
        recentCancels.addLast(nowMs)
        while (nowMs - recentCancels.first() > CANCEL_WARN_WINDOW_MS) recentCancels.removeFirst()
        val out = mutableListOf<SessionAction>()
        val current = warning
        if (current is MusicWarning.PushedToBackground) return out
        // Đã cảnh báo thì cập nhật số lần hủy; chưa thì chỉ cảnh báo khi đủ ngưỡng trong cửa sổ.
        if (current is MusicWarning.GesturesCancelled || recentCancels.size >= CANCEL_WARN_COUNT) {
            val next = MusicWarning.GesturesCancelled(cancelsInRun)
            warning = next
            out += SessionAction.Warn(next)
            if (!warnToastShown) {
                warnToastShown = true
                out += SessionAction.Toast(PlayToast.GESTURES_CANCELLED)
            }
        }
        return out
    }

    /**
     * Mất quyền, đổi chế độ hay tắt công cụ ([reason] khác [SessionStopReason.USER]): hủy lần tìm cột đang chờ, kết thúc
     * lần chơi đang mở và về Sẵn sàng. Có lại quyền thì vẫn ở Sẵn sàng, không tự chơi tiếp.
     */
    fun onLost(reason: SessionStopReason): List<SessionAction> {
        require(reason != SessionStopReason.USER) { "use onTap for a user stop" }
        searching = false
        awaySinceMs = null
        awayPackage = null
        if (state == MusicSessionState.READY) return emptyList()
        state = MusicSessionState.READY
        return listOf(SessionAction.Stop(reason))
    }

    companion object {
        /** Bỏ qua chạm nút nổi trong chừng này ms sau khi bắt đầu, chơi tiếp hay dừng (như bản sửa của PR 18). */
        const val TAP_GATE_MS = 1_500L

        /** Game rời phía trước liên tục từ chừng này ms mới tạm dừng, để kéo thanh thông báo không làm dừng giữa bài. */
        const val AWAY_DEBOUNCE_MS = 500L

        /** Số cử chỉ bị hủy trong [CANCEL_WARN_WINDOW_MS] để cảnh báo (đặc tả Designer mục 5). */
        const val CANCEL_WARN_COUNT = 3
        const val CANCEL_WARN_WINDOW_MS = 5_000L

        /**
         * Gói hệ thống mà khi lên phía trước lúc đang chơi thì coi là đã đẩy game ra nền: Breeno (giọng nói và nhận diện
         * màn hình) và chụp màn hình của ColorOS. Đặc tả Designer giao Tech lead lập danh sách từ `foregroundPackage` của
         * log; đây là danh sách tự đặt, chưa thấy trong log máy thật. Log tạm dừng luôn ghi gói, dùng để bổ sung.
         */
        val SYSTEM_PUSH_PACKAGES: Set<String> = setOf(
            "com.heytap.speechassist",
            "com.coloros.colordirectservice",
            "com.oplus.screenshot",
            "com.coloros.screenshot",
        )
    }
}
