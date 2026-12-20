package io.github.ireinamaid150700.skiptale.core.diag

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.engine.Tap
import io.github.ireinamaid150700.skiptale.core.engine.TapReason
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import io.github.ireinamaid150700.skiptale.core.vision.OptionBubble
import io.github.ireinamaid150700.skiptale.core.vision.Scene
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar

class SceneAnnotatorTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    @Test fun `draws on a copy only`() {
        val src = Mat(1080, 2400, CvType.CV_8UC3, Scalar(255.0, 255.0, 255.0))
        val scene = Scene(true, Box(10, 10, 50, 50), listOf(OptionBubble(Box(1500, 300, 40, 40), false)), null, 0.0)
        val out = SceneAnnotator.annotate(src, scene, Tap(FramePoint(720, 950), TapReason.ADVANCE))
        assertThat(src.get(300, 1500).toList()).containsExactly(255.0, 255.0, 255.0).inOrder()
        assertThat(out.get(300, 1500).toList()).containsExactly(255.0, 0.0, 0.0).inOrder()
        assertThat(out.get(950, 720).toList()).containsExactly(255.0, 0.0, 255.0).inOrder()
    }
}
