package io.github.ireinamaid150700.skiptale.core.diag

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar

class UidMaskTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    @Test fun `region for 2400x1080`() {
        assertThat(UidMask.region(2400, 1080)).isEqualTo(Box(2016, 1016, 384, 64))
    }

    @Test fun `region for 1920x1080`() {
        assertThat(UidMask.region(1920, 1080)).isEqualTo(Box(1613, 1016, 307, 64))
    }

    @Test fun `apply blacks out only the uid region`() {
        val m = Mat(1080, 2400, CvType.CV_8UC3, Scalar(255.0, 255.0, 255.0))
        UidMask.apply(m)
        assertThat(m.get(1050, 2100).toList()).containsExactly(0.0, 0.0, 0.0).inOrder()
        assertThat(m.get(100, 100).toList()).containsExactly(255.0, 255.0, 255.0).inOrder()
    }
}
