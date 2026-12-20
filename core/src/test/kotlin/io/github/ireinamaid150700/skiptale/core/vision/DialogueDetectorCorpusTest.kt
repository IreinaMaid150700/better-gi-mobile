package io.github.ireinamaid150700.skiptale.core.vision

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.corpus.Corpus
import io.github.ireinamaid150700.skiptale.core.corpus.CorpusSample
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class DialogueDetectorCorpusTest(private val sample: CorpusSample) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun data(): List<Array<Any>> { OpenCvTestSupport.ensureLoaded(); return Corpus.all().map { arrayOf<Any>(it) } }
        private val detector by lazy { DialogueDetector() }
    }

    private val scene by lazy { detector.detect(sample.loadBgr()) }

    @Test fun talk() { assertThat(scene.talk).isEqualTo(sample.label.talk) }
    @Test fun bubbles() { assertThat(scene.bubbles.size).isEqualTo(sample.label.bubbles) }
    @Test fun exclamation() { assertThat(scene.exclamation != null).isEqualTo(sample.label.exclamation) }
    @Test fun orange() { assertThat(scene.bubbles.indexOfFirst { it.orange }).isEqualTo(sample.label.orange) }
    @Test fun black() { assertThat(scene.isClickableBlack).isEqualTo(sample.label.black) }
}
