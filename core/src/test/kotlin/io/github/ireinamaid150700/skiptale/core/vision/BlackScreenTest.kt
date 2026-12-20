package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar

class BlackScreenTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    private fun gray() = Mat(1080, 2400, CvType.CV_8UC1, Scalar(80.0))

    @Test fun `fully black band is not clickable`() {
        val g = gray(); g.submat(360, 720, 0, 2400).setTo(Scalar(0.0))
        assertThat(BlackScreen.ratio(g)).isEqualTo(1.0); assertThat(BlackScreen.isClickable(1.0)).isFalse()
    }

    @Test fun `sixty percent black band is clickable`() {
        val g = gray(); g.submat(360, 720, 0, 1440).setTo(Scalar(0.0))
        assertThat(BlackScreen.ratio(g)).isWithin(1e-9).of(0.6); assertThat(BlackScreen.isClickable(0.6)).isTrue()
    }

    @Test fun `forty percent black band is not clickable`() { assertThat(BlackScreen.isClickable(0.4)).isFalse() }

    @Test fun `exactly half is clickable`() {
        val g = gray(); g.submat(360, 720, 0, 1200).setTo(Scalar(0.0))
        assertThat(BlackScreen.isClickable(BlackScreen.ratio(g))).isTrue()
    }

    @Test fun `black outside band is ignored`() {
        val g = gray(); g.submat(0, 360, 0, 2400).setTo(Scalar(0.0)); assertThat(BlackScreen.ratio(g)).isEqualTo(0.0)
    }
}
