package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import org.junit.Test

class TapPointsTest {
    @Test fun `advance point on 2400x1080`() {
        assertThat(TapPoints.advance(2400, 1080)).isEqualTo(FramePoint(720, 950))
    }

    @Test fun `advance point on 1920x1080`() {
        assertThat(TapPoints.advance(1920, 1080)).isEqualTo(FramePoint(576, 950))
    }
}
