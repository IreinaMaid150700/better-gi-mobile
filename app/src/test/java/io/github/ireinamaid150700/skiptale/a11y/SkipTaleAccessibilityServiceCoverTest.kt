package io.github.ireinamaid150700.skiptale.a11y

import android.app.Application
import android.content.Context
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.overlay.UidCoverController
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl
import android.os.Looper

/** Dịch vụ Trợ năng tạo và gỡ mảng che UID theo vòng đời kết nối. */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [36], application = Application::class)
class SkipTaleAccessibilityServiceCoverTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before fun reset() {
        ShadowWindowManagerImpl.reset()
        SettingsRepository.resetForTest()
    }

    @After fun cleanUp() {
        SettingsRepository.resetForTest()
        AppState.accessibilityConnected.value = false
    }

    private fun views(): List<View> =
        Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).views

    private fun covers() = views().filter { (it.layoutParams as WindowManager.LayoutParams).title == UidCoverController.WINDOW_TITLE }

    private fun connect(): SkipTaleAccessibilityService =
        Robolectric.setupService(SkipTaleAccessibilityService::class.java).also {
            // onServiceConnected là protected; hệ thống gọi nó khi Trợ năng kết nối.
            SkipTaleAccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(it)
            shadowOf(Looper.getMainLooper()).idle()
        }

    @Test fun `switch off leaves only the bubble, no cover window`() {
        connect()
        assertThat(covers()).isEmpty()
        assertThat(views()).hasSize(1)
    }

    @Test fun `switch on adds a cover window with the bubble above it, and both go when accessibility disconnects`() {
        SettingsRepository.get(app).setHideUid(true)
        val service = connect()
        assertThat(covers()).hasSize(1)
        assertThat(views().last()).isNotSameInstanceAs(covers().single())

        service.onUnbind(null)
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(views()).isEmpty()
    }

    @Test fun `switch flipped while connected adds and removes the cover`() {
        connect()
        val repo = SettingsRepository.get(app)
        repo.setHideUid(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(covers()).hasSize(1)
        repo.setHideUid(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(covers()).isEmpty()
    }
}
