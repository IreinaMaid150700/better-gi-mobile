package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.home.HomeState
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Chữ của S6 và S7 theo chế độ (đặc tả Designer mục 3). */
class SetupModeTest : UiTestBase() {

    private val actions = SetupActions({}, {}, {}, {}, {}, {}, {})

    private val musicReadyBody = "Chế độ 千音雅集 đang dùng. Mở Genshin Impact, vào bài nhạc rồi bấm nút tròn nổi để bắt đầu."
    private val musicOnBody = "SkipTale đang chạm thay bạn khi game ở phía trước. Bấm nút tròn nổi để dừng."
    private val autoReadyBody = "Tự tua đang tắt. Mở Genshin Impact rồi bấm nút tròn nổi để bật."
    private val autoOnBody = "SkipTale tự tua khi bạn gặp hội thoại trong game. Bấm nút tròn nổi để tắt."

    @Before fun fresh() {
        SettingsRepository.resetForTest()
        AppState.musicSession.value = MusicSessionState.READY
    }

    @After fun cleanUp() {
        fresh()
        SettingsRepository.get(app).setMode(AppMode.AUTO_SKIP)
    }

    private fun setup(home: HomeState, mode: AppMode) = show {
        SkipTaleTheme { SetupSection(SetupUiState(home, null, sharing = true, showHelpLink = true, mode = mode), actions) }
    }

    @Test fun `S6 in music mode says ready for music`() {
        setup(HomeState.AUTO_SKIP_OFF, AppMode.MUSIC)
        compose.onNodeWithText("Sẵn sàng").assertExists()
        compose.onNodeWithText(musicReadyBody).assertExists()
        compose.onAllNodesWithText(autoReadyBody).assertCountEquals(0)
        compose.onNodeWithText("Dừng chia sẻ màn hình").assertExists()
    }

    @Test fun `S7 in music mode says playing`() {
        setup(HomeState.AUTO_SKIP_ON, AppMode.MUSIC)
        compose.onNodeWithText("Đang tự chơi").assertExists()
        compose.onNodeWithText(musicOnBody).assertExists()
        compose.onAllNodesWithText("Tự tua đang bật").assertCountEquals(0)
        compose.onNodeWithText("Dừng chia sẻ màn hình").assertExists()
    }

    @Test fun `S6 and S7 in auto skip mode keep their old text`() {
        setup(HomeState.AUTO_SKIP_OFF, AppMode.AUTO_SKIP)
        compose.onNodeWithText(autoReadyBody).assertExists()
        setup(HomeState.AUTO_SKIP_ON, AppMode.AUTO_SKIP)
        compose.onNodeWithText("Tự tua đang bật").assertExists()
        compose.onNodeWithText(autoOnBody).assertExists()
    }

    private fun sharingInMusicMode(session: MusicSessionState, block: () -> Unit) {
        SettingsRepository.get(app).setMode(AppMode.MUSIC)
        AppState.accessibilityConnected.value = true
        AppState.setCaptureState(CaptureState.RUNNING)
        AppState.musicSession.value = session
        launch { block() }
    }

    @Test fun `the main screen shows S6 while ready or paused and S7 while playing`() {
        sharingInMusicMode(MusicSessionState.READY) { compose.onNodeWithText(musicReadyBody).assertExists() }
        sharingInMusicMode(MusicSessionState.PAUSED) { compose.onNodeWithText(musicReadyBody).assertExists() }
        sharingInMusicMode(MusicSessionState.PLAYING) {
            compose.onNodeWithText("Đang tự chơi").assertExists()
            compose.onNodeWithText(musicOnBody).assertExists()
        }
    }

    @Test fun `the main screen ignores auto skip while in music mode and ignores the session in auto skip mode`() {
        AppState.autoSkipEnabled.value = true
        sharingInMusicMode(MusicSessionState.READY) { compose.onNodeWithText(musicReadyBody).assertExists() }
        SettingsRepository.get(app).setMode(AppMode.AUTO_SKIP)
        AppState.musicSession.value = MusicSessionState.PLAYING
        AppState.autoSkipEnabled.value = false
        launch { compose.onNodeWithText(autoReadyBody).assertExists() }
    }
}
