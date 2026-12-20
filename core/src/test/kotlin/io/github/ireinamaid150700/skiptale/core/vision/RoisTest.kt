package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.diag.UidMask
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.junit.Test

class RoisTest {
    @Test fun `rois on 2400x1080`() {
        assertThat(Rois.talkIndicator(2400, 1080)).isEqualTo(Box(0, 0, 800, 135))
        assertThat(Rois.options(2400, 1080)).isEqualTo(Box(1200, 90, 800, 980))
        assertThat(Rois.blackBand(2400, 1080)).isEqualTo(Box(0, 360, 2400, 360))
    }

    @Test fun `options roi on 1920x1080`() { assertThat(Rois.options(1920, 1080)).isEqualTo(Box(960, 90, 640, 980)) }

    @Test fun `uid mask never overlaps options roi`() {
        listOf(1920, 2340, 2400, 2410).forEach { w ->
            assertThat(UidMask.region(w, 1080).x).isAtLeast(Rois.options(w, 1080).right)
        }
    }
}
