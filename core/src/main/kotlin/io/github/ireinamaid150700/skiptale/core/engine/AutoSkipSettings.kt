package io.github.ireinamaid150700.skiptale.core.engine

/** Cách chọn khi có nhiều lựa chọn và không có chấm than hay chữ cam: Đầu, Cuối, Ngẫu nhiên, hoặc Không chọn. */
enum class OptionStrategy { FIRST, LAST, RANDOM, NONE }

/** Chế độ lọc khi tự nhặt đồ: loại trừ các mục trong danh sách, hoặc chỉ nhặt các mục được chọn. */
enum class PickupFilterMode { BLACKLIST, WHITELIST }

/**
 * Cài đặt của AutoSkip.
 *
 * @property optionStrategy cách chọn; NONE thì không chạm lựa chọn nào, kể cả chấm than và chữ cam.
 * @property delayBeforeChooseMs lựa chọn phải hiện liên tục đủ lâu (ms) mới được chạm; trong 0..[MAX_DELAY_MS].
 * @property quickSkip bật thì chạm điểm tua khi đang hội thoại và không có lựa chọn.
 * @property autoPickup bật thì tự chạm nhặt đồ khi có vật nhặt hiện lên ngoài hội thoại.
 * @throws IllegalArgumentException nếu [delayBeforeChooseMs] nằm ngoài 0..[MAX_DELAY_MS].
 */
data class AutoSkipSettings(
    val optionStrategy: OptionStrategy = OptionStrategy.FIRST,
    val delayBeforeChooseMs: Long = 0,
    val quickSkip: Boolean = true,
    val autoPickup: Boolean = true,
    val pickupFilterMode: PickupFilterMode = PickupFilterMode.BLACKLIST,
    val pickupBlacklist: String = "",
    val pickupWhitelist: String = "",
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
