package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.corpus.Corpus
import io.github.ireinamaid150700.skiptale.core.corpus.CorpusSample
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.vision.DialogueDetector
import io.github.ireinamaid150700.skiptale.core.vision.OrangeText
import io.github.ireinamaid150700.skiptale.core.vision.Rois
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class AdvancePointCorpusTest(private val sample: CorpusSample) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun data(): List<Array<Any>> { OpenCvTestSupport.ensureLoaded(); return Corpus.all().filter { it.label.talk }.map { arrayOf<Any>(it) } }
    }
    @Test fun `advance point avoids option rows and top buttons`() {
        val f = sample.loadBgr(); val p = TapPoints.advance(f.cols(), f.rows())
        assertThat(Rois.talkIndicator(f.cols(), f.rows()).contains(p)).isFalse()
        DialogueDetector().detect(f).bubbles.forEach { b ->
            val row = Box(b.box.x - 20, b.box.y - 10, b.box.w + OrangeText.STRIP_GAP + OrangeText.STRIP_WIDTH + 40, b.box.h + 20)
            assertThat(row.contains(p)).isFalse()
        }
    }
}
