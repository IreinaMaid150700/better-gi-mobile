package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TouchPatternSummaryTest {
    private fun tap(lane: Int, at: Long) = NoteSpan(lane, at, at)

    @Test
    fun `12 taps 100 ms apart make runs of one press each`() {
        // Mỗi nốt giữ 50 ms rồi nhả (lúc t+50), nốt kế ở t+100 nên lúc nhấn chưa có ngón nào giữ: 12 lượt, mỗi lượt 1.
        val p = touchPattern(List(12) { tap(it % 6, it * 100L) })
        assertThat(p.notes).isEqualTo(12)
        assertThat(p.maxNewPressesInRun).isEqualTo(1)
    }

    @Test
    fun `a 3 second hold with 12 taps on other lanes makes one run of 13 presses`() {
        // Nốt giữ làn 0 từ 0 đến 3000 luôn có 1 ngón giữ; 12 nốt chạm làn 1..5 ở 100..1200 nằm trọn trong đó.
        // Cả 13 lần nhấn cùng một lượt.
        val notes = listOf(NoteSpan(0, 0, 3000)) + List(12) { tap(1 + it % 5, 100L * (it + 1)) }
        val p = touchPattern(notes)
        assertThat(p.maxNewPressesInRun).isEqualTo(13)
        assertThat(p.holdNotes).isEqualTo(1)
        assertThat(p.holdMinMs).isEqualTo(3000)
        assertThat(p.holdP50Ms).isEqualTo(3000)
        assertThat(p.holdMaxMs).isEqualTo(3000)
    }

    @Test
    fun `a three lane chord counts as one chord`() {
        // 3 nốt ở 3 làn cùng mốc 1000: một nhóm có 3 làn. Nốt lẻ ở 2000 là nhóm 1 làn, không tính.
        val p = touchPattern(listOf(tap(0, 1000), tap(2, 1000), tap(4, 1005), tap(1, 2000)))
        assertThat(p.threeLaneChords).isEqualTo(1)
    }

    @Test
    fun `three notes 120 ms apart count as three downs in the window but not as three held`() {
        // Nhấn ở 0, 120, 240: 240 - 0 < 300 nên đếm 1. Với giữ 50 ms, lúc nhấn lần 3 hai nốt trước đã nhả: chỉ 1 ngón giữ.
        val p = touchPattern(listOf(tap(0, 0), tap(1, 120), tap(2, 240)))
        assertThat(p.threeDownsWithinWindow).isEqualTo(1)
        assertThat(p.threeHeldWithinWindow).isEqualTo(0)
        assertThat(p.threeLaneChords).isEqualTo(0)
    }

    @Test
    fun `a hold with two close taps counts as three held`() {
        // Nốt giữ 0..1000 làn 0, chạm làn 1 ở 100 (nhả 150) và làn 2 ở 130: sau lần nhấn thứ 3 có 3 ngón.
        val p = touchPattern(listOf(NoteSpan(0, 0, 1000), tap(1, 100), tap(2, 130)))
        assertThat(p.threeDownsWithinWindow).isEqualTo(1)
        assertThat(p.threeHeldWithinWindow).isEqualTo(1)
    }

    @Test
    fun `release goes before press at the same time and a new note on a held lane cuts the old one`() {
        // Nốt giữ làn 0 từ 0 đến 100; nốt chạm làn 1 ở đúng 100: nhả trước nhấn nên lúc đó chỉ 1 ngón, 2 lượt riêng.
        val a = touchPattern(listOf(NoteSpan(0, 0, 100), tap(1, 100)))
        assertThat(a.maxNewPressesInRun).isEqualTo(1)
        // Nốt giữ làn 0 từ 0 đến 1000, nốt mới cùng làn ở 200: nốt giữ nhả ở 200 (số ngón về 0) rồi nhấn lại → 2 lượt, mỗi lượt 1 lần nhấn.
        val b = touchPattern(listOf(NoteSpan(0, 0, 1000), tap(0, 200)))
        assertThat(b.maxNewPressesInRun).isEqualTo(1)
    }

    @Test
    fun `two notes on the same lane and start count as one press as long as the longer one`() {
        // Hai nốt làn 0 cùng mốc 0: một lần nhấn, nhả ở 500 (nốt dài hơn). Không có số ngón giữ âm; 1 lượt, 1 lần nhấn.
        val p = touchPattern(listOf(tap(0, 0), NoteSpan(0, 0, 500)))
        assertThat(p.notes).isEqualTo(2)
        assertThat(p.maxNewPressesInRun).isEqualTo(1)
        assertThat(p.holdNotes).isEqualTo(1)
        assertThat(p.holdMaxMs).isEqualTo(500)
        // Thêm một nốt chạm làn 1 ở 100 và làn 2 ở 130: lúc đó chỉ có 3 ngón khi nốt trùng không bị tính 2 lần giữ.
        val q = touchPattern(listOf(tap(0, 0), NoteSpan(0, 0, 500), tap(1, 100), tap(2, 130)))
        assertThat(q.maxNewPressesInRun).isEqualTo(3)
        assertThat(q.threeHeldWithinWindow).isEqualTo(1)
    }

    @Test
    fun `an empty list gives zero counts and null hold lengths`() {
        val p = touchPattern(emptyList())
        assertThat(p).isEqualTo(TouchPattern(0, 0, 0, 0, 0, 0, null, null, null))
    }
}
