package io.github.ireinamaid150700.skiptale.core.corpus

import com.google.common.truth.Truth.assertThat
import org.junit.Ignore
import org.junit.Test

class CorpusCoverageTest {
    private val all = Corpus.all()

    @Test fun `corpus is not empty and every label parses`() {
        assertThat(all).isNotEmpty()
        all.forEach { assertThat(it.label.bubbles).isAtLeast(0) }
    }

    @Test fun `corpus stays small`() { assertThat(all.size).isAtMost(40) }

    @Ignore("Ruling Task 9: chỉ máy người dùng trước, bỏ ràng buộc hai frameWidth")
    @Test fun `corpus spans at least two frame widths`() {
        assertThat(all.mapNotNull { it.meta?.frameWidth }.toSet().size).isAtLeast(2)
    }

    @Ignore("Ruling Task 9: chưa có ảnh chữ cam và màn đen trên máy người dùng")
    @Test fun `corpus covers every required scene`() {
        assertThat(all.count { it.label.talk && it.label.bubbles == 0 && !it.label.exclamation }).isAtLeast(4)
        assertThat(all.count { it.label.talk && it.label.bubbles > 0 }).isAtLeast(4)
        assertThat(all.count { it.label.orange >= 0 }).isAtLeast(1)
        assertThat(all.count { !it.label.talk && !it.label.black }).isAtLeast(4)
        assertThat(all.count { it.label.black }).isAtLeast(1)
    }
}
