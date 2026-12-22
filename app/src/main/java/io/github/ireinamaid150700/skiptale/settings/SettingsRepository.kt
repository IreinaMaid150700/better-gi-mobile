package io.github.ireinamaid150700.skiptale.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.VisibleForTesting
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import io.github.ireinamaid150700.skiptale.core.engine.PickupFilterMode
import io.github.ireinamaid150700.skiptale.core.engine.clampDelayMs
import io.github.ireinamaid150700.skiptale.core.engine.decodeAutoSkipSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Cài đặt của app, lưu trong SharedPreferences `settings`.
 * Runner đọc [settings] ở mỗi khung, nên đổi cài đặt có hiệu lực ngay.
 * [hideUid] nằm riêng vì engine AutoSkip không dùng nó; mảng che UID theo dõi flow này.
 */
class SettingsRepository private constructor(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AutoSkipSettings> = _settings.asStateFlow()

    fun setOptionStrategy(v: OptionStrategy) {
        prefs.edit().putString(KEY_OPTION_STRATEGY, v.name).apply()
        _settings.update { it.copy(optionStrategy = v) }
    }

    /** Độ trễ được kẹp vào 0..[AutoSkipSettings.MAX_DELAY_MS] trước khi lưu. */
    fun setDelayBeforeChooseMs(v: Long) {
        val clamped = clampDelayMs(v)
        prefs.edit().putLong(KEY_DELAY_BEFORE_CHOOSE_MS, clamped).apply()
        _settings.update { it.copy(delayBeforeChooseMs = clamped) }
    }

    fun setQuickSkip(v: Boolean) {
        prefs.edit().putBoolean(KEY_QUICK_SKIP, v).apply()
        _settings.update { it.copy(quickSkip = v) }
    }

    fun setAutoPickup(v: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_PICKUP, v).apply()
        _settings.update { it.copy(autoPickup = v) }
    }

    fun setPickupBlacklist(v: String) {
        prefs.edit().putString(KEY_PICKUP_BLACKLIST, v).apply()
        _settings.update { it.copy(pickupBlacklist = v) }
    }

    fun setPickupFilterMode(v: PickupFilterMode) {
        prefs.edit().putString(KEY_PICKUP_FILTER_MODE, v.name).apply()
        _settings.update { it.copy(pickupFilterMode = v) }
    }

    fun setPickupWhitelist(v: String) {
        prefs.edit().putString(KEY_PICKUP_WHITELIST, v).apply()
        _settings.update { it.copy(pickupWhitelist = v) }
    }

    private val _hideUid = MutableStateFlow(prefs.getBoolean(KEY_HIDE_UID, false))

    /** Công tắc "Che UID", mặc định tắt. Bản cũ chưa có khóa này thì đọc ra `false`, không cần chuyển dữ liệu. */
    val hideUid: StateFlow<Boolean> = _hideUid.asStateFlow()

    fun setHideUid(v: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_UID, v).apply()
        _hideUid.value = v
    }

    /** Thiếu khóa thì dùng mặc định của [AutoSkipSettings]; giá trị lạ được xử lý trong [decodeAutoSkipSettings]. */
    private fun load(): AutoSkipSettings {
        val defaults = AutoSkipSettings()
        return decodeAutoSkipSettings(
            strategyName = prefs.getString(KEY_OPTION_STRATEGY, null),
            delayMs = prefs.getLong(KEY_DELAY_BEFORE_CHOOSE_MS, defaults.delayBeforeChooseMs),
            quickSkip = prefs.getBoolean(KEY_QUICK_SKIP, defaults.quickSkip),
            autoPickup = prefs.getBoolean(KEY_AUTO_PICKUP, defaults.autoPickup),
            pickupFilterModeName = prefs.getString(KEY_PICKUP_FILTER_MODE, null),
            pickupBlacklist = prefs.getString(KEY_PICKUP_BLACKLIST, defaults.pickupBlacklist) ?: defaults.pickupBlacklist,
            pickupWhitelist = prefs.getString(KEY_PICKUP_WHITELIST, defaults.pickupWhitelist) ?: defaults.pickupWhitelist,
        )
    }

    companion object {
        private const val PREFS_NAME = "settings"
        private const val KEY_OPTION_STRATEGY = "option_strategy"
        private const val KEY_DELAY_BEFORE_CHOOSE_MS = "delay_before_choose_ms"
        private const val KEY_QUICK_SKIP = "quick_skip"
        private const val KEY_AUTO_PICKUP = "auto_pickup"
        private const val KEY_PICKUP_FILTER_MODE = "pickup_filter_mode"
        private const val KEY_PICKUP_BLACKLIST = "pickup_blacklist"
        private const val KEY_PICKUP_WHITELIST = "pickup_whitelist"
        private const val KEY_HIDE_UID = "hide_uid"

        @Volatile
        private var instance: SettingsRepository? = null

        /** Singleton; giữ `applicationContext` để không giữ Activity hay Service. */
        fun get(context: Context): SettingsRepository =
            instance ?: synchronized(this) {
                instance ?: SettingsRepository(context.applicationContext).also { instance = it }
            }

        /** Bỏ bản đang giữ, như lúc app được tạo lại; lần [get] sau đọc lại từ SharedPreferences. */
        @VisibleForTesting
        fun resetForTest() {
            instance = null
        }
    }
}
