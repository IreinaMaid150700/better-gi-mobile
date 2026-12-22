package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Ngân sách nhỏ để dễ đếm: khung đầy đủ 10 đơn vị, cột 40 đơn vị cho 2 cửa sổ (mỗi cửa sổ 20). */
class ImageBudgetTest {

    private val budget = ImageBudget(fullLimitBytes = 10, columnsLimitBytes = 40, windows = 2)

    /** Giữ chỗ rồi ghi xong ngay, mỗi ảnh [size] đơn vị, tới khi bị từ chối. Trả số ảnh được nhận. */
    private fun fillColumns(window: Int, burst: Boolean, size: Long): Int {
        var n = 0
        while (true) {
            val r = budget.reserveColumns(window, burst, firstGuess = size) ?: return n
            budget.settle(r, size)
            n++
        }
    }

    @Test fun `full frames keep their own budget when the columns are full`() {
        fillColumns(0, burst = true, size = 4)
        fillColumns(1, burst = true, size = 4)
        assertThat(budget.reserveColumns(1, burst = true, firstGuess = 4)).isNull()
        val r = budget.reserveFull(firstGuess = 3)
        assertThat(r).isNotNull()
    }

    @Test fun `columns of the first window cannot take the share of the second`() {
        assertThat(fillColumns(0, burst = true, size = 4)).isEqualTo(5)
        assertThat(fillColumns(1, burst = true, size = 4)).isEqualTo(5)
    }

    @Test fun `before the burst, sparse frames use at most half the window, and the burst gets the rest`() {
        assertThat(fillColumns(0, burst = false, size = 2)).isEqualTo(5)
        assertThat(fillColumns(0, burst = true, size = 2)).isEqualTo(5)
    }

    @Test fun `after the burst has started, sparse frames may use what is left of the window`() {
        budget.settle(budget.reserveColumns(0, burst = true, firstGuess = 2)!!, 2)
        assertThat(fillColumns(0, burst = false, size = 2)).isEqualTo(9)
    }

    @Test fun `images still waiting to be written hold their place, so a long queue never goes over the budget`() {
        val held = generateSequence { budget.reserveColumns(0, burst = true, firstGuess = 3) }.toList()
        assertThat(held).hasSize(6)
        assertThat(budget.usedBytes()).isEqualTo(18)
        held.forEach { budget.settle(it, 3) }
        assertThat(budget.writtenBytes()).isEqualTo(18)
    }

    @Test fun `the estimate follows the written images, and a failed write frees its place`() {
        val first = budget.reserveFull(firstGuess = 8)!!
        assertThat(budget.reserveFull(firstGuess = 8)).isNull()
        budget.settle(first, 0)
        assertThat(budget.usedBytes()).isEqualTo(0)
        budget.settle(budget.reserveFull(firstGuess = 8)!!, 2)
        // Ước lượng giờ là 2 (trung bình ảnh đã ghi), không còn là 8.
        val more = generateSequence { budget.reserveFull(firstGuess = 8) }.toList()
        assertThat(more).hasSize(4)
    }

    @Test fun `the frame saved when the lanes are found is always written, counted, and not used for the estimate`() {
        val lanes = budget.reserveFull(firstGuess = 30, always = true)
        assertThat(lanes).isNotNull()
        budget.settle(lanes!!, 30)
        assertThat(budget.usedBytes()).isEqualTo(30)
        assertThat(budget.writtenBytes()).isEqualTo(30)
        assertThat(budget.reserveFull(firstGuess = 1)).isNull()
        val fresh = ImageBudget(fullLimitBytes = 40, columnsLimitBytes = 40, windows = 2)
        fresh.settle(fresh.reserveFull(firstGuess = 30, always = true)!!, 30)
        val r = fresh.reserveFull(firstGuess = 1)!!
        assertThat(fresh.usedBytes()).isEqualTo(31)
        fresh.settle(r, 1)
    }
}
