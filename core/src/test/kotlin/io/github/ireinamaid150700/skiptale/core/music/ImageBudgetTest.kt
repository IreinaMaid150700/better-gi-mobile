package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Ngân sách nhỏ để dễ đếm: khung đầy đủ 10 đơn vị; cột cho 2 cửa sổ 15 giây, đợt 60 khung, khung thưa cách nhau ít nhất
 * 125 ms. Cửa sổ chạy ở 60 khung mỗi giây, đợt bắt đầu ở giây 7.
 */
class ImageBudgetTest {

    private val plan = ColumnPlan(windowsMs = listOf(15_000L, 15_000L), burstFrames = 60, sparseMinGapMs = 125)

    private fun budget(columnsLimit: Long) = ImageBudget(fullLimitBytes = 10, columnsLimitBytes = columnsLimit, plan = plan)

    /** Khung đã lưu: thời điểm trong cửa sổ và có thuộc đợt không. */
    private data class Saved(val offsetMs: Long, val burst: Boolean)

    /**
     * Đưa mọi khung của cửa sổ [window] cho [budget]; khung được nhận thì ghi xong ngay với cỡ [size]. Khung bị từ chối
     * vì hết chỗ được thêm vào [overBudget].
     */
    private fun runWindow(
        budget: ImageBudget,
        window: Int,
        overBudget: MutableList<Saved> = ArrayList(),
        size: (offsetMs: Long) -> Long,
    ): List<Saved> {
        val saved = ArrayList<Saved>()
        var burstLeft = 60
        var frame = 0
        while (true) {
            val offset = frame++ * 1_000L / 60
            if (offset >= 15_000) return saved
            val burst = offset >= 7_000 && burstLeft > 0
            if (burst) burstLeft--
            val offer = budget.offerColumns(window, offset, burst, firstGuess = size(offset))
            if (offer is ImageBudget.ColumnOffer.Take) {
                budget.settle(offer.reservation, size(offset))
                saved += Saved(offset, burst)
            }
            if (offer is ImageBudget.ColumnOffer.OverBudget) overBudget += Saved(offset, burst)
        }
    }

    private fun List<Saved>.sparse() = filter { !it.burst }.map { it.offsetMs }

    @Test fun `with a small budget the burst keeps all 60 frames and sparse frames cover the whole window`() {
        val saved = runWindow(budget(columnsLimit = 200), 0) { 1 }
        val sparse = saved.sparse()
        assertThat(saved.count { it.burst }).isEqualTo(60)
        assertThat(sparse.size).isIn(38..40)
        assertThat(sparse.first()).isEqualTo(0L)
        assertThat(sparse.last()).isAtLeast(14_000L)
        val firstHalf = sparse.count { it < 7_500 }
        assertThat(firstHalf - (sparse.size - firstHalf)).isIn(-3..3)
        // Khoảng cách đều khoảng 375 ms; chỉ khoảng có đợt (giây 7 tới 8) dài hơn.
        assertThat(sparse.zipWithNext { a, b -> b - a }.max()).isAtMost(1_500L)
    }

    @Test fun `files that grow larger make sparse frames sparser instead of cutting the end of the window`() {
        val budget = budget(columnsLimit = 600)
        val saved = runWindow(budget, 0) { if (it < 5_000) 1 else 3 }
        val sparse = saved.sparse()
        assertThat(saved.count { it.burst }).isEqualTo(60)
        assertThat(sparse.last()).isAtLeast(13_500L)
        val early = sparse.filter { it < 5_000 }.zipWithNext { a, b -> b - a }.average()
        val late = sparse.filter { it >= 8_000 }.zipWithNext { a, b -> b - a }.average()
        assertThat(late).isGreaterThan(early * 2)
        assertThat(budget.columnsWrittenByWindow()[0]).isAtMost(300L)
    }

    @Test fun `the place held for the burst follows the largest image written, not the average`() {
        // Trước đợt (giây 7) ảnh thưa lúc 1 lúc 3 đơn vị, trung bình khoảng 2; ảnh của đợt luôn 3. Giữ chỗ theo trung bình
        // (60 x 2) thì ảnh thưa lấy mất chỗ của đợt, đợt bị cắt; giữ theo ảnh lớn nhất (60 x 3) thì đợt đủ 60 khung.
        val budget = budget(columnsLimit = 400)
        val saved = runWindow(budget, 0) { offset -> if (offset >= 7_000 || (offset / 125) % 2 == 1L) 3 else 1 }
        assertThat(saved.count { it.burst }).isEqualTo(60)
    }

    @Test fun `the burst keeps its place when the window is too small for anything else`() {
        val saved = runWindow(budget(columnsLimit = 130), 0) { 1 }
        assertThat(saved.count { it.burst }).isEqualTo(60)
        assertThat(saved.sparse().size).isAtMost(5)
    }

    @Test fun `the first window cannot take the share of the second`() {
        val budget = budget(columnsLimit = 200)
        val first = runWindow(budget, 0) { 1 }
        assertThat(budget.offerColumns(0, 14_990, burst = true, firstGuess = 1)).isEqualTo(ImageBudget.ColumnOffer.OverBudget)
        val second = runWindow(budget, 1) { 1 }
        assertThat(second).isEqualTo(first)
        budget.columnsWrittenByWindow().forEach { assertThat(it).isAtMost(100L) }
    }

