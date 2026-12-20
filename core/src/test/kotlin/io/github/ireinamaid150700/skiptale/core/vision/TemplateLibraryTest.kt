package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs

class TemplateLibraryTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    @Test fun `decodes png as single channel and caches`() {
        val png = MatOfByte(); Imgcodecs.imencode(".png", Mat(10, 12, CvType.CV_8UC3, Scalar(1.0, 2.0, 3.0)), png)
        var calls = 0; val lib = TemplateLibrary { calls++; png.toArray() }
        val a = lib.gray("x.png"); val b = lib.gray("x.png")
        assertThat(a.channels()).isEqualTo(1); assertThat(a.size()).isEqualTo(Size(12.0, 10.0))
        assertThat(b).isSameInstanceAs(a); assertThat(calls).isEqualTo(1)
    }

    @Test fun `missing template fails with its name`() {
        val e = assertThrows(IllegalStateException::class.java) { TemplateLibrary().gray("templates/nope.png") }
        assertThat(e).hasMessageThat().contains("templates/nope.png")
    }

    @Test fun `optional template is null when missing`() {
        assertThat(TemplateLibrary().grayOrNull("templates/nope.png")).isNull()
    }
}
