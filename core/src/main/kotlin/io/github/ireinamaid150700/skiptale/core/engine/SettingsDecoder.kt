package io.github.ireinamaid150700.skiptale.core.engine

/** Kẹp độ trễ (ms) về 0..[AutoSkipSettings.MAX_DELAY_MS]. Dùng khi ghi và khi đọc cài đặt. */
fun clampDelayMs(ms: Long): Long = ms.coerceIn(0L, AutoSkipSettings.MAX_DELAY_MS)

/**
 * Dựng [AutoSkipSettings] từ giá trị đã lưu, không ném lỗi.
 *
 * Tên enum lạ hoặc `null` thì dùng mặc định. Độ trễ ngoài khoảng được kẹp trước khi tạo đối tượng,
 * vì [AutoSkipSettings] ném lỗi khi ngoài khoảng: một giá trị hỏng trong SharedPreferences không được làm crash lúc khởi động.
 */
fun decodeAutoSkipSettings(
    strategyName: String?,
    delayMs: Long,
    quickSkip: Boolean,
    autoPickup: Boolean = AutoSkipSettings().autoPickup,
    pickupFilterModeName: String? = null,
    pickupBlacklist: String = AutoSkipSettings().pickupBlacklist,
    pickupWhitelist: String = AutoSkipSettings().pickupWhitelist,
): AutoSkipSettings =
    AutoSkipSettings(
        optionStrategy = OptionStrategy.entries.firstOrNull { it.name == strategyName }
            ?: AutoSkipSettings().optionStrategy,
        delayBeforeChooseMs = clampDelayMs(delayMs),
        quickSkip = quickSkip,
        autoPickup = autoPickup,
        pickupFilterMode = PickupFilterMode.entries.firstOrNull { it.name == pickupFilterModeName }
            ?: AutoSkipSettings().pickupFilterMode,
        pickupBlacklist = pickupBlacklist,
        pickupWhitelist = pickupWhitelist,
    )
