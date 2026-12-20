package io.github.ireinamaid150700.skiptale.core.diag

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SampleMetaTest {
    private val meta = SampleMeta(
        "0.1.0-spike", "Xiaomi 2201117TG", 34, 2400, 1080, 440, 2400, 1080,
        0, 0, 0, 0, "com.miHoYo.GenshinImpact", 1765000000000L,
    )

    @Test fun `round trips through properties`() {
        assertThat(SampleMeta.fromProperties(meta.toProperties())).isEqualTo(meta)
    }

    @Test fun `uses stable key names`() {
        assertThat(meta.toProperties().stringPropertyNames()).containsExactly(
            "app.version", "device.model", "device.sdk", "screen.width", "screen.height", "screen.densityDpi",
            "frame.width", "frame.height", "cutout.left", "cutout.top", "cutout.right", "cutout.bottom",
            "foreground.package", "captured.at",
        )
    }
}
