package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.MAX_LANES
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import org.junit.Test

/** Một lần nhấn của Bài 3 cùng lần nhả của nó. */
private data class Note(val lane: Int, val at: Long, val releaseAt: Long, val kind: PressKind) {
    val holdMs get() = releaseAt - at
}

class GameScenarioTest {
    private val changes = generateGameChanges()

    private fun notesOf(list: List<LaneChange>): List<Note> {
        val open = HashMap<Int, LaneChange>()
        val out = ArrayList<Note>()
        for (c in list) {
            if (c.down) {
                assertThat(open).doesNotContainKey(c.lane)
                open[c.lane] = c
            } else {
                val p = checkNotNull(open.remove(c.lane)) { "release without press on lane ${c.lane}" }
                out += Note(c.lane, p.atMs, c.atMs, p.kind)
            }
        }
        assertThat(open).isEmpty()
        return out.sortedWith(compareBy({ it.at }, { it.lane }))
    }

    private val notes = notesOf(changes)
    private val shorts = notes.filter { it.kind == PressKind.SHORT }
    private val holds = notes.filter { it.kind == PressKind.HOLD }

    @Test fun `same seed gives the same changes and another seed differs`() {
        assertThat(generateGameChanges(7)).isEqualTo(generateGameChanges(7))
        assertThat(generateGameChanges(7)).isNotEqualTo(generateGameChanges(8))
        assertThat(generateGameChanges()).isEqualTo(generateGameChanges(GAME_DEFAULT_SEED))
    }

    @Test fun `changes are sorted by time, release before press, then lane`() {
        assertThat(changes).isEqualTo(changes.sortedWith(compareBy({ it.atMs }, { it.down }, { it.lane })))
        assertThat(changes.all { it.lane in 0 until MAX_LANES }).isTrue()
    }

    @Test fun `run fits the duration, starts near 500 ms and releases every lane before the margin`() {
        assertThat(changes.first().atMs).isEqualTo(500L)
        assertThat(changes.filter { !it.down }.maxOf { it.atMs }).isLessThan(GAME_DURATION_MS - 500)
        assertThat(changes.filter { !it.down }.maxOf { it.atMs }).isGreaterThan(GAME_DURATION_MS - 20_000)
    }

    @Test fun `short notes hold exactly 50 ms and are tagged short, holds last 1 to 5 s and are tagged hold`() {
        assertThat(shorts).isNotEmpty()
        assertThat(holds).isNotEmpty()
        assertThat(shorts.map { it.holdMs }.toSet()).containsExactly(GAME_SHORT_HOLD_MS)
        assertThat(holds.all { it.holdMs in 1_000L..5_000L }).isTrue()
        assertThat(changes.filter { !it.down }.all { it.kind == PressKind.HOLD }).isTrue()
    }

    @Test fun `a lane is retriggered at least 40 ms after its release`() {
        val byLane = notes.groupBy { it.lane }
        for ((_, list) in byLane) {
            list.zipWithNext { a, b -> assertThat(b.at - a.releaseAt).isAtLeast(40L) }
        }
    }

    @Test fun `no one second window has more than 32 changes, density is 4 to 7 presses per second`() {
        assertThat(densestWindow(changes)).isAtMost(MAX_CHANGES_PER_SECOND)
        val perSecond = notes.size / (GAME_DURATION_MS / 1000.0)
        assertThat(perSecond).isAtLeast(4.0)
        assertThat(perSecond).isAtMost(7.0)
    }

    @Test fun `every press is matched with one later release, for other seeds too`() {
        for (seed in listOf(1L, 2L)) {
            val c = generateGameChanges(seed)
            assertThat(notesOf(c)).hasSize(c.count { it.down })
            assertThat(densestWindow(c)).isAtMost(MAX_CHANGES_PER_SECOND)
            assertThat(c.filter { !it.down }.maxOf { it.atMs }).isLessThan(GAME_DURATION_MS - 500)
            assertThat(notesOf(c).filter { it.kind == PressKind.SHORT }.all { it.holdMs == GAME_SHORT_HOLD_MS }).isTrue()
            assertThat(generateGameChanges(seed)).isEqualTo(c)
        }
    }

    // ---- Số lần mỗi kiểu, tính lại từ kết quả

    private fun densestWindow(list: List<LaneChange>) = list.maxOf { s -> list.count { it.atMs >= s.atMs && it.atMs < s.atMs + 1000 } }

    private val shortGroups get() = shorts.groupBy { it.at }.values

    /** Lần nhấn khác bắt đầu trong lúc [hold] đang giữ (sau lần nhấn của nó, trước lần nhả). */
    private fun pressesDuring(hold: Note, from: Long = hold.at, to: Long = hold.releaseAt) =
        notes.filter { it !== hold && it.at > from && it.at < to }

    @Test fun `two lane chords happen at least 100 times`() {
        assertThat(shortGroups.count { it.size == 2 }).isAtLeast(100)
    }

    @Test fun `three lane chords happen 8 to 25 times`() {
        assertThat(shortGroups.count { it.size == 3 }).isIn(8..25)
    }

    @Test fun `at least 15 holds have 6 other presses while held`() {
        assertThat(holds.count { pressesDuring(it).size >= 6 }).isAtLeast(15)
    }

    @Test fun `at least 5 times two holds overlap with 10 new presses during the overlap`() {
        var count = 0
        for (a in holds) for (b in holds) {
            if (a.at >= b.at || b.at >= a.releaseAt) continue
            val to = minOf(a.releaseAt, b.releaseAt)
            if (notes.count { it !== a && it !== b && it.at > b.at && it.at < to } >= 10) count++
        }
        assertThat(count).isAtLeast(5)
    }

    /** Nốt giữ có đúng hai lần nhấn khác trong lúc giữ, đều là nốt ngắn cách nhau [gap] ms. */
    private fun fingerTriples(gap: LongRange) = holds.count { h ->
        val during = pressesDuring(h)
        during.size == 2 && during.all { it.kind == PressKind.SHORT && it.releaseAt < h.releaseAt } &&
            during[1].at - during[0].at in gap
    }

    @Test fun `at least 8 holds with two short notes under 40 ms apart`() {
        assertThat(fingerTriples(1L..39L)).isAtLeast(8)
    }

    @Test fun `at least 8 holds with two short notes 60 to 120 ms apart`() {
        assertThat(fingerTriples(60L..120L)).isAtLeast(8)
    }
}
