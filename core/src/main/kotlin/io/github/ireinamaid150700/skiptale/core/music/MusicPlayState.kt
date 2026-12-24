package io.github.ireinamaid150700.skiptale.core.music

/**
 * Trạng thái phiên tự chơi (đặc tả giao diện giai đoạn 2 của Designer, mục 4). Chỉ phần tự chơi (PR C1) đổi trạng thái
 * này. Không lưu: mở lại app thì là [READY], không bao giờ tự chơi sau khi mở app.
 */
enum class MusicSessionState {
    /** Chưa bắt đầu. */
    READY,

    /** Đang tự chơi, game ở phía trước. */
    PLAYING,

    /** Đã bắt đầu, game rời phía trước từ 500 ms; chỉ chơi tiếp khi chủ chạm nút nổi. */
    PAUSED,
}

/** Trạng thái hiện trên nút nổi và thẻ trạng thái của trang 千音雅集. */
enum class MusicShownState { READY, PLAYING, PAUSED, NEED_CAPTURE }

/** Chưa chia sẻ màn hình thì hiện thiếu quyền ngay cả khi chưa bắt đầu (khác AutoSkip), còn lại theo [session]. */
fun shownMusicState(captureActive: Boolean, session: MusicSessionState): MusicShownState = when {
    !captureActive -> MusicShownState.NEED_CAPTURE
    session == MusicSessionState.PLAYING -> MusicShownState.PLAYING
    session == MusicSessionState.PAUSED -> MusicShownState.PAUSED
    else -> MusicShownState.READY
}

/**
 * Cảnh báo của lần chơi (đặc tả Designer mục 5), chỉ dựa trên điều app thấy được. Thẻ "Lần chơi gần nhất" giữ một dòng;
 * có cả hai thì giữ [PushedToBackground] vì chắc hơn.
 */
sealed interface MusicWarning {
    /** Từ 3 cử chỉ bị Android hủy trong 5 giây khi đang chơi; [count] là số lần hủy của lần chơi tới lúc này. */
    data class GesturesCancelled(val count: Int) : MusicWarning

    /** Game ra khỏi phía trước vì một ứng dụng hệ thống đã biết ([foregroundPackage]) lên phía trước. */
    data class PushedToBackground(val foregroundPackage: String?) : MusicWarning
}

/**
 * Lần chơi gần nhất kể từ khi app khởi động. [tappedNotes] tăng trực tiếp khi đang chơi, về 0 mỗi lần bắt đầu từ
 * Sẵn sàng, giữ nguyên khi chơi tiếp sau tạm dừng. [warning] giữ tới lần bắt đầu kế tiếp.
 */
data class MusicLastRun(val tappedNotes: Int, val warning: MusicWarning? = null)
