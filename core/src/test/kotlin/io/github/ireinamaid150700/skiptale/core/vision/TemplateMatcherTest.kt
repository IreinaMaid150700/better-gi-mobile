package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

class TemplateMatcherTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    private fun template(): Mat = Mat.zeros(24, 24, CvType.CV_8UC1).also {
        Imgproc.line(it, Point(0.0, 0.0), Point(23.0, 23.0), Scalar(255.0), 3)
        Imgproc.line(it, Point(23.0, 0.0), Point(0.0, 23.0), Scalar(255.0), 3)
    }

    private fun scene(vararg at: FramePoint): Mat {
        Core.setRNGSeed(42); val s = Mat(300, 400, CvType.CV_8UC1); Core.randu(s, 0.0, 60.0)
        at.forEach { template().copyTo(s.submat(it.y, it.y + 24, it.x, it.x + 24)) }; return s
    }

    private val full = Box(0, 0, 400, 300)

    @Test fun `finds every copy sorted top to bottom`() {
        val m = TemplateMatcher.findAll(scene(FramePoint(200, 150), FramePoint(50, 60)), template(), full)
        assertThat(m.map { it.box }).containsExactly(Box(50, 60, 24, 24), Box(200, 150, 24, 24)).inOrder()
        assertThat(m.minOf { it.score }).isGreaterThan(0.99)
    }

    @Test fun `respects roi`() {
        val m = TemplateMatcher.findAll(scene(FramePoint(200, 150), FramePoint(50, 60)), template(), Box(0, 0, 150, 300))
        assertThat(m.map { it.box }).containsExactly(Box(50, 60, 24, 24))
    }

    @Test fun `roi smaller than template returns nothing`() {
        assertThat(TemplateMatcher.findAll(scene(FramePoint(50, 60)), template(), Box(0, 0, 10, 10))).isEmpty()
    }

    @Test fun `no copy means no best match`() { assertThat(TemplateMatcher.findBest(scene(), template(), full)).isNull() }

    @Test fun `max results caps output`() {
        assertThat(TemplateMatcher.findAll(scene(FramePoint(200, 150), FramePoint(50, 60)), template(), full, maxResults = 1)).hasSize(1)
    }

    @Test fun `find best returns the copy`() {
        assertThat(TemplateMatcher.findBest(scene(FramePoint(50, 60)), template(), full)!!.box).isEqualTo(Box(50, 60, 24, 24))
    }
}
