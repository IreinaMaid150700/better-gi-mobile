package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import org.junit.Before
import org.junit.Test

class TemplatesPresentTest {
    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    @Test fun `required templates load from classpath`() {
        val lib = TemplateLibrary()
        listOf(Templates.TALK_INDICATOR, Templates.OPTION_BUBBLE).forEach { assertThat(lib.gray(it).empty()).isFalse() }
    }
}
