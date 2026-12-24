package io.github.ireinamaid150700.skiptale.core.music.play

/** Các mức độ lệch (ms) của công cụ Tự chơi thử (thay đổi kế hoạch ngày 2026-12-23 trên #13): −60 tới +60, bước 15. */
val TEST_LEVELS_MS: List<Int> = (-60..60 step 15).toList()

/** Thứ tự mặc định của Lần B: app tự chuyển theo thứ tự này sau mỗi lần chơi tới hết bài. */
val TEST_LEVEL_DEFAULT_ORDER: List<Int> = listOf(0, -30, 30, -60, 60)

/** Mức có dấu, như `+0`, `-30`, `+45`: dùng trong tên thư mục lần chơi, summary và tên file khung kết quả. */
fun levelLabel(levelMs: Int): String = if (levelMs < 0) "$levelMs" else "+$levelMs"

/** Mức [levelMs] để hiện cho người dùng: `0`, `+30`, `-30` (mức 0 không có dấu). */
fun levelText(levelMs: Int): String = if (levelMs == 0) "0" else "%+d".format(levelMs)

/**
 * Danh sách mức độ lệch của công cụ Tự chơi thử. [current] là mức của lần chơi kế tiếp, [lastPlayed] là mức của lần
 * chơi vừa xong (`null` khi chưa chơi lần nào).
 *
 * - Lần chơi tới hết bài (app thấy làn biến mất sau khi có nốt) chuyển sang mức kế tiếp trong
 *   [TEST_LEVEL_DEFAULT_ORDER]. Mức cuối của thứ tự, và mức không nằm trong thứ tự (±15, ±45, chọn tay khi quét tinh),
 *   thì giữ nguyên.
 * - Lần dừng sớm giữ nguyên mức.
 * - [replayLast] chơi lại mức vừa chơi; [pick] chọn bất kỳ mức nào trong [TEST_LEVELS_MS].
 */
data class OffsetLevels(val current: Int = 0, val lastPlayed: Int? = null) {
    init {
        require(current in TEST_LEVELS_MS) { "level $current not in $TEST_LEVELS_MS" }
        require(lastPlayed == null || lastPlayed in TEST_LEVELS_MS) { "last level $lastPlayed not in $TEST_LEVELS_MS" }
    }

    /** Sau một lần chơi ở [current]: [complete] là lần chơi đã tới hết bài. */
    fun afterPlay(complete: Boolean): OffsetLevels {
        val next = if (complete) nextInOrder(current) else current
        return OffsetLevels(current = next, lastPlayed = current)
    }

    /** Chơi lại mức vừa chơi; chưa chơi lần nào thì không đổi. */
    fun replayLast(): OffsetLevels = lastPlayed?.let { copy(current = it) } ?: this

    fun pick(levelMs: Int): OffsetLevels {
        require(levelMs in TEST_LEVELS_MS) { "level $levelMs not in $TEST_LEVELS_MS" }
        return copy(current = levelMs)
    }

    companion object {
        /** Đọc lại từ giá trị đã lưu; mức lạ thì về mặc định (mức 0, chưa chơi). */
        fun restore(current: Int?, lastPlayed: Int?): OffsetLevels {
            if (current == null || current !in TEST_LEVELS_MS) return OffsetLevels()
            return OffsetLevels(current, lastPlayed?.takeIf { it in TEST_LEVELS_MS })
        }

        private fun nextInOrder(level: Int): Int {
            val at = TEST_LEVEL_DEFAULT_ORDER.indexOf(level)
            return if (at < 0 || at == TEST_LEVEL_DEFAULT_ORDER.lastIndex) level else TEST_LEVEL_DEFAULT_ORDER[at + 1]
        }
    }
}
