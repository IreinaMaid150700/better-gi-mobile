package io.github.ireinamaid150700.skiptale.touchtest

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Quyết định chặn nút Bắt đầu và quyết định bỏ kết quả khi chọn bài, hai hàm thuần mà TouchTestActivity dùng. */
class TouchTestStartBlockTest {
    @Test fun `accessibility on and autoskip idle does not block`() {
        assertThat(startBlockFor(accessibilityOn = true, autoSkipBusy = false)).isNull()
    }

    @Test fun `accessibility off blocks with the accessibility line`() {
        assertThat(startBlockFor(accessibilityOn = false, autoSkipBusy = false)).isEqualTo(StartBlock.ACCESSIBILITY)
    }

    @Test fun `autoskip busy with accessibility on blocks with the autoskip line`() {
        assertThat(startBlockFor(accessibilityOn = true, autoSkipBusy = true)).isEqualTo(StartBlock.AUTOSKIP)
    }

    @Test fun `accessibility off and autoskip busy together show the accessibility line`() {
        assertThat(startBlockFor(accessibilityOn = false, autoSkipBusy = true)).isEqualTo(StartBlock.ACCESSIBILITY)
    }

    @Test fun `choosing the selected mode again does not drop the result and choosing another one does`() {
        for (mode in TouchTestMode.entries) {
            assertThat(shouldDismissResult(mode, mode)).isFalse()
            for (other in TouchTestMode.entries.filter { it != mode }) assertThat(shouldDismissResult(mode, other)).isTrue()
        }
    }
}
