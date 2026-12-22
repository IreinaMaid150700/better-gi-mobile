package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import io.github.ireinamaid150700.skiptale.core.vision.OptionBubble
import io.github.ireinamaid150700.skiptale.core.vision.Scene
import org.junit.Test

class AutoSkipEngineTest {
    private val W = 2400; private val H = 1080; private val ADV = FramePoint(720, 950)
    private fun bubble(y: Int, orange: Boolean = false) = OptionBubble(Box(1500, y, 40, 40), orange)
    private fun talk(vararg b: OptionBubble, excl: Box? = null) = Scene(true, Box(10, 10, 50, 50), b.toList(), excl, 0.0)
    private fun black(r: Double) = Scene(false, null, emptyList(), null, r)
    private val e = AutoSkipEngine()
    private fun step(s: Scene, t: Long, set: AutoSkipSettings = AutoSkipSettings()) = e.step(s, W, H, set, t)

    @Test fun `idle scene does nothing slowly`() {
        assertThat(step(Scene.EMPTY, 0, AutoSkipSettings(autoPickup = false)))
            .isEqualTo(EngineStep(null, RunnerStatus.IDLE, 500))
        assertThat(step(Scene.EMPTY, 0, AutoSkipSettings(autoPickup = true)))
            .isEqualTo(EngineStep(null, RunnerStatus.IDLE, AutoSkipEngine.PICKUP_SCAN_INTERVAL_MS))
    }
    @Test fun `talk without options taps advance point`() {
        assertThat(step(talk(), 0)).isEqualTo(EngineStep(Tap(ADV, TapReason.ADVANCE), RunnerStatus.IN_TALK, 100))
    }
    @Test fun `advance taps are at least 200ms apart`() {
        assertThat(step(talk(), 0).tap).isNotNull(); assertThat(step(talk(), 100).tap).isNull()
        assertThat(step(talk(), 200).tap).isNotNull()
    }
    @Test fun `quick skip off never taps advance`() {
        assertThat(step(talk(), 0, AutoSkipSettings(quickSkip = false)).tap).isNull()
    }
    @Test fun `exclamation wins over orange and strategy`() {
        val s = talk(bubble(300, orange = true), excl = Box(1500, 500, 40, 40))
        assertThat(step(s, 0).tap).isEqualTo(Tap(FramePoint(1520, 520), TapReason.EXCLAMATION))
    }
    @Test fun `orange wins over strategy`() {
        val s = talk(bubble(300), bubble(400, orange = true), bubble(500))
        assertThat(step(s, 0, AutoSkipSettings(OptionStrategy.LAST)).tap).isEqualTo(Tap(FramePoint(1520, 420), TapReason.ORANGE))
    }
    @Test fun `first strategy taps topmost bubble`() {
        assertThat(step(talk(bubble(300), bubble(400)), 0).tap).isEqualTo(Tap(FramePoint(1520, 320), TapReason.OPTION_FIRST))
    }
    @Test fun `last strategy taps lowest bubble`() {
        assertThat(step(talk(bubble(300), bubble(400)), 0, AutoSkipSettings(OptionStrategy.LAST)).tap)
            .isEqualTo(Tap(FramePoint(1520, 420), TapReason.OPTION_LAST))
    }
    @Test fun `none strategy never taps while options are shown`() {
        val s = talk(bubble(300, orange = true), excl = Box(1500, 500, 40, 40))
        val r = step(s, 0, AutoSkipSettings(OptionStrategy.NONE))
        assertThat(r.tap).isNull(); assertThat(r.status).isEqualTo(RunnerStatus.WAITING_USER_OPTION)
    }
    @Test fun `delay waits until options were visible long enough`() {
        val set = AutoSkipSettings(delayBeforeChooseMs = 500)
        assertThat(step(talk(bubble(300)), 0, set).tap).isNull()
        assertThat(step(talk(bubble(300)), 400, set).tap).isNull()
        assertThat(step(talk(bubble(300)), 500, set).tap?.reason).isEqualTo(TapReason.OPTION_FIRST)
    }
    @Test fun `delay restarts when options disappear`() {
        val set = AutoSkipSettings(delayBeforeChooseMs = 500)
        step(talk(bubble(300)), 0, set); step(talk(), 300, set)
        assertThat(step(talk(bubble(300)), 400, set).tap).isNull()
        assertThat(step(talk(bubble(300)), 800, set).tap).isNull()
        assertThat(step(talk(bubble(300)), 900, set).tap?.reason).isEqualTo(TapReason.OPTION_FIRST)
    }
    @Test fun `option taps have 800ms cooldown`() {
        assertThat(step(talk(bubble(300)), 0).tap).isNotNull()
        assertThat(step(talk(bubble(300)), 500).tap).isNull()
        assertThat(step(talk(bubble(300)), 800).tap).isNotNull()
    }
    @Test fun `black screen taps advance point with 1200ms cooldown`() {
        assertThat(step(black(0.7), 0).tap).isEqualTo(Tap(ADV, TapReason.BLACK_SCREEN))
        assertThat(step(black(0.7), 1000).tap).isNull()
        assertThat(step(black(0.7), 1200).tap).isNotNull()
    }
    @Test fun `fully black screen is not tapped`() { assertThat(step(black(1.0), 0).tap).isNull() }
    @Test fun `black ratio is ignored during talk`() {
        val s = Scene(true, Box(10, 10, 50, 50), emptyList(), null, 0.7)
        assertThat(step(s, 0).tap?.reason).isEqualTo(TapReason.ADVANCE)
    }
    @Test fun `interval stays fast for 10s after last talk`() {
        step(talk(), 0)
        assertThat(step(Scene.EMPTY, 9_000, AutoSkipSettings(autoPickup = false)).nextIntervalMs).isEqualTo(100)
        assertThat(step(Scene.EMPTY, 10_001, AutoSkipSettings(autoPickup = false)).nextIntervalMs).isEqualTo(500)
        assertThat(step(Scene.EMPTY, 10_001, AutoSkipSettings(autoPickup = true)).nextIntervalMs)
            .isEqualTo(AutoSkipEngine.PICKUP_SCAN_INTERVAL_MS)
    }
    @Test fun `reset clears timers`() {
        step(talk(), 0); e.reset(); assertThat(step(talk(), 50).tap).isNotNull()
    }
    @Test fun `single pickup requires 2 frames then taps directly and backs off if unchanged`() {
        val box = Box(1400, 508, 400, 52)
        val pickupScene = Scene(false, null, emptyList(), null, 0.0, listOf(box))
        // Khung đầu mới thấy -> chưa chạm ngay để chống nhiễu 1 khung khi xoay camera.
        assertThat(step(pickupScene, 0).tap).isNull()
        val confirmed = step(pickupScene, 60)
        assertThat(confirmed.tap?.reason).isEqualTo(TapReason.PICKUP)
        assertThat(confirmed.tap?.point).isEqualTo(box.center)
        assertThat(confirmed.nextIntervalMs).isEqualTo(AutoSkipEngine.PICKUP_ACTIVE_INTERVAL_MS)
        // Cùng 1 vật chưa biến mất -> giãn 2500 ms để không ngắt tay di chuyển/xoay camera.
        assertThat(step(pickupScene, 1_000).tap).isNull()
        assertThat(step(pickupScene, 2_560).tap?.reason).isEqualTo(TapReason.PICKUP)
    }
    @Test fun `multiple pickups tap each item quickly as list shrinks`() {
        val b1 = Box(1400, 450, 400, 52)
        val b2 = Box(1400, 510, 400, 52)
        val multi = Scene(false, null, emptyList(), null, 0.0, listOf(b1, b2))
        val single = Scene(false, null, emptyList(), null, 0.0, listOf(b2))
        assertThat(step(multi, 0).tap).isNull()
        assertThat(step(multi, 60).tap?.point).isEqualTo(b1.center)
        // Món 1 biến mất (còn 1 món) -> chạm ngay món 2 sau 200 ms.
        assertThat(step(single, 260).tap?.point).isEqualTo(b2.center)
    }
    @Test fun `pickup disabled or black screen takes precedence`() {
        val pickupScene = Scene(false, null, emptyList(), null, 0.0, listOf(Box(1400, 508, 400, 52)))
        assertThat(step(pickupScene, 0, AutoSkipSettings(autoPickup = false)).tap).isNull()
        val blackWithPickup = Scene(false, null, emptyList(), null, 0.9, listOf(Box(1400, 508, 400, 52)))
        assertThat(step(blackWithPickup, 0).tap?.reason).isEqualTo(TapReason.BLACK_SCREEN)
    }
}
