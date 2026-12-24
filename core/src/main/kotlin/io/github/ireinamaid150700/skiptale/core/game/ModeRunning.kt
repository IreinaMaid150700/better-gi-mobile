package io.github.ireinamaid150700.skiptale.core.game

import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState

/**
 * Chế độ hiện tại đang chạy hay chưa, cho màn Thiết lập (S6, S7). AutoSkip: công tắc đang bật. 千音雅集: chỉ khi đang tự chơi
 * ([MusicSessionState.PLAYING]); tạm dừng vẫn là chưa chạy.
 */
fun modeRunning(mode: AppMode, autoSkipEnabled: Boolean, musicSession: MusicSessionState): Boolean = when (mode) {
    AppMode.AUTO_SKIP -> autoSkipEnabled
    AppMode.MUSIC -> musicSession == MusicSessionState.PLAYING
}
