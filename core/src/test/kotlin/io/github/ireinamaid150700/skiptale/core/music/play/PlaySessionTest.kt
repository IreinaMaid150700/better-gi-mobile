package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import io.github.ireinamaid150700.skiptale.core.music.MusicWarning
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.FindLanes
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.Pause
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.RequestCapture
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.Resume
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.Start
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.Stop
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.TapIgnored
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.Toast
import io.github.ireinamaid150700.skiptale.core.music.play.SessionAction.Warn
import org.junit.Test

class PlaySessionTest {

    private val breeno = "com.heytap.speechassist"
    private val launcher = "com.android.launcher"

    private fun tap(s: PlaySession, at: Long, capture: Boolean = true, game: Boolean = true) = s.onTap(at, capture, game)

    /** Phiên đang chơi, bắt đầu lúc [at] (tìm thấy cột ngay). */
    private fun playing(at: Long = 0): PlaySession {
        val s = PlaySession()
        assertThat(tap(s, at)).containsExactly(FindLanes(resume = false))
        assertThat(s.onLanes(found = true, nowMs = at)).containsExactly(Start)
        return s
    }

    /** Phiên tạm dừng: bắt đầu lúc 0, game rời phía trước lúc [awayAt] sang [pkg]. */
    private fun paused(awayAt: Long = 2_000, pkg: String = launcher): PlaySession {
        val s = playing()
        s.onForeground(false, pkg, awayAt)
        assertThat(s.onTick(awayAt + PlaySession.AWAY_DEBOUNCE_MS)).contains(Pause)
        return s
    }

    @Test
    fun `a tap without screen capture opens the app to ask for it and never starts`() {
        val s = PlaySession()
        assertThat(tap(s, 0, capture = false)).containsExactly(RequestCapture)
        assertThat(s.state).isEqualTo(MusicSessionState.READY)
        assertThat(s.searching).isFalse()
    }

    @Test
    fun `a tap when ready looks for lanes and starts only when they are found`() {
        val s = PlaySession()
        assertThat(tap(s, 0)).containsExactly(FindLanes(resume = false))
        assertThat(s.state).isEqualTo(MusicSessionState.READY)
        assertThat(s.onLanes(found = true, nowMs = 300)).containsExactly(Start)
        assertThat(s.state).isEqualTo(MusicSessionState.PLAYING)
    }

    @Test
    fun `no lanes when ready keeps ready and shows the no lanes toast even if the game is not in front`() {
        val s = PlaySession()
        assertThat(tap(s, 0, game = false)).containsExactly(FindLanes(resume = false))
        assertThat(s.onLanes(found = false, nowMs = 300)).containsExactly(Toast(PlayToast.NO_LANES))
        assertThat(s.state).isEqualTo(MusicSessionState.READY)
        // Bấm lại thì tìm lại, không có khoảng bỏ qua sau lần không thấy.
        assertThat(tap(s, 400)).containsExactly(FindLanes(resume = false))
    }

    @Test
    fun `taps while lanes are being looked for are ignored`() {
        val s = PlaySession()
        tap(s, 0)
        assertThat(tap(s, 100).single()).isInstanceOf(TapIgnored::class.java)
        assertThat(s.searching).isTrue()
    }

    @Test
    fun `a tap while playing stops at once and taps in the next 1500 ms are ignored`() {
        val s = playing(at = 0)
        assertThat(tap(s, 5_000)).containsExactly(Stop(SessionStopReason.USER))
        assertThat(s.state).isEqualTo(MusicSessionState.READY)
        assertThat(tap(s, 6_499).single()).isInstanceOf(TapIgnored::class.java)
        assertThat(tap(s, 6_500)).containsExactly(FindLanes(resume = false))
    }

    @Test
    fun `taps in the first 1500 ms after starting are ignored`() {
        val s = playing(at = 1_000)
        assertThat(tap(s, 2_499).single()).isInstanceOf(TapIgnored::class.java)
        assertThat(s.state).isEqualTo(MusicSessionState.PLAYING)
        assertThat(tap(s, 2_500)).containsExactly(Stop(SessionStopReason.USER))
    }

    @Test
    fun `leaving the game pauses only after 500 ms away without a break`() {
        val s = playing()
        assertThat(s.onForeground(false, launcher, 2_000)).isEmpty()
        assertThat(s.onTick(2_499)).isEmpty()
        assertThat(s.onForeground(true, "game", 2_400)).isEmpty() // quay lại trước 500 ms: đếm lại
        assertThat(s.onForeground(false, launcher, 3_000)).isEmpty()
        assertThat(s.onTick(3_499)).isEmpty()
        assertThat(s.state).isEqualTo(MusicSessionState.PLAYING)
        assertThat(s.onTick(3_500)).containsExactly(Pause)
        assertThat(s.state).isEqualTo(MusicSessionState.PAUSED)
    }

    @Test
    fun `coming back to the game does not resume by itself`() {
        val s = paused()
        assertThat(s.onForeground(true, "game", 4_000)).isEmpty()
        assertThat(s.onTick(10_000)).isEmpty()
        assertThat(s.state).isEqualTo(MusicSessionState.PAUSED)
    }

