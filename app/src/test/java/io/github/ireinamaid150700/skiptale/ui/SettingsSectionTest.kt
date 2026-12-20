package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.Test
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalTestApi::class)
class SettingsSectionTest : UiTestBase() {

    private var settings by mutableStateOf(AutoSkipSettings())

    private fun showSettings(initial: AutoSkipSettings = AutoSkipSettings()) {
        settings = initial
        show {
            SkipTaleTheme {
                SettingsSection(
                    settings = settings,
                    onOptionStrategyChange = { settings = settings.copy(optionStrategy = it) },
                    onDelayChange = { settings = settings.copy(delayBeforeChooseMs = it) },
                    onQuickSkipChange = { settings = settings.copy(quickSkip = it) },
                )
            }
        }
    }

    private val slider get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))

    @Test fun `each row picks its strategy`() {
        showSettings(AutoSkipSettings(optionStrategy = OptionStrategy.NONE))
        listOf(
            "Câu đầu tiên" to OptionStrategy.FIRST,
            "Câu cuối cùng" to OptionStrategy.LAST,
            "Ngẫu nhiên" to OptionStrategy.RANDOM,
            "Không chọn, tôi tự bấm" to OptionStrategy.NONE,
        ).forEach { (label, strategy) ->
            compose.onNodeWithText(label).performClick().assertIsSelected()
            assertThat(settings.optionStrategy).isEqualTo(strategy)
        }
        compose.onNodeWithText("Ba kiểu đầu vẫn ưu tiên lựa chọn có dấu chấm than, rồi đến chữ cam.").assertExists()
    }

    private fun assertDelayAfterKey(key: Key, expected: Long) {
        showSettings(AutoSkipSettings(delayBeforeChooseMs = 1000))
        slider.requestFocus()
        slider.performKeyInput { pressKey(key) }
        compose.waitForIdle()
        assertThat(settings.delayBeforeChooseMs).isEqualTo(expected)
    }

    @Test fun `right key adds 100 ms`() = assertDelayAfterKey(Key.DirectionRight, 1100)

    @Test fun `left key removes 100 ms`() = assertDelayAfterKey(Key.DirectionLeft, 900)

    private fun assertDelayAfterProgress(progress: Float, expected: Long) {
        showSettings(AutoSkipSettings(delayBeforeChooseMs = 1000))
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(progress) }
        compose.waitForIdle()
        assertThat(settings.delayBeforeChooseMs).isEqualTo(expected)
    }

    @Test fun `talkback step up adds 100 ms`() = assertDelayAfterProgress(1100f, 1100)

    @Test fun `talkback step down removes 100 ms`() = assertDelayAfterProgress(900f, 900)

    @Test fun `delay is shown and read in seconds`() {
        listOf(0L to "Không chờ", 1500L to "1,5 giây", 5000L to "5 giây").forEach { (ms, text) ->
            showSettings(AutoSkipSettings(delayBeforeChooseMs = ms))
            compose.onNodeWithText(text).assertExists()
            slider.assert(hasStateDescription(text))
        }
    }

    @Test fun `quick skip toggles from its label`() {
        showSettings()
        compose.onNodeWithText("Tua nhanh hội thoại").performClick().assertIsOff()
        assertThat(settings.quickSkip).isFalse()
    }

    @Test fun `no clipped text at font 130`() {
        RuntimeEnvironment.setFontScale(1.3f)
        showSettings(AutoSkipSettings(delayBeforeChooseMs = 1500))
        assertNoClippedText()
    }

    @Test fun shots() {
        val repository = SettingsRepository.get(app)
        val before = repository.settings.value
        repository.setDelayBeforeChooseMs(1500)
        forEachVariant { variant ->
            launch {
                compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("AutoSkip")).performClick()
                shoot(it, "settings-$variant")
            }
        }
        repository.setDelayBeforeChooseMs(before.delayBeforeChooseMs)
    }
}
