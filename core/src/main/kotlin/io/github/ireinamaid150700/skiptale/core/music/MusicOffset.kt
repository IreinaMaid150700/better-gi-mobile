package io.github.ireinamaid150700.skiptale.core.music

/** Độ lệch thời điểm chạm nhỏ nhất và lớn nhất của thanh trượt (ms). Số dương: chạm muộn hơn. */
const val MUSIC_OFFSET_MIN_MS = -500
const val MUSIC_OFFSET_MAX_MS = 500

/** Bước của thanh trượt và của hai nút ±. */
const val MUSIC_OFFSET_STEP_MS = 10

/** Giá trị gốc của nút "Về mặc định". Bản thử: 0 (thay đổi kế hoạch ngày 2026-12-23 trên #13). */
const val MUSIC_DEFAULT_OFFSET_MS = 0

/** Kẹp vào [MUSIC_OFFSET_MIN_MS]..[MUSIC_OFFSET_MAX_MS] rồi làm tròn tới bội của [MUSIC_OFFSET_STEP_MS] gần nhất. */
fun clampMusicOffsetMs(value: Int): Int {
    val clamped = value.coerceIn(MUSIC_OFFSET_MIN_MS, MUSIC_OFFSET_MAX_MS)
    return Math.floorDiv(clamped + MUSIC_OFFSET_STEP_MS / 2, MUSIC_OFFSET_STEP_MS) * MUSIC_OFFSET_STEP_MS
}
