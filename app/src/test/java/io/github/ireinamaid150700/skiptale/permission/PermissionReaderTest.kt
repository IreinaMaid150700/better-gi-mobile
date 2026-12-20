package io.github.ireinamaid150700.skiptale.permission

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.home.AccessibilityState
import io.github.ireinamaid150700.skiptale.core.home.NotificationState
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PermissionReaderTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before @After fun disconnect() {
        AppState.accessibilityConnected.value = false
    }

    private fun enableInSettings(enabled: Boolean) {
        val name = ComponentName(app, SkipTaleAccessibilityService::class.java).flattenToShortString()
        Settings.Secure.putString(
            app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (enabled) name else "",
        )
    }

    private fun launch(block: (ActivityScenario<MainActivity>) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use(block)

    private fun ActivityScenario<MainActivity>.accessibility(): AccessibilityState {
        lateinit var state: AccessibilityState
        onActivity { state = it.accessibility }
        return state
    }

    private fun ActivityScenario<MainActivity>.leaveAndReturn() {
        moveToState(Lifecycle.State.CREATED)
        moveToState(Lifecycle.State.RESUMED)
    }

    @Test fun `short service name counts as enabled`() {
        assertThat(PermissionReader(app).accessibilityEnabledInSettings()).isFalse()
        enableInSettings(true)
        assertThat(PermissionReader(app).accessibilityEnabledInSettings()).isTrue()
    }

    @Test fun `enabled without connection stops responding after three seconds`() {
        enableInSettings(true)
        launch { scenario ->
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.CONNECTING)
            ShadowLooper.idleMainLooper(ACCESSIBILITY_GRACE_MS - 100, TimeUnit.MILLISECONDS)
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.CONNECTING)
            ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.NOT_RESPONDING)
        }
    }

    @Test fun `connection is seen at once`() {
        enableInSettings(true)
        launch { scenario ->
            AppState.accessibilityConnected.value = true
            ShadowLooper.idleMainLooper()
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.CONNECTED)
            ShadowLooper.idleMainLooper(ACCESSIBILITY_GRACE_MS, TimeUnit.MILLISECONDS)
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.CONNECTED)
        }
    }

    @Test fun `not responding does not restart the wait`() {
        enableInSettings(true)
        launch { scenario ->
            ShadowLooper.idleMainLooper(ACCESSIBILITY_GRACE_MS, TimeUnit.MILLISECONDS)
            scenario.leaveAndReturn()
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.NOT_RESPONDING)
            scenario.recreate()
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.NOT_RESPONDING)
            enableInSettings(false)
            scenario.leaveAndReturn()
            assertThat(scenario.accessibility()).isEqualTo(AccessibilityState.OFF)
        }
    }

    private fun notifications(activity: Activity) = PermissionReader(app).notificationState(activity)

    @Test fun `asked flag survives a new reader`() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        assertThat(notifications(activity)).isEqualTo(NotificationState.CAN_ASK)
        PermissionReader(app).markNotificationsAsked()
        assertThat(notifications(activity)).isEqualTo(NotificationState.BLOCKED)
    }

    @Suppress("DEPRECATION") // onRequestPermissionsResult: cách duy nhất đưa kết quả về trong Robolectric.
    @Test fun `denied request marks notifications as blocked`() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        launch { scenario ->
            scenario.onActivity { activity ->
                assertThat(activity.notifications).isEqualTo(NotificationState.CAN_ASK)
                activity.askNotifications()
                val request = shadowOf(activity).lastRequestedPermission
                assertThat(request.requestedPermissions.toList()).containsExactly(Manifest.permission.POST_NOTIFICATIONS)
                activity.onRequestPermissionsResult(
                    request.requestCode, request.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED),
                )
                assertThat(activity.notifications).isEqualTo(NotificationState.BLOCKED)
            }
        }
    }

    @Test fun `settings intent targets this app`() {
        val intent = PermissionReader(app).notificationSettingsIntent()
        assertThat(intent.action).isEqualTo(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        assertThat(intent.getStringExtra(Settings.EXTRA_APP_PACKAGE)).isEqualTo(app.packageName)
    }
}
