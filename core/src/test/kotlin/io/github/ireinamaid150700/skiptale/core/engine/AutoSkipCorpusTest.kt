package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.TruthJUnit.assume
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.corpus.Corpus
import io.github.ireinamaid150700.skiptale.core.corpus.CorpusSample
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.vision.DialogueDetector
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Đi trọn đường từ ảnh thật tới lần chạm: nhận diện, rồi engine quyết định theo cài đặt. */
@RunWith(Parameterized::class)
class AutoSkipCorpusTest(private val sample: CorpusSample) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun data(): List<Array<Any>> { OpenCvTestSupport.ensureLoaded(); return Corpus.all().map { arrayOf<Any>(it) } }
        private val detector by lazy { DialogueDetector() }
    }

    private val label = sample.label
    private val frame by lazy { sample.loadBgr() }
    private val scene by lazy { detector.detect(frame) }
    private fun step(settings: AutoSkipSettings) = AutoSkipEngine().step(scene, frame.cols(), frame.rows(), settings, 0)

    @Test fun `talk without options is advanced`() {
        assume().that(label.talk && label.bubbles == 0 && !label.exclamation).isTrue()
        val step = step(AutoSkipSettings())
        assertThat(step.status).isEqualTo(RunnerStatus.IN_TALK)
        assertThat(step.tap).isEqualTo(Tap(TapPoints.advance(frame.cols(), frame.rows()), TapReason.ADVANCE))
    }

    @Test fun `options are chosen by the setting`() {
        assume().that(label.bubbles > 0 && !label.exclamation && label.orange < 0).isTrue()
        val first = step(AutoSkipSettings(OptionStrategy.FIRST))
        assertThat(first.status).isEqualTo(RunnerStatus.IN_TALK)
        assertThat(first.tap).isEqualTo(Tap(scene.bubbles.first().box.center, TapReason.OPTION_FIRST))
        assertThat(step(AutoSkipSettings(OptionStrategy.LAST)).tap)
            .isEqualTo(Tap(scene.bubbles.last().box.center, TapReason.OPTION_LAST))

        val none = step(AutoSkipSettings(OptionStrategy.NONE))
        assertThat(none.status).isEqualTo(RunnerStatus.WAITING_USER_OPTION)
        assertThat(none.tap).isNull()
    }

    @Test fun `outside talk nothing is tapped`() {
        assume().that(!label.talk && !label.black).isTrue()
        assertThat(step(AutoSkipSettings())).isEqualTo(EngineStep(null, RunnerStatus.IDLE, AutoSkipEngine.IDLE_INTERVAL_MS))
    }
}
