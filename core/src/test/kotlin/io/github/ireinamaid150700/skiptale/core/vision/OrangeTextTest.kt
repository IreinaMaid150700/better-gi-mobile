package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar

class OrangeTextTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    private fun white() = Mat(1080, 2400, CvType.CV_8UC3, Scalar(255.0, 255.0, 255.0))

    @Test fun `strip starts 8px right of bubble`() { assertThat(OrangeText.strip(Box(1300, 500, 40, 40), 2400)).isEqualTo(Box(1348, 500, 535, 40)) }

    @Test fun `strip is clipped at frame edge`() { assertThat(OrangeText.strip(Box(2260, 500, 40, 40), 2400)).isEqualTo(Box(2308, 500, 92, 40)) }

    @Test fun `ratio counts orange pixels`() {
        val f = white(); f.submat(500, 540, 1348, 1348 + 267).setTo(Scalar(50.0, 200.0, 250.0)) // BGR
        assertThat(OrangeText.ratio(f, Box(1348, 500, 535, 40))).isWithin(0.001).of(267.0 / 535.0)
    }

    @Test fun `colour just outside range is not orange`() {
        val f = white(); f.submat(500, 540, 1348, 1883).setTo(Scalar(50.0, 200.0, 242.0))
        assertThat(OrangeText.ratio(f, Box(1348, 500, 535, 40))).isEqualTo(0.0)
    }

    @Test fun `empty strip has zero ratio`() { assertThat(OrangeText.ratio(white(), Box(2400, 0, 0, 40))).isEqualTo(0.0) }

    @Test fun `threshold decides orange`() {
        assertThat(OrangeText.isOrange(OrangeText.RATIO_THRESHOLD + 0.001)).isTrue()
        assertThat(OrangeText.isOrange(OrangeText.RATIO_THRESHOLD)).isFalse()
    }
}
