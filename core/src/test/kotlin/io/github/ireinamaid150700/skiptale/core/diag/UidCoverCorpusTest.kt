package io.github.ireinamaid150700.skiptale.core.diag

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.corpus.Corpus
import io.github.ireinamaid150700.skiptale.core.corpus.CorpusSample
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipEngine
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.vision.DialogueDetector
import io.github.ireinamaid150700.skiptale.core.vision.Scene
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar

/**
 * Mảng che UID trên màn hình (`#50586B`) không làm đổi kết quả nhận diện: với mọi ảnh trong corpus, ảnh gốc và ảnh
 * đã tô vùng [UidMask.region] cho cùng hội thoại, cùng các bong bóng, cùng chấm than, cùng màn đen và cùng điểm
 * chạm của [AutoSkipEngine].
 *
 * Chỉ là bằng chứng phụ: corpus đã tô đen sẵn vùng này (xem [UidMask.apply]), nên ảnh gốc ở đây không còn UID.
 * Bằng chứng chính là thử tự động tua trên điện thoại khi mảng che đang hiện.
 */
@RunWith(Parameterized::class)
class UidCoverCorpusTest(private val sample: CorpusSample) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun data(): List<Array<Any>> { OpenCvTestSupport.ensureLoaded(); return Corpus.all().map { arrayOf<Any>(it) } }
        private val detector by lazy { DialogueDetector() }
        private const val NOW_MS = 10_000L
    }

    @Test fun `cover over uid region changes nothing`() {
        val original = sample.loadBgr()
        val covered = original.clone()
        try {
            cover(covered)
            val before = detector.detect(original)
            val after = detector.detect(covered)
            assertThat(after.talk).isEqualTo(before.talk)
            assertThat(after.bubbles.map { it.box }).isEqualTo(before.bubbles.map { it.box })
            assertThat(after.exclamation).isEqualTo(before.exclamation)
            assertThat(after.isClickableBlack).isEqualTo(before.isClickableBlack)
            assertThat(tapOf(after, covered)).isEqualTo(tapOf(before, original))
        } finally {
            original.release()
            covered.release()
        }
    }

    private fun tapOf(scene: Scene, frame: Mat) =
        AutoSkipEngine().step(scene, frame.cols(), frame.rows(), AutoSkipSettings(), NOW_MS).tap

    /** Tô vùng UID bằng màu mảng che; OpenCV lưu BGR nên đảo thứ tự kênh của RGB. */
    private fun cover(frameBgr: Mat) {
        val r = UidMask.region(frameBgr.cols(), frameBgr.rows())
        val rgb = UidMask.SCREEN_COVER_RGB
        val roi = frameBgr.submat(Rect(r.x, r.y, r.w, r.h))
        try {
            roi.setTo(Scalar((rgb and 0xFF).toDouble(), ((rgb shr 8) and 0xFF).toDouble(), ((rgb shr 16) and 0xFF).toDouble()))
        } finally {
            roi.release()
        }
    }
}
