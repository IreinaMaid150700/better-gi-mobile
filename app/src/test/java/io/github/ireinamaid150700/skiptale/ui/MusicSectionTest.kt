package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.music.MusicLastRun
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.core.music.MusicStatusCard
import io.github.ireinamaid150700.skiptale.core.music.MusicWarning
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class MusicSectionTest : UiTestBase() {

    private var offset by mutableIntStateOf(0)
    private var modeActive by mutableStateOf(true)
    private var card by mutableStateOf(MusicStatusCard.READY)
    private var lastRun by mutableStateOf<MusicLastRun?>(null)
    private val calls = mutableListOf<String>()

    @Before fun fresh() {
        SettingsRepository.resetForTest()
        AppState.musicSession.value = MusicSessionState.READY
        AppState.musicLastRun.value = null
    }

    @After fun cleanUp() = fresh()

    private fun showMusic(initialOffset: Int = 0) = show {
        offset = initialOffset
        SkipTaleTheme {
            MusicSection(
                modeActive = modeActive,
                statusCard = card,
                lastRun = lastRun,
                offsetMs = offset,
                onUseMode = { calls += "use" },
                onOffsetChange = { offset = it },
                onOpenSetup = { calls += "setup" },
            )
        }
    }

    private fun str(id: Int, vararg args: Any) = app.getString(id, *args)

    // Thẻ trạng thái

    private val statusRows = mapOf(
        MusicStatusCard.NEED_ACCESSIBILITY to Triple(R.string.music_need_a11y_title, R.string.music_need_a11y_body, true),
        MusicStatusCard.NEED_CAPTURE to Triple(R.string.music_need_capture_title, R.string.music_need_capture_body, true),
        MusicStatusCard.READY to Triple(R.string.music_ready_title, R.string.music_ready_body, false),
        MusicStatusCard.PAUSED to Triple(R.string.music_paused_title, R.string.music_paused_body, false),
        MusicStatusCard.PLAYING to Triple(R.string.music_playing_title, R.string.music_playing_body, false),
    )

    @Test fun `each status row shows its title and body and only the first two have the setup button`() {
        showMusic()
        for ((row, texts) in statusRows) {
            card = row
            compose.waitForIdle()
            compose.onNodeWithText(str(texts.first)).assertExists()
            compose.onNodeWithText(str(texts.second)).assertExists()
            val setupButtons = compose.onAllNodesWithText("Mở Thiết lập")
            setupButtons.assertCountEquals(if (texts.third) 1 else 0)
        }
    }

    @Test fun `the setup button of a warning row opens setup`() {
        card = MusicStatusCard.NEED_CAPTURE
        showMusic()
        compose.onNodeWithText("Mở Thiết lập").performClick()
        assertThat(calls).containsExactly("setup")
    }

    @Test fun `status card is a polite live region that keeps its node while the row changes`() {
        card = MusicStatusCard.READY
        showMusic()
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        val before = compose.onNode(polite and hasText("Sẵn sàng", substring = true)).fetchSemanticsNode().id
        card = MusicStatusCard.PLAYING
        compose.waitForIdle()
        val after = compose.onNode(polite and hasText("Đang tự chơi", substring = true)).fetchSemanticsNode().id
        assertThat(after).isEqualTo(before)
    }

    @Test fun `status card is hidden when music is not the current mode`() {
        modeActive = false
        showMusic()
        for (texts in statusRows.values) compose.onAllNodesWithText(str(texts.first)).assertCountEquals(0)
        compose.onNodeWithText("Chưa dùng chế độ này").assertExists()
    }

    // Thứ tự và thẻ Chế độ

    @Test fun `cards come in the order of the spec`() {
        lastRun = MusicLastRun(12)
        showMusic()
        val titles = listOf("Sẵn sàng", "Chế độ", "Lần chơi gần nhất", "Độ lệch thời điểm chạm", "Trước khi chơi", "Khi chơi")
        val tops = titles.map { compose.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertThat(tops).isInStrictOrder()
    }

    @Test fun `mode card shows the active line without a button`() {
        showMusic()
        compose.onNodeWithText("Đang dùng chế độ này").assertExists()
        compose.onAllNodesWithText("Dùng chế độ này").assertCountEquals(0)
        compose.onNodeWithText(str(R.string.mode_hint)).assertExists()
    }

    @Test fun `mode card offers the button when the mode is not in use`() {
        modeActive = false
        showMusic()
        compose.onNodeWithText("Dùng chế độ này").performClick()
        assertThat(calls).containsExactly("use")
    }

    @Test fun `the use button switches the mode and turns auto skip off`() = launch {
        val settings = SettingsRepository.get(app)
        AppState.autoSkipEnabled.value = true
        assertThat(settings.mode.value).isEqualTo(AppMode.AUTO_SKIP)
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("千音雅集")).performClick()
        compose.onNodeWithText("Dùng chế độ này").performClick()
        compose.waitForIdle()
        assertThat(settings.mode.value).isEqualTo(AppMode.MUSIC)
        assertThat(AppState.autoSkipEnabled.value).isFalse()
        compose.onNodeWithText("Đang dùng chế độ này").assertExists()
        compose.onAllNodesWithText("Dùng chế độ này").assertCountEquals(0)
    }

    @Test fun `the autoskip page starts with the mode card above the choice card`() = launch {
        SettingsRepository.get(app).setMode(AppMode.MUSIC)
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("AutoSkip")).performClick()
        compose.onNodeWithText("Chưa dùng chế độ này").assertExists()
        val mode = compose.onNodeWithText("Chế độ").fetchSemanticsNode().positionInRoot.y
        val choice = compose.onNodeWithText("Khi có nhiều lựa chọn").fetchSemanticsNode().positionInRoot.y
        assertThat(mode).isLessThan(choice)
    }

    @Test fun `the use button on the autoskip page brings auto skip back`() = launch {
        SettingsRepository.get(app).setMode(AppMode.MUSIC)
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("AutoSkip")).performClick()
        compose.onNodeWithText("Dùng chế độ này").performClick()
        compose.waitForIdle()
        assertThat(SettingsRepository.get(app).mode.value).isEqualTo(AppMode.AUTO_SKIP)
        compose.onNodeWithText("Đang dùng chế độ này").assertExists()
    }

    // Lần chơi gần nhất

    @Test fun `last run card is absent until the first run`() {
        showMusic()
        compose.onAllNodesWithText("Lần chơi gần nhất").assertCountEquals(0)
    }

    @Test fun `last run card shows the count and no warning by default`() {
        lastRun = MusicLastRun(0)
        showMusic()
        compose.onNodeWithText("Đã chạm 0 nốt.").assertExists()
        compose.onAllNodesWithText("Android đã hủy", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("đẩy game ra nền", substring = true).assertCountEquals(0)
        lastRun = MusicLastRun(250)
        compose.onNodeWithText("Đã chạm 250 nốt.").assertExists()
    }

    @Test fun `cancel warning carries the count and the background warning has its own text`() {
        lastRun = MusicLastRun(40, MusicWarning.GesturesCancelled(5))
        showMusic()
        compose.onNodeWithText(str(R.string.music_cancel_warning, 5)).assertExists()
        compose.onAllNodesWithText("đẩy game ra nền", substring = true).assertCountEquals(0)
        lastRun = MusicLastRun(40, MusicWarning.PushedToBackground("com.heytap.breeno"))
        compose.onNodeWithText(str(R.string.music_background_warning)).assertExists()
        compose.onAllNodesWithText("Android đã hủy", substring = true).assertCountEquals(0)
    }

    // Độ lệch

    private val earlier get() = compose.onNode(hasContentDescription("Chạm sớm hơn 10 ms"))
    private val later get() = compose.onNode(hasContentDescription("Chạm muộn hơn 10 ms"))
    private val slider get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))

    @Test fun `both buttons are 48dp and change the offset by 10 ms`() {
        showMusic()
        earlier.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).assertHasClickAction()
        later.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).assertHasClickAction()
        later.performClick()
        assertThat(offset).isEqualTo(10)
        later.performClick()
        earlier.performClick()
        earlier.performClick()
        earlier.performClick()
        assertThat(offset).isEqualTo(-10)
    }

    @Test fun `the buttons clamp at plus and minus 500`() {
        showMusic(initialOffset = 500)
        later.performClick()
        assertThat(offset).isEqualTo(500)
        earlier.performClick()
        assertThat(offset).isEqualTo(490)
        offset = -500
        compose.waitForIdle()
        earlier.performClick()
        assertThat(offset).isEqualTo(-500)
    }

    @Test fun `slider rounds to a multiple of 10 and clamps`() {
        showMusic()
        for ((input, expected) in listOf(34f to 30, 35f to 40, -34f to -30, -36f to -40, 499f to 500, 900f to 500, -900f to -500)) {
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(input) }
            compose.waitForIdle()
            assertThat(offset).isEqualTo(expected)
        }
    }

    @Test fun `reset button goes back to the default and carries its number`() {
        showMusic(initialOffset = -120)
        compose.onNodeWithText("Về mặc định (0 ms)").performClick()
        assertThat(offset).isEqualTo(0)
    }

    @Test fun `value text and state description follow the sign`() {
        showMusic()
        compose.onNodeWithText("0 ms").assertExists()
        slider.assert(hasStateDescription("Không lệch"))
        offset = 30
        compose.waitForIdle()
        compose.onNodeWithText("+30 ms").assertExists()
        slider.assert(hasStateDescription("Chạm muộn hơn 30 ms"))
        offset = -30
        compose.waitForIdle()
        compose.onNodeWithText("-30 ms").assertExists()
        slider.assert(hasStateDescription("Chạm sớm hơn 30 ms"))
        compose.onNodeWithText(str(R.string.music_offset_hint)).assertExists()
    }

    @Test fun `the buttons of the offset card save to the settings`() = launch {
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("千音雅集")).performClick()
        later.performClick()
        later.performClick()
        later.performClick()
        compose.waitForIdle()
        assertThat(SettingsRepository.get(app).musicOffsetMs.value).isEqualTo(30)
        compose.onNodeWithText("+30 ms").assertExists()
        compose.onNodeWithText("Về mặc định (0 ms)").performClick()
        assertThat(SettingsRepository.get(app).musicOffsetMs.value).isEqualTo(0)
    }

    // Hướng dẫn

    @Test fun `before playing has five steps with four and two bullets and the tail`() {
        showMusic()
        listOf(
            R.string.music_pre_title, R.string.music_pre_note, R.string.music_pre_1, R.string.music_gesture_1,
            R.string.music_gesture_2, R.string.music_gesture_3, R.string.music_gesture_4, R.string.music_pre_1_tail,
            R.string.music_pre_2, R.string.music_pre_2_a, R.string.music_pre_2_b, R.string.music_pre_3,
            R.string.music_pre_4, R.string.music_pre_5,
        ).forEach { compose.onNode(hasText(str(it)), useUnmergedTree = true).assertExists() }
        compose.onAllNodesWithText("•", useUnmergedTree = true).assertCountEquals(6)
    }

    @Test fun `while playing has four steps`() {
        showMusic()
        listOf(R.string.music_play_title, R.string.music_play_1, R.string.music_play_2, R.string.music_play_3, R.string.music_play_4)
            .forEach { compose.onNode(hasText(str(it)), useUnmergedTree = true).assertExists() }
    }

    @Test fun `no text is clipped at font 130 with every card shown`() {
        RuntimeEnvironment.setFontScale(1.3f)
        lastRun = MusicLastRun(12, MusicWarning.GesturesCancelled(4))
        offset = -30
        card = MusicStatusCard.PAUSED
        showMusic(initialOffset = -30)
        assertNoClippedText()
    }
}
