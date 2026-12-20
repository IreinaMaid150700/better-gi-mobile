package io.github.ireinamaid150700.skiptale.core.geometry

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CaptureGeometryTest {
    @Test fun `1080p phone keeps size and maps identity`() {
        val g = CaptureGeometry(2400, 1080)
        assertThat(g.frameWidth).isEqualTo(2400)
        assertThat(g.frameHeight).isEqualTo(1080)
        assertThat(g.toScreen(FramePoint(1200, 540))).isEqualTo(ScreenPoint(1200f, 540f))
    }

    @Test fun `1440p phone is scaled to height 1080`() {
        val g = CaptureGeometry(3200, 1440)
        assertThat(g.frameWidth).isEqualTo(2400)
        assertThat(g.toScreen(FramePoint(1200, 540))).isEqualTo(ScreenPoint(1600f, 720f))
    }

    @Test fun `720p phone is scaled to height 1080`() {
        val g = CaptureGeometry(1600, 720)
        assertThat(g.frameWidth).isEqualTo(2400)
        assertThat(g.toScreen(FramePoint(2400, 1080))).isEqualTo(ScreenPoint(1600f, 720f))
    }

    @Test fun `portrait raw size is treated as landscape`() {
        val g = CaptureGeometry(1080, 2400)
        assertThat(g.screenWidth).isEqualTo(2400)
        assertThat(g.screenHeight).isEqualTo(1080)
        assertThat(g.frameWidth).isEqualTo(2400)
    }

    @Test fun `19_5 by 9 phone`() {
        assertThat(CaptureGeometry(2340, 1080).frameWidth).isEqualTo(2340)
    }

    @Test fun `frame width is rounded to an even number`() {
        assertThat(CaptureGeometry(2856, 1280).frameWidth).isEqualTo(2410)
    }

    @Test fun `16 by 10 tablet`() {
        assertThat(CaptureGeometry(2560, 1600).frameWidth).isEqualTo(1728)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects empty size`() {
        CaptureGeometry(0, 1080)
    }
}
