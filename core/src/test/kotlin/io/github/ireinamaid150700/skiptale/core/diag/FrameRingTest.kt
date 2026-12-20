package io.github.ireinamaid150700.skiptale.core.diag

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar

class FrameRingTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    private fun marked(v: Double) = Mat(2, 2, CvType.CV_8UC1, Scalar(v))

    @Test fun `keeps newest frames oldest first`() {
        val r = FrameRing(5); val mats = (1..7).map { marked(it.toDouble()) }; mats.forEach(r::push)
        assertThat(r.snapshot().map { it.get(0, 0)[0] }).containsExactly(3.0, 4.0, 5.0, 6.0, 7.0).inOrder()
        assertThat(mats[0].empty()).isTrue()
    }

    @Test fun `clear releases everything`() { val r = FrameRing(); r.push(marked(1.0)); r.clear(); assertThat(r.snapshot()).isEmpty() }
}
