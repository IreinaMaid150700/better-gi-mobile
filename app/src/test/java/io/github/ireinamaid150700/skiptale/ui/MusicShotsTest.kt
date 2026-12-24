package io.github.ireinamaid150700.skiptale.ui

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.home.AccessibilityState
import io.github.ireinamaid150700.skiptale.core.home.HomeState
import io.github.ireinamaid150700.skiptale.core.music.MusicLastRun
import io.github.ireinamaid150700.skiptale.core.music.MusicStatusCard
import io.github.ireinamaid150700.skiptale.core.music.MusicWarning
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File

/**
 * Ảnh nghiệm thu giai đoạn 2 (đặc tả Designer mục 9) ghi ra `app/build/shots/`, sáng, tối và chữ 130%. Trang 千音雅集 dài,
 * nên chụp trên màn cao 360×1900 dp để thấy đủ sáu thẻ.
 */
class MusicShotsTest : UiTestBase() {

    private val actions = SetupActions({}, {}, {}, {}, {}, {}, {})

    private fun music(
        name: String,
        card: MusicStatusCard,
        lastRun: MusicLastRun? = null,
        modeActive: Boolean = true,
        offsetMs: Int = 0,
    ) = forEachVariant { variant ->
        val scenario = show {
            SkipTaleTheme {
                MusicSection(
                    modeActive = modeActive,
                    statusCard = card,
                    lastRun = lastRun,
                    offsetMs = offsetMs,
                    onUseMode = {},
                    onOffsetChange = {},
                    onOpenSetup = {},
                )
            }
        }
        shoot(scenario, "music-$name-$variant")
    }

    @Test @Config(qualifiers = "w360dp-h1900dp-port-480dpi")
    fun `music page shots in the five states of the status card`() {
        music("need-a11y", MusicStatusCard.NEED_ACCESSIBILITY)
        music("need-capture", MusicStatusCard.NEED_CAPTURE, MusicLastRun(0, MusicWarning.PushedToBackground("com.example.system")))
        music("ready", MusicStatusCard.READY)
        music("paused", MusicStatusCard.PAUSED, MusicLastRun(86, MusicWarning.GesturesCancelled(4)), offsetMs = -30)
        music("playing", MusicStatusCard.PLAYING, MusicLastRun(128), offsetMs = 30)
        music("mode-inactive", MusicStatusCard.READY, modeActive = false)
        assertThat(File("build/shots/music-playing-font130.png").exists()).isTrue()
    }

    @Test @Config(qualifiers = "w360dp-h1400dp-port-480dpi")
    fun `autoskip page shots with the mode card`() {
        for ((name, mode) in listOf("active" to AppMode.AUTO_SKIP, "inactive" to AppMode.MUSIC)) {
            forEachVariant { variant ->
                val scenario = show {
                    SkipTaleTheme {
                        SettingsSection(
                            settings = AutoSkipSettings(),
                            hideUid = false,
                            accessibility = AccessibilityState.CONNECTED,
                            mode = mode,
                            onUseMode = {},
                            onOptionStrategyChange = {},
                            onDelayChange = {},
                            onQuickSkipChange = {},
                            onHideUidChange = {},
                            onOpenSetup = {},
                        )
                    }
                }
                shoot(scenario, "settings-mode-$name-$variant")
            }
        }
    }

    @Test fun `setup S6 and S7 shots in music mode`() {
        for ((name, home) in listOf("s6" to HomeState.AUTO_SKIP_OFF, "s7" to HomeState.AUTO_SKIP_ON)) {
            forEachVariant { variant ->
                val scenario = show {
                    SkipTaleTheme {
                        SetupSection(SetupUiState(home, null, sharing = true, showHelpLink = true, mode = AppMode.MUSIC), actions)
                    }
                }
                shoot(scenario, "setup-music-$name-$variant")
            }
        }
    }
}