    @Test fun `sparse frames never come closer than the minimum gap when files are small`() {
        val sparse = runWindow(budget(columnsLimit = 100_000), 0) { 1 }.sparse()
        assertThat(sparse.zipWithNext { a, b -> b - a }.min()).isAtLeast(125L)
        // 14 giây ngoài đợt, mỗi 8 khung một khung (133 ms).
        assertThat(sparse.size).isIn(100..115)
    }

    @Test fun `burst and sparse frames written are counted for each window, and failed writes are not`() {
        val budget = budget(columnsLimit = 200)
        runWindow(budget, 0) { 1 }
        val failed = budget.offerColumns(1, 0, burst = false, firstGuess = 1) as ImageBudget.ColumnOffer.Take
        budget.settle(failed.reservation, 0)
        assertThat(budget.burstSavedByWindow()).containsExactly(60, 0).inOrder()
        assertThat(budget.sparseSavedByWindow()[0]).isIn(38..40)
        assertThat(budget.sparseSavedByWindow()[1]).isEqualTo(0)
        assertThat(budget.columnsWrittenByWindow()[1]).isEqualTo(0L)
    }

    @Test fun `the sparse minimum is met only when every window that ran has at least 30 sparse frames`() {
        val enough = budget(columnsLimit = 400)
        runWindow(enough, 0) { 1 }
        runWindow(enough, 1) { 1 }
        assertThat(enough.sparseSavedByWindow().min()).isAtLeast(30)
        assertThat(enough.sparseMinMet()).isTrue()

        // Mỗi cửa sổ 80: đợt lấy 60, phần còn lại chỉ đủ cho khoảng 20 khung thưa.
        val short = budget(columnsLimit = 160)
        runWindow(short, 0) { 1 }
        runWindow(short, 1) { 1 }
        assertThat(short.sparseSavedByWindow().max()).isLessThan(30)
        assertThat(short.sparseMinMet()).isFalse()
    }

    @Test fun `a window the song never reached does not fail the sparse minimum, and the windows that ran are counted`() {
        val shortSong = budget(columnsLimit = 400)
        assertThat(shortSong.windowsRun()).isEqualTo(0)
        assertThat(shortSong.sparseMinMet()).isFalse()

        runWindow(shortSong, 0) { 1 }
        assertThat(shortSong.windowsRun()).isEqualTo(1)
        assertThat(shortSong.sparseMinMet()).isTrue()
    }

    @Test fun `sparse frames after the plan used its last slot are not counted as over budget`() {
        for (limit in listOf(160L, 200L, 600L)) {
            val over = ArrayList<Saved>()
            runWindow(budget(columnsLimit = limit), 0, over) { 1 }
            assertThat(over).isEmpty()
        }
    }

    @Test fun `sparse frames due after the budget ran out early are counted once for each frame the plan would have saved`() {
        // Từ giây 10 ảnh lớn gấp 10 mà ước lượng (trung bình các ảnh đã ghi) tăng chậm: hết chỗ trước khi hết cửa sổ.
        val over = ArrayList<Saved>()
        val saved = runWindow(budget(columnsLimit = 200), 0, over) { if (it < 10_000) 1 else 10 }
        val lastSaved = saved.sparse().last()
        assertThat(lastSaved).isLessThan(14_000L)
        assertThat(over).isNotEmpty()
        assertThat(over.none { it.burst }).isTrue()
        assertThat(over.first().offsetMs).isGreaterThan(lastSaved)
        // Cách nhau theo nhịp lấy khung thưa lúc hết chỗ, không phải mọi khung sau đó.
        assertThat(over.map { it.offsetMs }.zipWithNext { a, b -> b - a }.min()).isAtLeast(125L)
        assertThat(over.size).isLessThan(((15_000 - lastSaved) / 125).toInt())
    }

    @Test fun `full frames keep their own budget when the columns are full`() {
        val budget = budget(columnsLimit = 200)
        runWindow(budget, 0) { 1 }
        runWindow(budget, 1) { 1 }
        assertThat(budget.reserveFull(firstGuess = 3)).isNotNull()
    }

    @Test fun `images still waiting to be written hold their place, so a long queue never goes over the budget`() {
        val budget = budget(columnsLimit = 40)
        val held = generateSequence { (budget.offerColumns(0, 7_000, burst = true, firstGuess = 3) as? ImageBudget.ColumnOffer.Take)?.reservation }
            .toList()
        assertThat(held).hasSize(6)
        assertThat(budget.usedBytes()).isEqualTo(18)
        held.forEach { budget.settle(it, 3) }
        assertThat(budget.writtenBytes()).isEqualTo(18)
    }

    @Test fun `the estimate follows the written images, and a failed write frees its place`() {
        val budget = budget(columnsLimit = 40)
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
        val budget = budget(columnsLimit = 40)
        val lanes = budget.reserveFull(firstGuess = 30, always = true)
        assertThat(lanes).isNotNull()
        budget.settle(lanes!!, 30)
        assertThat(budget.usedBytes()).isEqualTo(30)
        assertThat(budget.writtenBytes()).isEqualTo(30)
        assertThat(budget.reserveFull(firstGuess = 1)).isNull()
        val fresh = ImageBudget(fullLimitBytes = 40, columnsLimitBytes = 40, plan = plan)
        fresh.settle(fresh.reserveFull(firstGuess = 30, always = true)!!, 30)
        val r = fresh.reserveFull(firstGuess = 1)!!
        assertThat(fresh.usedBytes()).isEqualTo(31)
        fresh.settle(r, 1)
    }
}
