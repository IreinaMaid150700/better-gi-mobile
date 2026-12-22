package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.corpus.Corpus
import org.junit.BeforeClass
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

class PickupDetectorTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun initOpenCv() = OpenCvTestSupport.ensureLoaded()
    }

    @Test
    fun `detects white, green and bright-snow pickup pills and ignores empty frame`() {
        val templates = TemplateLibrary()
        val bgr = Mat.zeros(1080, 2400, CvType.CV_8UC3)
        val gray = Mat.zeros(1080, 2400, CvType.CV_8UC1)
        try {
            assertThat(PickupDetector.detect(bgr, gray, templates)).isEmpty()

            // Nền ngoài sáng, pill tối ở y = 508..560 với chữ trắng và minimap tối ở góc trên trái.
            bgr.setTo(Scalar(200.0, 200.0, 200.0))
            Imgproc.rectangle(bgr, Point(240.0, 80.0), Point(330.0, 170.0), Scalar(40.0, 40.0, 40.0), -1)
            Imgproc.rectangle(bgr, Point(1408.0, 508.0), Point(1820.0, 560.0), Scalar(65.0, 65.0, 65.0), -1)
            Imgproc.rectangle(bgr, Point(1430.0, 520.0), Point(1465.0, 548.0), Scalar(220.0, 220.0, 220.0), -1)
            for (x in 1495..1750 step 12) {
                Imgproc.rectangle(bgr, Point(x.toDouble(), 528.0), Point((x + 6).toDouble(), 548.0), Scalar(240.0, 240.0, 240.0), -1)
            }
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            val found = PickupDetector.detect(bgr, gray, templates)
            assertThat(found).hasSize(1)
            assertThat(found.first().y).isIn(496..520)

            // Chữ xanh lá (đồ 2 sao như Vòng Bạc May Mắn) trên nền tối.
            bgr.setTo(Scalar(45.0, 45.0, 45.0))
            Imgproc.rectangle(bgr, Point(1430.0, 520.0), Point(1465.0, 548.0), Scalar(90.0, 235.0, 120.0), -1)
            for (x in 1495..1750 step 12) {
                Imgproc.rectangle(bgr, Point(x.toDouble(), 528.0), Point((x + 6).toDouble(), 548.0), Scalar(100.0, 245.0, 120.0), -1)
            }
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            val foundGreen = PickupDetector.detect(bgr, gray, templates)
            assertThat(foundGreen).hasSize(1)
            assertThat(foundGreen.first().y).isIn(496..524)

            // Nền tuyết sáng (~195), chữ trắng sáng (~252), giữ minimap tối.
            bgr.setTo(Scalar(195.0, 195.0, 195.0))
            Imgproc.rectangle(bgr, Point(240.0, 80.0), Point(330.0, 170.0), Scalar(40.0, 40.0, 40.0), -1)
            Imgproc.rectangle(bgr, Point(1430.0, 520.0), Point(1465.0, 548.0), Scalar(90.0, 90.0, 90.0), -1)
            for (x in 1495..1750 step 12) {
                Imgproc.rectangle(bgr, Point(x.toDouble(), 528.0), Point((x + 6).toDouble(), 548.0), Scalar(252.0, 252.0, 252.0), -1)
            }
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            val foundBright = PickupDetector.detect(bgr, gray, templates)
            assertThat(foundBright).hasSize(1)
            assertThat(foundBright.first().y).isIn(496..524)
        } finally {
            gray.release()
            bgr.release()
        }
    }

    @Test
    fun `no false positives on corpus samples including NPC talk prompt`() {
        val detector = DialogueDetector()
        val samples = Corpus.all()
        assertThat(samples).isNotEmpty()
        for (sample in samples) {
            val mat = sample.loadBgr()
            try {
                val scene = detector.detect(mat)
                assertThat(scene.pickups).isEmpty()
            } finally {
                mat.release()
            }
        }
    }
}
