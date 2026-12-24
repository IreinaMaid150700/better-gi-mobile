package io.github.ireinamaid150700.skiptale.ui

import androidx.activity.ComponentActivity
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
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.home.AccessibilityState
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.Test
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalTestApi::class)
class SettingsSectionTest : UiTestBase() {

    private var settings by mutableStateOf(AutoSkipSettings())
    private var hideUid by mutableStateOf(false)
    private var openedSetup = 0

    private fun showSettings(
        initial: AutoSkipSettings = AutoSkipSettings(),
        hideUidOn: Boolean = false,
        accessibility: AccessibilityState = AccessibilityState.CONNECTED,
    ): ActivityScenario<ComponentActivity> {
        settings = initial
        hideUid = hideUidOn
        openedSetup = 0
        return show {
            SkipTaleTheme {
                SettingsSection(
                    settings = settings,
                    hideUid = hideUid,
                    accessibility = accessibility,
                    mode = AppMode.AUTO_SKIP,
                    onUseMode = {},
                    onOptionStrategyChange = { settings = settings.copy(optionStrategy = it) },
                    onDelayChange = { settings = settings.copy(delayBeforeChooseMs = it) },
                    onQuickSkipChange = { settings = settings.copy(quickSkip = it) },
                    onHideUidChange = { hideUid = it },
                    onOpenSetup = { openedSetup++ },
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

    private val hideUidLabel = "Che UID ở góc dưới bên\u00A0phải"
    private val limits = "Chưa che UID trong menu Paimon và các màn khác của game, người xem vẫn đọc được số ở đó. " +
        "Khi quay hoặc phát, hãy chọn chia sẻ toàn màn hình."
    private val warningOff = "Chưa che được vì Trợ năng chưa bật."
    private val warningNotResponding = "Chưa che được vì Trợ năng không phản hồi."

    @Test fun `hide uid is off by default`() {
        showSettings()
        compose.onNodeWithText(hideUidLabel).assertIsOff()
    }

    @Test fun `hide uid toggles from its label`() {
        showSettings()
        compose.onNodeWithText(hideUidLabel).performClick().assertIsOn()
        compose.onNodeWithText(hideUidLabel).performClick().assertIsOff()
    }

    @Test fun `hide uid row is at least 48dp and stays enabled without accessibility`() {
        showSettings(accessibility = AccessibilityState.OFF)
        compose.onNodeWithText(hideUidLabel).assertHeightIsAtLeast(48.dp).assertIsEnabled()
    }

    @Test fun `warning shows its sentence for each accessibility state when on`() {
        showSettings(hideUidOn = true, accessibility = AccessibilityState.OFF)
        compose.onNodeWithText(warningOff).assertExists()
        compose.onNodeWithText(warningNotResponding).assertDoesNotExist()
        compose.onNodeWithText("Mở Thiết lập").assertExists()

        showSettings(hideUidOn = true, accessibility = AccessibilityState.NOT_RESPONDING)
        compose.onNodeWithText(warningNotResponding).assertExists()
        compose.onNodeWithText(warningOff).assertDoesNotExist()
        compose.onNodeWithText("Mở Thiết lập").assertExists()
    }

    @Test fun `no warning while connecting or connected`() {
        listOf(AccessibilityState.CONNECTING, AccessibilityState.CONNECTED).forEach {
            showSettings(hideUidOn = true, accessibility = it)
            compose.onNodeWithText(hideUidLabel).assertIsOn()
            compose.onNodeWithText(warningOff).assertDoesNotExist()
            compose.onNodeWithText(warningNotResponding).assertDoesNotExist()
            compose.onNodeWithText("Mở Thiết lập").assertDoesNotExist()
        }
    }

    @Test fun `no warning when switch is off even if accessibility is off`() {
        listOf(AccessibilityState.OFF, AccessibilityState.NOT_RESPONDING).forEach {
            showSettings(hideUidOn = false, accessibility = it)
            compose.onNodeWithText(hideUidLabel).assertIsOff()
            compose.onNodeWithText(warningOff).assertDoesNotExist()
            compose.onNodeWithText(warningNotResponding).assertDoesNotExist()
            compose.onNodeWithText("Mở Thiết lập").assertDoesNotExist()
        }
    }

    @Test fun `warning appears when switch is turned on`() {
        showSettings(accessibility = AccessibilityState.OFF)
        compose.onNodeWithText(warningOff).assertDoesNotExist()
        compose.onNodeWithText(hideUidLabel).performClick()
        compose.onNodeWithText(warningOff).assertExists()
    }

    @Test fun `description and limits note show whether the switch is on or off`() {
        showSettings(hideUidOn = false)
        compose.onNodeWithText(limits).assertExists()
        showSettings(hideUidOn = true)
        compose.onNodeWithText(limits).assertExists()
        compose.onNodeWithText("Phủ một mảng màu đặc khi Genshin đang mở, kể cả lúc tự\u00A0tua\u00A0tắt.").assertExists()
    }

    @Test fun `open setup button calls back`() {
        showSettings(hideUidOn = true, accessibility = AccessibilityState.OFF)
        compose.onNodeWithText("Mở Thiết lập").performScrollTo().performClick()
        assertThat(openedSetup).isEqualTo(1)
    }

    @Test fun `no clipped text in hide uid card at font 130`() {
        RuntimeEnvironment.setFontScale(1.3f)
        showSettings(hideUidOn = true, accessibility = AccessibilityState.NOT_RESPONDING)
        compose.onNodeWithText(limits).assertExists()
        assertNoClippedText()
    }

    @Test fun shots() {
        val repository = SettingsRepository.get(app)
        val before = repository.settings.value
        val hideUidBefore = repository.hideUid.value
        repository.setDelayBeforeChooseMs(1500)
        forEachVariant { variant ->
            repository.setHideUid(false)
            launch {
                compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("AutoSkip")).performClick()
                shoot(it, "settings-$variant")
                // Thẻ Che UID nằm cuối trang, ngoài màn đầu: cuộn tới rồi chụp thêm.
                compose.onNodeWithText(limits).performScrollTo()
                shoot(it, "settings-hide-uid-$variant")
                // Bật công tắc khi Trợ năng chưa bật: thẻ hiện cảnh báo và nút "Mở Thiết lập".
                compose.onNodeWithText(hideUidLabel).performClick()
                compose.onNodeWithText("Mở Thiết lập").performScrollTo()
                shoot(it, "settings-hide-uid-warning-$variant")
            }
        }
        repository.setDelayBeforeChooseMs(before.delayBeforeChooseMs)
        repository.setHideUid(hideUidBefore)
    }

    /** Ảnh thẻ Che UID khi có cảnh báo, ở cỡ chữ thường, 130% và 200%; nền sáng. */
    @Test fun `warning shots`() {
        fun shootWarning(name: String, accessibility: AccessibilityState, fontScale: Float) {
            RuntimeEnvironment.setFontScale(fontScale)
            try {
                val scenario = showSettings(hideUidOn = true, accessibility = accessibility)
                compose.onNodeWithText("Mở Thiết lập").performScrollTo()
                compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
                shoot(scenario, name)
            } finally {
                RuntimeEnvironment.setFontScale(1f)
            }
        }
        val off = AccessibilityState.OFF
        val dead = AccessibilityState.NOT_RESPONDING
        shootWarning("settings-hide-uid-warning-off-bottom-light", off, 1f)
        shootWarning("settings-hide-uid-warning-off-bottom-font130", off, 1.3f)
        shootWarning("settings-hide-uid-warning-not-responding-light", dead, 1f)
        shootWarning("settings-hide-uid-warning-not-responding-font130", dead, 1.3f)
        shootWarning("settings-hide-uid-warning-font200", off, 2f)
    }
}
