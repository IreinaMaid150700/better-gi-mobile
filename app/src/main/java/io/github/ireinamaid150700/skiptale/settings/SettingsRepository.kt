package io.github.ireinamaid150700.skiptale.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.VisibleForTesting
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import io.github.ireinamaid150700.skiptale.core.engine.clampDelayMs
import io.github.ireinamaid150700.skiptale.core.engine.decodeAutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.game.decodeAppMode
import io.github.ireinamaid150700.skiptale.core.music.MUSIC_DEFAULT_OFFSET_MS
import io.github.ireinamaid150700.skiptale.core.music.clampMusicOffsetMs
import io.github.ireinamaid150700.skiptale.core.music.play.OffsetLevels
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

    private val _hideUid = MutableStateFlow(prefs.getBoolean(KEY_HIDE_UID, false))

    /** Công tắc "Che UID", mặc định tắt. Bản cũ chưa có khóa này thì đọc ra `false`, không cần chuyển dữ liệu. */
    val hideUid: StateFlow<Boolean> = _hideUid.asStateFlow()

    fun setHideUid(v: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_UID, v).apply()
        _hideUid.value = v
    }

    private val _mode = MutableStateFlow(decodeAppMode(prefs.getString(KEY_MODE, null)))

    /**
     * Chế độ đang dùng (issue #13), mặc định [AppMode.AUTO_SKIP]. Chỉ đổi chế độ qua
     * [io.github.ireinamaid150700.skiptale.AppState.switchMode], vì đổi chế độ còn phải dừng chế độ đang chạy.
     */
    val mode: StateFlow<AppMode> = _mode.asStateFlow()

    internal fun setMode(v: AppMode) {
        prefs.edit().putString(KEY_MODE, v.name).apply()
        _mode.value = v
    }

    private val _musicOffsetMs = MutableStateFlow(clampMusicOffsetMs(prefs.getInt(KEY_MUSIC_OFFSET_MS, MUSIC_DEFAULT_OFFSET_MS)))

    /** Độ lệch thời điểm chạm của chế độ 千音雅集 (ms), đã kẹp và làm tròn bởi [clampMusicOffsetMs]. Có hiệu lực ngay, kể cả khi đang chơi. */
    val musicOffsetMs: StateFlow<Int> = _musicOffsetMs.asStateFlow()

    fun setMusicOffsetMs(v: Int) {
        val clamped = clampMusicOffsetMs(v)
        prefs.edit().putInt(KEY_MUSIC_OFFSET_MS, clamped).apply()
        _musicOffsetMs.value = clamped
    }

    private val _musicTestLevels = MutableStateFlow(
        OffsetLevels.restore(intOrNull(KEY_MUSIC_TEST_LEVEL), intOrNull(KEY_MUSIC_TEST_LAST_LEVEL)),
    )

    /** Danh sách mức độ lệch của công cụ Tự chơi thử (mức kế tiếp và mức vừa chơi). Lưu để app bị đóng giữa Lần B không mất mức. */
    val musicTestLevels: StateFlow<OffsetLevels> = _musicTestLevels.asStateFlow()

    fun setMusicTestLevels(v: OffsetLevels) {
        val editor = prefs.edit().putInt(KEY_MUSIC_TEST_LEVEL, v.current)
        val last = v.lastPlayed
        if (last == null) editor.remove(KEY_MUSIC_TEST_LAST_LEVEL) else editor.putInt(KEY_MUSIC_TEST_LAST_LEVEL, last)
        editor.apply()
        _musicTestLevels.value = v
    }

    private fun intOrNull(key: String): Int? = if (prefs.contains(key)) prefs.getInt(key, 0) else null

    /** Thiếu khóa thì dùng mặc định của [AutoSkipSettings]; giá trị lạ được xử lý trong [decodeAutoSkipSettings]. */
    private fun load(): AutoSkipSettings {
        val defaults = AutoSkipSettings()
        return decodeAutoSkipSettings(
            strategyName = prefs.getString(KEY_OPTION_STRATEGY, null),
            delayMs = prefs.getLong(KEY_DELAY_BEFORE_CHOOSE_MS, defaults.delayBeforeChooseMs),
            quickSkip = prefs.getBoolean(KEY_QUICK_SKIP, defaults.quickSkip),
        )
    }

    companion object {
        private const val PREFS_NAME = "settings"
        private const val KEY_OPTION_STRATEGY = "option_strategy"
        private const val KEY_DELAY_BEFORE_CHOOSE_MS = "delay_before_choose_ms"
        private const val KEY_QUICK_SKIP = "quick_skip"
        private const val KEY_HIDE_UID = "hide_uid"
        private const val KEY_MODE = "mode"
        private const val KEY_MUSIC_OFFSET_MS = "music_offset_ms"
        private const val KEY_MUSIC_TEST_LEVEL = "music_test_level_ms"
        private const val KEY_MUSIC_TEST_LAST_LEVEL = "music_test_last_level_ms"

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
