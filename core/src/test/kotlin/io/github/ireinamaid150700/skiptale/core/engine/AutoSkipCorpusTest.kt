package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.corpus.Corpus
import io.github.ireinamaid150700.skiptale.core.corpus.CorpusLabel
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.vision.DialogueDetector
import io.github.ireinamaid150700.skiptale.core.vision.Scene
import org.junit.Before
import org.junit.Test

/** Đi trọn đường từ ảnh thật tới lần chạm: nhận diện, rồi engine quyết định theo cài đặt. */
class AutoSkipCorpusTest {
    private class Case(val id: String, val scene: Scene, val w: Int, val h: Int) {
        fun step(settings: AutoSkipSettings = AutoSkipSettings()) = AutoSkipEngine().step(scene, w, h, settings, 0)
    }

    private fun cases(filter: (CorpusLabel) -> Boolean): List<Case> {
        val detector = DialogueDetector()
        return Corpus.all().filter { filter(it.label) }.map {
            val frame = it.loadBgr()
            try {
                Case(it.id, detector.detect(frame), frame.cols(), frame.rows())
            } finally {
                frame.release()
            }
        }.also { assertThat(it).isNotEmpty() }
    }

    @Before fun cv() = OpenCvTestSupport.ensureLoaded()

    @Test fun `talk without options is advanced`() {
        cases { it.talk && it.bubbles == 0 && !it.exclamation }.forEach { c ->
            assertWithMessage(c.id).that(c.step()).isEqualTo(
                EngineStep(Tap(TapPoints.advance(c.w, c.h), TapReason.ADVANCE), RunnerStatus.IN_TALK, AutoSkipEngine.FAST_INTERVAL_MS),
            )
        }
    }

    @Test fun `options are chosen by the setting`() {
        cases { it.bubbles > 0 && !it.exclamation && it.orange < 0 }.forEach { c ->
            val none = c.step(AutoSkipSettings(OptionStrategy.NONE))
            assertWithMessage(c.id).that(none.status).isEqualTo(RunnerStatus.WAITING_USER_OPTION)
            assertWithMessage(c.id).that(none.tap).isNull()
            assertWithMessage(c.id).that(c.step(AutoSkipSettings(OptionStrategy.FIRST)).tap)
                .isEqualTo(Tap(c.scene.bubbles.first().box.center, TapReason.OPTION_FIRST))
            assertWithMessage(c.id).that(c.step(AutoSkipSettings(OptionStrategy.LAST)).tap)
                .isEqualTo(Tap(c.scene.bubbles.last().box.center, TapReason.OPTION_LAST))
        }
    }

    @Test fun `outside talk nothing is tapped`() {
        cases { !it.talk && !it.black }.forEach { c ->
            assertWithMessage(c.id).that(c.step())
                .isEqualTo(EngineStep(null, RunnerStatus.IDLE, AutoSkipEngine.PICKUP_SCAN_INTERVAL_MS))
            assertWithMessage(c.id).that(c.step(AutoSkipSettings(autoPickup = false)))
                .isEqualTo(EngineStep(null, RunnerStatus.IDLE, AutoSkipEngine.IDLE_INTERVAL_MS))
        }
    }
}
