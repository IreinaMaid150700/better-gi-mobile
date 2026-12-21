package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import io.github.ireinamaid150700.skiptale.core.vision.OptionBubble
import io.github.ireinamaid150700.skiptale.core.vision.Scene
import org.junit.Test
import kotlin.random.Random

class AutoSkipRandomTest {
    private val W = 2400; private val H = 1080; private val ADV = FramePoint(720, 950)
    private val RANDOM = AutoSkipSettings(OptionStrategy.RANDOM)
    private fun bubble(y: Int, orange: Boolean = false) = OptionBubble(Box(1500, y, 40, 40), orange)
    private fun talk(vararg b: OptionBubble, excl: Box? = null) = Scene(true, Box(10, 10, 50, 50), b.toList(), excl, 0.0)
    private val three = talk(bubble(300), bubble(400), bubble(500))
    private val centers = listOf(FramePoint(1520, 320), FramePoint(1520, 420), FramePoint(1520, 520))

    @Test fun `random picks the bubble chosen by the seeded generator`() {
        for (seed in 0..19) {
            val expected = centers[Random(seed).nextInt(3)]
            val tap = AutoSkipEngine(Random(seed)).step(three, W, H, RANDOM, 0).tap
            assertThat(tap).isEqualTo(Tap(expected, TapReason.OPTION_RANDOM))
        }
    }

    @Test fun `random always taps one of the bubbles and reaches every bubble`() {
        val seen = (0..99).map { seed -> AutoSkipEngine(Random(seed)).step(three, W, H, RANDOM, 0).tap!! }
        assertThat(seen.map { it.reason }.toSet()).containsExactly(TapReason.OPTION_RANDOM)
        assertThat(seen.map { it.point }.toSet()).containsExactlyElementsIn(centers)
    }

    @Test fun `random with one bubble taps it`() {
        val tap = AutoSkipEngine(Random(3)).step(talk(bubble(300)), W, H, RANDOM, 0).tap
        assertThat(tap).isEqualTo(Tap(FramePoint(1520, 320), TapReason.OPTION_RANDOM))
    }

    @Test fun `random keeps the status and interval of other strategies`() {
        val r = AutoSkipEngine(Random(1)).step(three, W, H, RANDOM, 0)
        assertThat(r.status).isEqualTo(RunnerStatus.IN_TALK)
        assertThat(r.nextIntervalMs).isEqualTo(AutoSkipEngine.FAST_INTERVAL_MS)
    }

    @Test fun `exclamation wins over random`() {
        val s = talk(bubble(300), bubble(400, orange = true), excl = Box(1500, 600, 40, 40))
        for (seed in 0..9) {
            assertThat(AutoSkipEngine(Random(seed)).step(s, W, H, RANDOM, 0).tap)
                .isEqualTo(Tap(FramePoint(1520, 620), TapReason.EXCLAMATION))
        }
    }

    @Test fun `orange wins over random`() {
        val s = talk(bubble(300), bubble(400, orange = true), bubble(500))
        for (seed in 0..9) {
            assertThat(AutoSkipEngine(Random(seed)).step(s, W, H, RANDOM, 0).tap)
                .isEqualTo(Tap(FramePoint(1520, 420), TapReason.ORANGE))
        }
    }

    @Test fun `none never taps options or advance even with a random generator`() {
        val e = AutoSkipEngine(Random(5))
        val none = AutoSkipSettings(OptionStrategy.NONE, quickSkip = true)
        for (t in listOf(0L, 100L, 900L, 5_000L)) {
            val r = e.step(three, W, H, none, t)
            assertThat(r.tap).isNull()
            assertThat(r.status).isEqualTo(RunnerStatus.WAITING_USER_OPTION)
        }
        val marked = talk(bubble(300, orange = true), excl = Box(1500, 600, 40, 40))
        assertThat(e.step(marked, W, H, none, 6_000).tap).isNull()
        assertThat(e.step(talk(), W, H, none, 6_100).tap).isEqualTo(Tap(ADV, TapReason.ADVANCE))
    }

    @Test fun `random waits for the delay like first`() {
        val set = AutoSkipSettings(OptionStrategy.RANDOM, delayBeforeChooseMs = 500)
        val e = AutoSkipEngine(Random(2))
        assertThat(e.step(three, W, H, set, 0).tap).isNull()
        assertThat(e.step(three, W, H, set, 400).tap).isNull()
        assertThat(e.step(three, W, H, set, 500).tap?.reason).isEqualTo(TapReason.OPTION_RANDOM)
    }

    @Test fun `random delay restarts when options disappear like first`() {
        val set = AutoSkipSettings(OptionStrategy.RANDOM, delayBeforeChooseMs = 500)
        val e = AutoSkipEngine(Random(2))
        e.step(three, W, H, set, 0); e.step(talk(), W, H, set, 300)
        assertThat(e.step(three, W, H, set, 400).tap).isNull()
        assertThat(e.step(three, W, H, set, 800).tap).isNull()
        assertThat(e.step(three, W, H, set, 900).tap?.reason).isEqualTo(TapReason.OPTION_RANDOM)
    }

    @Test fun `random option taps have the same 800ms cooldown as first`() {
        val e = AutoSkipEngine(Random(4))
        assertThat(e.step(three, W, H, RANDOM, 0).tap).isNotNull()
        assertThat(e.step(three, W, H, RANDOM, 500).tap).isNull()
        assertThat(e.step(three, W, H, RANDOM, 799).tap).isNull()
        assertThat(e.step(three, W, H, RANDOM, 800).tap?.reason).isEqualTo(TapReason.OPTION_RANDOM)
    }

    @Test fun `random and first produce taps at the same times`() {
        val random = AutoSkipEngine(Random(9)); val first = AutoSkipEngine()
        val r = AutoSkipSettings(OptionStrategy.RANDOM, delayBeforeChooseMs = 300)
        val f = AutoSkipSettings(OptionStrategy.FIRST, delayBeforeChooseMs = 300)
        val scenes = listOf(three, three, talk(), three, three, three, three, three, three, three)
        scenes.forEachIndexed { i, s ->
            val t = i * 200L
            assertThat(random.step(s, W, H, r, t).tap != null).isEqualTo(first.step(s, W, H, f, t).tap != null)
        }
    }
}
