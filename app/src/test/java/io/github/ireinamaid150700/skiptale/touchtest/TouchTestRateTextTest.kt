package io.github.ireinamaid150700.skiptale.touchtest

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touchtest.FingerGroup
import io.github.ireinamaid150700.skiptale.core.touchtest.UnavoidableCancels
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TouchTestRateTextTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test fun `cancel rate text shows count and rounded percent and only 0 over 0 without cases`() {
        assertThat(cancelRateText(app, UnavoidableCancels(FingerGroup.THREE, 2, 1))).isEqualTo("1/2 (50%)")
        assertThat(cancelRateText(app, UnavoidableCancels(FingerGroup.FOUR_PLUS, 3, 1))).isEqualTo("1/3 (33%)")
        assertThat(cancelRateText(app, UnavoidableCancels(FingerGroup.THREE, 3, 2))).isEqualTo("2/3 (67%)")
        assertThat(cancelRateText(app, UnavoidableCancels(FingerGroup.THREE, 0, 0))).isEqualTo("0/0")
    }
}
