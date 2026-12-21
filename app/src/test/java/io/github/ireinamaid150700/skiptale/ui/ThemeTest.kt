package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.Test
import org.robolectric.annotation.Config

class ThemeTest : UiTestBase() {

    private fun scheme(): ColorScheme {
        lateinit var scheme: ColorScheme
        show { SkipTaleTheme { scheme = MaterialTheme.colorScheme } }
        return scheme
    }

    /** Tên vai trò và giá trị, đọc từ các getter `getPrimary-0d7_KjU`. */
    private fun roles(scheme: ColorScheme): Map<String, Long> = ColorScheme::class.java.methods
        .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == Long::class.javaPrimitiveType }
        .associate { m ->
            m.name.removePrefix("get").substringBefore('-').replaceFirstChar { it.lowercase() } to m.invoke(scheme) as Long
        }

    private fun assertOnlySameAsDefault(default: ColorScheme, vararg allowed: String) {
        val defaults = roles(default)
        val actual = roles(scheme())
        assertThat(actual).hasSize(48)
        assertThat(allowed.toList()).containsAtLeastElementsIn(actual.filter { defaults[it.key] == it.value }.keys)
    }

    @Test fun `light scheme matches spec`() {
        val scheme = scheme()
        assertThat(scheme.primary).isEqualTo(Color(0xFF4B53BC))
        assertThat(scheme.secondary).isEqualTo(Color(0xFF5B5D72))
        assertThat(scheme.surfaceContainerLow).isEqualTo(Color(0xFFFFFFFF))
        assertThat(scheme.primaryFixed).isEqualTo(Color(0xFFE0E0FF))
    }

    @Test @Config(qualifiers = "+night") fun `dark scheme matches spec`() {
        val scheme = scheme()
        assertThat(scheme.primary).isEqualTo(Color(0xFFBDC2FF))
        assertThat(scheme.surfaceContainerLow).isEqualTo(Color(0xFF1C1D24))
    }

    @Test fun `no default purple left`() = assertOnlySameAsDefault(
        lightColorScheme(),
        "surfaceContainerLowest", "onPrimary", "onSecondary", "onTertiary",
        "error", "onError", "errorContainer", "onErrorContainer", "scrim",
    )

    @Test @Config(qualifiers = "+night") fun `no default purple left in dark`() = assertOnlySameAsDefault(
        darkColorScheme(),
        "error", "onError", "errorContainer", "onErrorContainer", "scrim",
    )

    private fun assertLightStatusBar(expected: Boolean) = launch { scenario ->
        scenario.onActivity {
            val bars = WindowCompat.getInsetsController(it.window, it.window.decorView)
            assertThat(bars.isAppearanceLightStatusBars).isEqualTo(expected)
        }
    }

    @Test fun `system bar icons follow theme`() = assertLightStatusBar(true)

    @Test @Config(qualifiers = "+night") fun `system bar icons follow theme in dark`() = assertLightStatusBar(false)
}
