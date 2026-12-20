package io.github.ireinamaid150700.skiptale.core.geometry

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BoxTest {
    @Test fun `center and contains`() {
        val b = Box(10, 20, 30, 40)
        assertThat(b.center).isEqualTo(FramePoint(25, 40))
        assertThat(b.contains(FramePoint(10, 20))).isTrue()
        assertThat(b.contains(FramePoint(40, 20))).isFalse()
    }

    @Test fun `clip keeps box inside frame`() {
        assertThat(Box(2300, 1000, 200, 200).clipTo(2400, 1080)).isEqualTo(Box(2300, 1000, 100, 80))
    }

    @Test fun `clip of box outside frame is empty`() {
        assertThat(Box(2500, 0, 10, 10).clipTo(2400, 1080).isEmpty).isTrue()
    }
}
