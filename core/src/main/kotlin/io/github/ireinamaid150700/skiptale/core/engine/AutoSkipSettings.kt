package io.github.ireinamaid150700.skiptale.core.engine

/** Cách chọn khi có nhiều lựa chọn và không có chấm than hay chữ cam: Đầu, Cuối, hoặc Không chọn. */
enum class OptionStrategy { FIRST, LAST, NONE }

/**
 * Ba cài đặt của AutoSkip (spec chỉ có 3 mục).
 *
 * @property optionStrategy cách chọn; NONE thì không chạm lựa chọn nào, kể cả chấm than và chữ cam.
 * @property delayBeforeChooseMs lựa chọn phải hiện liên tục đủ lâu (ms) mới được chạm; trong 0..[MAX_DELAY_MS].
 * @property quickSkip bật thì chạm điểm tua khi đang hội thoại và không có lựa chọn.
 * @throws IllegalArgumentException nếu [delayBeforeChooseMs] nằm ngoài 0..[MAX_DELAY_MS].
 */
data class AutoSkipSettings(
    val optionStrategy: OptionStrategy = OptionStrategy.FIRST,
    val delayBeforeChooseMs: Long = 0,
    val quickSkip: Boolean = true,
) {
    init {
        require(delayBeforeChooseMs in 0..MAX_DELAY_MS) {
            "delayBeforeChooseMs must be in 0..$MAX_DELAY_MS, was $delayBeforeChooseMs"
        }
    }

    companion object {
        const val MAX_DELAY_MS = 5_000L
    }
}

/** Chế độ "chỉ tua": bật thì ép [OptionStrategy.NONE], tắt thì giữ nguyên cài đặt. */
fun AutoSkipSettings.withTuaOnly(tuaOnly: Boolean): AutoSkipSettings =
    if (tuaOnly) copy(optionStrategy = OptionStrategy.NONE) else this
