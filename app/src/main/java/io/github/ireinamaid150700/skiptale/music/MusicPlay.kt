package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import androidx.annotation.MainThread
import io.github.ireinamaid150700.skiptale.log.AppLog

/**
 * Nối phiên tự chơi 千音雅集 (PR C1, issue #16) với nút nổi, phần chụp và phần chạm. Nhận cú chạm nút nổi khi
 * `bubbleOwner` là `MUSIC_PLAY` (chế độ 千音雅集, hoặc công cụ Tự chơi thử trong Chẩn đoán).
 *
 * Giao kèo với giao diện (PR C2):
 * - Chỉ phần này ghi [io.github.ireinamaid150700.skiptale.AppState.musicSession] và
 *   [io.github.ireinamaid150700.skiptale.AppState.musicLastRun].
 * - Phiên tự dừng (về Sẵn sàng) khi chế độ đổi hoặc khi `bubbleOwner` không còn là `MUSIC_PLAY`.
 * - Độ lệch: công cụ Tự chơi thử lấy theo danh sách mức trong Chẩn đoán; chế độ 千音雅集 lấy
 *   `SettingsRepository.musicOffsetMs`, đọc lại ở mỗi lần đặt lịch nên đổi giữa chừng có hiệu lực ngay.
 * - Toast trong game (không thấy 6 cột, chạm bị hủy nhiều lần, bị đẩy ra nền) do phần này hiện.
 */
object MusicPlay {

    /** Nút nổi được chạm khi phiên tự chơi nhận cú chạm. */
    @MainThread
    fun onBubbleClick(context: Context) {
        AppLog.i("music play bubble tap: chưa có phiên tự chơi (PR C1)")
    }
}