    @Test
    fun `a tap when paused with the game in front finds the lanes again and resumes`() {
        val s = paused()
        assertThat(tap(s, 9_000, game = true)).containsExactly(FindLanes(resume = true))
        assertThat(s.onLanes(found = true, nowMs = 9_200)).containsExactly(Resume)
        assertThat(s.state).isEqualTo(MusicSessionState.PLAYING)
    }

    @Test
    fun `no lanes on resume keeps paused and shows the resume toast`() {
        val s = paused()
        tap(s, 9_000, game = true)
        assertThat(s.onLanes(found = false, nowMs = 9_200)).containsExactly(Toast(PlayToast.RESUME_NO_LANES))
        assertThat(s.state).isEqualTo(MusicSessionState.PAUSED)
    }

    @Test
    fun `a tap when paused without the game in front changes nothing and shows the hint`() {
        val s = paused()
        assertThat(tap(s, 9_000, game = false)).containsExactly(Toast(PlayToast.RESUME_HINT))
        assertThat(s.state).isEqualTo(MusicSessionState.PAUSED)
        assertThat(s.searching).isFalse()
    }

    @Test
    fun `losing a permission or the bubble ends the open run and returns to ready`() {
        for (reason in listOf(SessionStopReason.ACCESSIBILITY_OFF, SessionStopReason.CAPTURE_STOPPED, SessionStopReason.OWNER_CHANGED)) {
            val play = playing()
            assertThat(play.onLost(reason)).containsExactly(Stop(reason))
            assertThat(play.state).isEqualTo(MusicSessionState.READY)
            val pause = paused()
            assertThat(pause.onLost(reason)).containsExactly(Stop(reason))
            assertThat(pause.state).isEqualTo(MusicSessionState.READY)
        }
        assertThat(PlaySession().onLost(SessionStopReason.CAPTURE_STOPPED)).isEmpty()
    }

    @Test
    fun `losing a permission while looking for lanes drops the search result`() {
        val s = PlaySession()
        tap(s, 0)
        assertThat(s.onLost(SessionStopReason.CAPTURE_STOPPED)).isEmpty()
        assertThat(s.onLanes(found = true, nowMs = 300)).isEmpty()
        assertThat(s.state).isEqualTo(MusicSessionState.READY)
    }

    @Test
    fun `a known system app taking the front warns once with a toast and leaving by hand does not`() {
        val byHand = paused(pkg = launcher)
        assertThat(byHand.warning).isNull()

        val s = playing()
        s.onForeground(false, breeno, 2_000)
        assertThat(s.onTick(2_500)).containsExactly(
            Pause, Warn(MusicWarning.PushedToBackground(breeno)), Toast(PlayToast.PUSHED_TO_BACKGROUND),
        ).inOrder()
        // Chơi tiếp rồi lại bị đẩy ra: không Toast lần hai trong cùng lần bắt đầu.
        tap(s, 9_000)
        s.onLanes(true, 9_000)
        s.onForeground(false, breeno, 12_000)
        assertThat(s.onTick(12_500)).containsExactly(Pause)
    }

    @Test
    fun `three cancelled gestures within 5 s warn once with a toast and keep counting`() {
        val s = playing()
        assertThat(s.onGestureCancelled(1_000)).isEmpty()
        assertThat(s.onGestureCancelled(7_000)).isEmpty() // lần đầu đã quá 5 giây
        assertThat(s.onGestureCancelled(8_000)).isEmpty()
        assertThat(s.onGestureCancelled(9_000)).containsExactly(
            Warn(MusicWarning.GesturesCancelled(4)), Toast(PlayToast.GESTURES_CANCELLED),
        ).inOrder()
        assertThat(s.onGestureCancelled(30_000)).containsExactly(Warn(MusicWarning.GesturesCancelled(5)))
    }

    @Test
    fun `being pushed to the background outranks cancelled gestures and only one toast is shown per start`() {
        val s = playing()
        repeat(3) { s.onGestureCancelled(1_000L + it) }
        assertThat(s.warning).isEqualTo(MusicWarning.GesturesCancelled(3))
        s.onForeground(false, breeno, 2_000)
        assertThat(s.onTick(2_500)).containsExactly(Pause, Warn(MusicWarning.PushedToBackground(breeno))).inOrder()
        tap(s, 9_000)
        s.onLanes(true, 9_000)
        assertThat(s.onGestureCancelled(10_000)).isEmpty()
        assertThat(s.warning).isEqualTo(MusicWarning.PushedToBackground(breeno))
    }

    @Test
    fun `a new start from ready clears the warning and allows a new toast`() {
        val s = playing()
        repeat(3) { s.onGestureCancelled(1_000L + it) }
        tap(s, 5_000) // dừng
        assertThat(tap(s, 7_000)).containsExactly(FindLanes(resume = false))
        s.onLanes(true, 7_000)
        assertThat(s.warning).isNull()
        repeat(2) { s.onGestureCancelled(8_000L + it) }
        assertThat(s.onGestureCancelled(8_100)).contains(Toast(PlayToast.GESTURES_CANCELLED))
    }

    @Test
    fun `cancelled gestures while paused are not counted`() {
        val s = paused()
        repeat(5) { assertThat(s.onGestureCancelled(3_000L + it)).isEmpty() }
        assertThat(s.warning).isNull()
    }
}
