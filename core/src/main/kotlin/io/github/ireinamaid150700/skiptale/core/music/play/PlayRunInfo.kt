package io.github.ireinamaid150700.skiptale.core.music.play

/**
 * Tóm tắt một lần chơi đã kết thúc, cho mục Chẩn đoán.
 *
 * @property offsetMs độ lệch của cả lần chơi (mức của danh sách khi chơi bằng công cụ Tự chơi thử).
 * @property testTool lần chơi của công cụ Tự chơi thử (không phải chế độ 千音雅集).
 * @property breakTest lần chơi có ngắt thử.
 * @property complete lần chơi đã tới hết bài: app thấy làn biến mất sau khi có nốt.
 * @property notes số nốt đã gửi chạm.
 * @property appMisses số Thất Bại app tự đếm (chỉ để chẩn đoán, so với màn kết quả của game).
 * @property stopReason vì sao lần chơi kết thúc.
 */
data class PlayRunInfo(
    val offsetMs: Int,
    val testTool: Boolean,
    val breakTest: Boolean,
    val complete: Boolean,
    val notes: Int,
    val appMisses: Int,
    val stopReason: SessionStopReason,
)
