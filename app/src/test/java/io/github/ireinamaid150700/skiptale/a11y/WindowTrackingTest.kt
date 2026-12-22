package io.github.ireinamaid150700.skiptale.a11y

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
import android.view.accessibility.AccessibilityEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cấu hình Trợ năng khi bật và tắt Che UID. Cấu hình gốc giống `res/xml/accessibility_service_config.xml`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WindowTrackingTest {

    /** Cấu hình hệ thống đang giữ; [WindowTracking] đọc ra bản sao và ghi đè cả bản như `setServiceInfo`. */
    private var current = xmlConfig()
    private var writes = 0
    private val tracking = WindowTracking(read = { copy(current) }, write = { current = copy(it); writes++ })

    private fun xmlConfig() = AccessibilityServiceInfo().apply {
        eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        flags = AccessibilityServiceInfo.DEFAULT
        notificationTimeout = 100
    }

    private fun copy(i: AccessibilityServiceInfo) = AccessibilityServiceInfo().apply {
        eventTypes = i.eventTypes
        feedbackType = i.feedbackType
        flags = i.flags
        notificationTimeout = i.notificationTimeout
    }

    private fun snapshot(i: AccessibilityServiceInfo) = listOf(i.eventTypes, i.feedbackType, i.flags, i.notificationTimeout.toInt())

    @Test fun `switch on adds window events and interactive windows`() {
        tracking.set(true)
        assertThat(current.eventTypes)
            .isEqualTo(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED)
        assertThat(current.flags)
            .isEqualTo(AccessibilityServiceInfo.DEFAULT or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS)
        assertThat(current.feedbackType).isEqualTo(AccessibilityServiceInfo.FEEDBACK_GENERIC)
        assertThat(current.notificationTimeout).isEqualTo(100)
    }

    @Test fun `switch off returns the configuration to exactly what it was`() {
        val before = snapshot(current)
        repeat(3) {
            tracking.set(true)
            tracking.set(false)
        }
        assertThat(snapshot(current)).isEqualTo(before)
    }

    @Test fun `switch off from the start writes nothing`() {
        tracking.set(false)
        assertThat(writes).isEqualTo(0)
    }

    @Test fun `switching on twice writes once`() {
        tracking.set(true)
        tracking.set(true)
        assertThat(writes).isEqualTo(1)
    }

    @Test fun `no service info changes nothing`() {
        val none = WindowTracking(read = { null }, write = { writes++ })
        none.set(true)
        none.set(false)
        assertThat(writes).isEqualTo(0)
    }
}
