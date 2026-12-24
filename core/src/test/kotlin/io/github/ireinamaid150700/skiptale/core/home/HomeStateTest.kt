package io.github.ireinamaid150700.skiptale.core.home

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HomeStateTest {

    private fun connected(capture: CaptureState, autoSkip: Boolean = false) =
        homeState(AccessibilityState.CONNECTED, capture, autoSkip)

    @Test fun `accessibility off wins over running capture`() {
        assertThat(homeState(AccessibilityState.OFF, CaptureState.RUNNING, true)).isEqualTo(HomeState.NEED_ACCESSIBILITY)
    }

    @Test fun `accessibility not responding wins over running capture`() {
        assertThat(homeState(AccessibilityState.NOT_RESPONDING, CaptureState.RUNNING, true))
            .isEqualTo(HomeState.ACCESSIBILITY_NOT_RESPONDING)
    }

    @Test fun `connecting falls through to capture state`() {
        assertThat(homeState(AccessibilityState.CONNECTING, CaptureState.IDLE, false)).isEqualTo(HomeState.READY)
        assertThat(homeState(AccessibilityState.CONNECTING, CaptureState.RUNNING, true)).isEqualTo(HomeState.AUTO_SKIP_ON)
    }

    @Test fun `requesting and starting look the same`() {
        assertThat(connected(CaptureState.REQUESTING)).isEqualTo(HomeState.STARTING)
        assertThat(connected(CaptureState.STARTING)).isEqualTo(HomeState.STARTING)
    }

    @Test fun `running follows auto skip flag`() {
        assertThat(connected(CaptureState.RUNNING, autoSkip = true)).isEqualTo(HomeState.AUTO_SKIP_ON)
        assertThat(connected(CaptureState.RUNNING, autoSkip = false)).isEqualTo(HomeState.AUTO_SKIP_OFF)
    }

    @Test fun `running flag decides S6 or S7 for either mode`() {
        // Cờ đã tính theo chế độ: AutoSkip bật hoặc 千音雅集 đang chơi là true, tạm dừng là false.
        assertThat(connected(CaptureState.RUNNING, autoSkip = true)).isEqualTo(HomeState.AUTO_SKIP_ON)
        assertThat(connected(CaptureState.IDLE, autoSkip = true)).isEqualTo(HomeState.READY)
    }

    @Test fun `last capture outcome is shown`() {
        assertThat(connected(CaptureState.IDLE)).isEqualTo(HomeState.READY)
        assertThat(connected(CaptureState.REFUSED)).isEqualTo(HomeState.CAPTURE_REFUSED)
        assertThat(connected(CaptureState.START_FAILED)).isEqualTo(HomeState.START_FAILED)
        assertThat(connected(CaptureState.STOPPED_BY_SYSTEM)).isEqualTo(HomeState.STOPPED_BY_SYSTEM)
    }

    @Test fun `service destroyed keeps the reason`() {
        assertThat(CaptureState.entries.associateWith { it.afterServiceDestroyed() }).isEqualTo(
            mapOf(
                CaptureState.IDLE to CaptureState.IDLE,
                CaptureState.REQUESTING to CaptureState.REQUESTING,
                CaptureState.STARTING to CaptureState.IDLE,
                CaptureState.RUNNING to CaptureState.IDLE,
                CaptureState.REFUSED to CaptureState.REFUSED,
                CaptureState.START_FAILED to CaptureState.START_FAILED,
                CaptureState.STOPPED_BY_SYSTEM to CaptureState.STOPPED_BY_SYSTEM,
            ),
        )
    }

    @Test fun `connected wins even when settings read as off`() {
        assertThat(accessibilityState(enabledInSettings = false, connected = true, graceElapsed = true))
            .isEqualTo(AccessibilityState.CONNECTED)
    }

    @Test fun `enabled but not connected waits then reports`() {
        assertThat(accessibilityState(true, connected = false, graceElapsed = false)).isEqualTo(AccessibilityState.CONNECTING)
        assertThat(accessibilityState(true, connected = false, graceElapsed = true)).isEqualTo(AccessibilityState.NOT_RESPONDING)
        assertThat(accessibilityState(false, connected = false, graceElapsed = true)).isEqualTo(AccessibilityState.OFF)
    }

    private val pkg = "io.github.ireinamaid150700.skiptale"
    private val cls = "$pkg.a11y.SkipTaleAccessibilityService"

    @Test fun `service is found in full and short form`() {
        assertThat(isServiceListed("$pkg/$cls", pkg, cls)).isTrue()
        assertThat(isServiceListed("$pkg/.a11y.SkipTaleAccessibilityService", pkg, cls)).isTrue()
        assertThat(isServiceListed("com.other/.Service:$pkg/$cls", pkg, cls)).isTrue()
        assertThat(isServiceListed("com.other/.Service:$pkg/.a11y.SkipTaleAccessibilityService", pkg, cls)).isTrue()
    }

    @Test fun `service is not found`() {
        assertThat(isServiceListed(null, pkg, cls)).isFalse()
        assertThat(isServiceListed("", pkg, cls)).isFalse()
        assertThat(isServiceListed("$pkg.debug/$cls", pkg, cls)).isFalse()
        assertThat(isServiceListed("com.other/.Service", pkg, cls)).isFalse()
    }

    @Test fun `notification state`() {
        assertThat(notificationState(36, enabled = false, rationale = false, asked = false)).isEqualTo(NotificationState.CAN_ASK)
        assertThat(notificationState(36, enabled = false, rationale = false, asked = true)).isEqualTo(NotificationState.BLOCKED)
        assertThat(notificationState(36, enabled = false, rationale = true, asked = true)).isEqualTo(NotificationState.CAN_ASK)
        assertThat(notificationState(30, enabled = false, rationale = false, asked = false)).isEqualTo(NotificationState.BLOCKED)
        assertThat(notificationState(36, enabled = true, rationale = false, asked = true)).isEqualTo(NotificationState.GRANTED)
    }

    @Test fun `notification rows show for every accessibility state`() {
        AccessibilityState.entries.forEach {
            assertThat(secondaryRow(NotificationState.CAN_ASK, it)).isEqualTo(SecondaryRow.ASK_NOTIFICATIONS)
            assertThat(secondaryRow(NotificationState.BLOCKED, it)).isEqualTo(SecondaryRow.NOTIFICATIONS_BLOCKED)
        }
    }

    @Test fun `all granted needs connected accessibility`() {
        assertThat(AccessibilityState.entries.filter { secondaryRow(NotificationState.GRANTED, it) == SecondaryRow.ALL_GRANTED })
            .containsExactly(AccessibilityState.CONNECTED)
        assertThat(AccessibilityState.entries.count { secondaryRow(NotificationState.GRANTED, it) == null }).isEqualTo(3)
    }

    @Test fun `help opens once after a failed visit to settings`() {
        fun open(sdk: Int = 33, opened: Boolean = true, enabled: Boolean = false, shown: Boolean = false) =
            shouldAutoOpenHelp(sdk, opened, enabled, shown)
        assertThat(open()).isTrue()
        assertThat(open(sdk = 32)).isFalse()
        assertThat(open(opened = false)).isFalse()
        assertThat(open(enabled = true)).isFalse()
        assertThat(open(shown = true)).isFalse()
    }
}
