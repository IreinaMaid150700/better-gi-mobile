package io.github.ireinamaid150700.skiptale.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SettingsRepositoryTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before @After fun reset() = SettingsRepository.resetForTest()

    /** Như lúc app bị đóng hẳn rồi mở lại: bỏ bản trong bộ nhớ, đọc lại từ SharedPreferences. */
    private fun recreate(): SettingsRepository {
        SettingsRepository.resetForTest()
        return SettingsRepository.get(app)
    }

    @Test fun `hide UID is off by default`() {
        assertThat(SettingsRepository.get(app).hideUid.value).isFalse()
    }

    @Test fun `hide UID is remembered after the app is recreated`() {
        SettingsRepository.get(app).setHideUid(true)
        assertThat(recreate().hideUid.value).isTrue()
        recreate().setHideUid(false)
        assertThat(recreate().hideUid.value).isFalse()
    }

    @Test fun `data from the previous version keeps its three settings and leaves hide UID off`() {
        // Đúng ba khóa mà bản trước ghi, chưa có hide_uid.
        val strategy = OptionStrategy.entries.last()
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putString("option_strategy", strategy.name)
            .putLong("delay_before_choose_ms", 1500)
            .putBoolean("quick_skip", false)
            .commit()
        val repo = recreate()
        assertThat(repo.settings.value)
            .isEqualTo(AutoSkipSettings(optionStrategy = strategy, delayBeforeChooseMs = 1500, quickSkip = false))
        assertThat(repo.hideUid.value).isFalse()
    }

    @Test fun `hide UID is separate from the auto skip settings`() {
        val repo = SettingsRepository.get(app)
        val before = repo.settings.value
        repo.setHideUid(true)
        assertThat(repo.settings.value).isEqualTo(before)
    }
}
