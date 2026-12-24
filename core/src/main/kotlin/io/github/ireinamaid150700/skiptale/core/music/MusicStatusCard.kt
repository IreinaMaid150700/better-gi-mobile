package io.github.ireinamaid150700.skiptale.core.music

import io.github.ireinamaid150700.skiptale.core.home.AccessibilityState

/**
 * Năm dòng của thẻ trạng thái trên trang 千音雅集 (đặc tả Designer mục 2.1), theo thứ tự ưu tiên: dòng đầu tiên đúng điều
 * kiện thì được chọn.
 */
enum class MusicStatusCard {
    /** Trợ năng chưa bật hoặc không phản hồi. */
    NEED_ACCESSIBILITY,

    /** Chưa chia sẻ màn hình. */
    NEED_CAPTURE,

    /** Chưa bắt đầu. */
    READY,

    /** Đã bắt đầu, game đã rời phía trước. */
    PAUSED,

    /** Đang tự chơi. */
    PLAYING,
}

/**
 * Chọn dòng của thẻ trạng thái. Trợ năng xét trước: đang chờ kết nối ([AccessibilityState.CONNECTING]) thì chưa coi là
 * lỗi, như nút nổi. Hai dòng đầu có nút "Mở Thiết lập".
 */
fun musicStatusCard(accessibility: AccessibilityState, captureActive: Boolean, session: MusicSessionState): MusicStatusCard = when {
    accessibility == AccessibilityState.OFF || accessibility == AccessibilityState.NOT_RESPONDING -> MusicStatusCard.NEED_ACCESSIBILITY
    !captureActive -> MusicStatusCard.NEED_CAPTURE
    session == MusicSessionState.PLAYING -> MusicStatusCard.PLAYING
    session == MusicSessionState.PAUSED -> MusicStatusCard.PAUSED
    else -> MusicStatusCard.READY
}
