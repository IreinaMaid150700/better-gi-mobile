package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import org.junit.Test

/** Một lần nhấn của Bài 3 cùng lần nhả của nó. */
private data class Note(val lane: Int, val at: Long, val releaseAt: Long, val kind: PressKind) {
    val holdMs get() = releaseAt - at
}

class GameScenarioTest {
    /** Seed mặc định và hai seed khác. */
    private val seeds = listOf(20261223L, 7L, 123L)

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

    private fun densestWindow(list: List<LaneChange>) = list.maxOf { s -> list.count { it.atMs >= s.atMs && it.atMs < s.atMs + 1000 } }

    @Test fun `same seed gives the same changes and another seed differs`() {
        for (seed in seeds) assertThat(generateGameChanges(seed)).isEqualTo(generateGameChanges(seed))
        assertThat(generateGameChanges(7)).isNotEqualTo(generateGameChanges(8))
        assertThat(generateGameChanges()).isEqualTo(generateGameChanges(20261223L))
    }

    @Test fun `generateScenario builds part three with the given seed`() {
        val s = generateScenario(TouchTestPart.GAME, 7L)
        assertThat(s.part).isEqualTo(TouchTestPart.GAME)
        assertThat(s.seed).isEqualTo(7L)
        assertThat(s.changes).hasSize(2798)
        assertThat(s.changes.first()).isEqualTo(LaneChange(500, 1, true, PressKind.SHORT))
        assertThat(s.changes.last()).isEqualTo(LaneChange(296_741, 2, false))
    }

    @Test fun `generateScenario uses the default seed 20261223 for part three`() {
        val s = generateScenario(TouchTestPart.GAME)
        assertThat(s.seed).isEqualTo(20261223L)
        assertThat(s.part).isEqualTo(TouchTestPart.GAME)
        assertThat(generateGameScenario().seed).isEqualTo(20261223L)
    }

    @Test fun `default seed is 20261223`() {
        assertThat(GAME_DEFAULT_SEED).isEqualTo(20261223L)
    }

    @Test fun `changes are sorted by time, release before press, then lane`() {
        for (seed in seeds) {
            val changes = generateGameChanges(seed)
            assertThat(changes).isEqualTo(changes.sortedWith(compareBy({ it.atMs }, { it.down }, { it.lane })))
            assertThat(changes.all { it.lane in 0..5 }).isTrue()
        }
    }

    @Test fun `run starts at 500 ms and releases every lane before 299500 ms`() {
        for (seed in seeds) {
            val changes = generateGameChanges(seed)
            assertThat(changes.first().atMs).isEqualTo(500L)
            val lastRelease = changes.filter { !it.down }.maxOf { it.atMs }
            assertThat(lastRelease).isLessThan(299_500L)
            assertThat(lastRelease).isGreaterThan(280_000L)
        }
    }

    @Test fun `short notes hold exactly 50 ms and are tagged short, holds last 1 to 5 s and are tagged hold`() {
        for (seed in seeds) {
            val notes = notesOf(generateGameChanges(seed))
            val shorts = notes.filter { it.kind == PressKind.SHORT }
            val holds = notes.filter { it.kind == PressKind.HOLD }
            assertThat(shorts).isNotEmpty()
            assertThat(holds).isNotEmpty()
            assertThat(shorts.map { it.holdMs }.toSet()).containsExactly(50L)
            assertThat(holds.all { it.holdMs in 1_000L..5_000L }).isTrue()
            assertThat(generateGameChanges(seed).filter { !it.down }.all { it.kind == PressKind.HOLD }).isTrue()
        }
    }

    @Test fun `short hold is a parameter, with 60 ms every short note holds 60 ms and the old invariants stay`() {
        for (seed in seeds) {
            val changes = generateGameChanges(seed, shortHoldMs = 60L)
            val notes = notesOf(changes)
            assertThat(notes.filter { it.kind == PressKind.SHORT }.map { it.holdMs }.toSet()).containsExactly(60L)
            assertThat(changes.filter { !it.down }.maxOf { it.atMs }).isLessThan(299_500L)
            for ((_, list) in notes.groupBy { it.lane }) list.zipWithNext { a, b -> assertThat(b.at - a.releaseAt).isAtLeast(40L) }
            assertThat(generateGameChanges(seed, 50L)).isEqualTo(generateGameChanges(seed))
        }
    }

    @Test fun `a lane is retriggered at least 40 ms after its release`() {
        for (seed in seeds) {
            for ((_, list) in notesOf(generateGameChanges(seed)).groupBy { it.lane }) {
                list.zipWithNext { a, b -> assertThat(b.at - a.releaseAt).isAtLeast(40L) }
            }
        }
    }

    @Test fun `no one second window has more than 32 changes`() {
        for (seed in seeds) assertThat(densestWindow(generateGameChanges(seed))).isAtMost(32)
    }

    @Test fun `density is 4 to 7 presses per second`() {
        for (seed in seeds) {
            val perSecond = notesOf(generateGameChanges(seed)).size / 300.0
            assertThat(perSecond).isAtLeast(4.0)
            assertThat(perSecond).isAtMost(7.0)
        }
    }

    // ---- Số lần mỗi kiểu, tính lại từ kết quả

    private fun shortGroups(notes: List<Note>) = notes.filter { it.kind == PressKind.SHORT }.groupBy { it.at }.values

    /** Lần nhấn khác bắt đầu trong lúc [hold] đang giữ (sau lần nhấn của nó, trước lần nhả). */
    private fun pressesDuring(notes: List<Note>, hold: Note) = notes.filter { it !== hold && it.at > hold.at && it.at < hold.releaseAt }

    @Test fun `two lane chords happen at least 100 times`() {
        for (seed in seeds) assertThat(shortGroups(notesOf(generateGameChanges(seed))).count { it.size == 2 }).isAtLeast(100)
    }

    @Test fun `three lane chords happen 8 to 25 times`() {
        for (seed in seeds) assertThat(shortGroups(notesOf(generateGameChanges(seed))).count { it.size == 3 }).isIn(8..25)
    }

    @Test fun `at least 15 holds have 6 other presses while held`() {
        for (seed in seeds) {
            val notes = notesOf(generateGameChanges(seed))
            assertThat(notes.filter { it.kind == PressKind.HOLD }.count { pressesDuring(notes, it).size >= 6 }).isAtLeast(15)
        }
    }

    /** Các cặp nốt giữ chồng nhau: (nốt vào trước, nốt vào sau). */
    private fun overlappingHolds(notes: List<Note>): List<Pair<Note, Note>> {
        val holds = notes.filter { it.kind == PressKind.HOLD }
        return holds.flatMap { a -> holds.filter { b -> a.at < b.at && b.at < a.releaseAt }.map { a to it } }
    }

    private fun overlapMs(p: Pair<Note, Note>) = minOf(p.first.releaseAt, p.second.releaseAt) - p.second.at

    @Test fun `at least 5 times two holds overlap with 10 new presses during the overlap`() {
        for (seed in seeds) {
            val notes = notesOf(generateGameChanges(seed))
            val count = overlappingHolds(notes).count { (a, b) ->
                notes.count { it !== a && it !== b && it.at > b.at && it.at < b.at + overlapMs(a to b) } >= 10
            }
            assertThat(count).isAtLeast(5)
        }
    }

    @Test fun `two overlapping holds are held together for at least 60 percent of the longer one`() {
        for (seed in seeds) {
            val pairs = overlappingHolds(notesOf(generateGameChanges(seed)))
            assertThat(pairs.size).isAtLeast(8)
            for (p in pairs) {
                assertThat(overlapMs(p).toDouble() / maxOf(p.first.holdMs, p.second.holdMs)).isAtLeast(0.6)
                assertThat(p.first.holdMs).isIn(2_000L..4_000L)
                assertThat(p.second.holdMs).isIn(2_000L..4_000L)
            }
        }
    }

    /**
     * Khoảng cách (ms) giữa hai nốt ngắn của mỗi cụm ba ngón: đúng một nốt giữ (không nốt giữ nào khác chồng lên nó), đúng
     * hai lần nhấn khác trong 350 ms đầu của nó, đều là nốt ngắn ở hai làn khác nhau và khác làn giữ, nốt ngắn thứ hai tới khi
     * nốt ngắn đầu còn giữ.
     */
    private fun quickShortGaps(notes: List<Note>): List<Long> = notes.filter { it.kind == PressKind.HOLD }.mapNotNull { h ->
        val inWindow = notes.filter { it !== h && it.at > h.at && it.at < h.at + 350 }
        val others = notes.filter { it !== h && it.kind == PressKind.HOLD && it.at < h.releaseAt && it.releaseAt > h.at }
        if (inWindow.size != 2 || others.isNotEmpty()) return@mapNotNull null
        val (first, second) = inWindow
        val ok = inWindow.all { it.kind == PressKind.SHORT && it.lane != h.lane } && first.lane != second.lane &&
            second.at < first.releaseAt
        (second.at - first.at).takeIf { ok }
    }

    @Test fun `at least 8 hold clusters with two short notes 1 to 29 ms apart`() {
        for (seed in seeds) assertThat(quickShortGaps(notesOf(generateGameChanges(seed))).count { it in 1L..29L }).isAtLeast(8)
    }

    @Test fun `at least 8 hold clusters with two short notes 30 to 49 ms apart`() {
        for (seed in seeds) assertThat(quickShortGaps(notesOf(generateGameChanges(seed))).count { it in 30L..49L }).isAtLeast(8)
    }

    /**
     * Khoảng cách giữa các nốt ngắn của mỗi đoạn chạm trần: nốt giữ có đúng 11 lần nhấn khác trong lúc giữ, đều là nốt
     * ngắn, nốt đầu tới đúng 400 ms sau nốt giữ.
     */
    private fun capRunGaps(notes: List<Note>): List<List<Long>> = notes.filter { it.kind == PressKind.HOLD }.mapNotNull { h ->
        val during = pressesDuring(notes, h)
        if (during.size != 11 || during.any { it.kind != PressKind.SHORT } || during.first().at != h.at + 400) return@mapNotNull null
        during.zipWithNext { a, b -> b.at - a.at }
    }

    /** Vị trí của `g10` trong các khoảng `g2..g11` của một đoạn chạm trần. */
    private val G10_INDEX = 8

    /** Vị trí của `g11` trong các khoảng `g2..g11`. */
    private val G11_INDEX = 9

    private fun withoutG11(gaps: List<Long>) = gaps.take(G11_INDEX)

    @Test fun `every seed from 0 to 199 has exactly 2 slow and 2 fast cap runs`() {
        for (seed in 0L..199L) {
            val runs = capRunGaps(notesOf(generateGameChanges(seed)))
            val slow = runs.count { gaps -> withoutG11(gaps).all { it in 32L..45L } }
            val fast = runs.count { gaps -> withoutG11(gaps).filterIndexed { i, _ -> i != G10_INDEX }.all { it in 20L..29L } && gaps[G10_INDEX] in 8L..29L }
            assertWithMessage("seed $seed").that(slow).isEqualTo(2)
            assertWithMessage("seed $seed").that(fast).isEqualTo(2)
            assertWithMessage("seed $seed").that(slow + fast).isEqualTo(runs.size)
        }
    }

    @Test fun `every seed from 0 to 199 has one fast cap run with g10 of 8 to 14 ms and one with g10 of 20 to 29 ms, other gaps 20 to 29 ms`() {
        for (seed in 0L..199L) {
            val fast = capRunGaps(notesOf(generateGameChanges(seed))).filter { gaps -> withoutG11(gaps).none { it >= 30 } }
            assertWithMessage("seed $seed").that(fast).hasSize(2)
            assertWithMessage("seed $seed").that(fast.count { it[G10_INDEX] in 8L..14L }).isEqualTo(1)
            assertWithMessage("seed $seed").that(fast.count { it[G10_INDEX] in 20L..29L }).isEqualTo(1)
            for (gaps in fast) {
                assertWithMessage("seed $seed").that(withoutG11(gaps).filterIndexed { i, _ -> i != G10_INDEX }.all { it in 20L..29L }).isTrue()
            }
        }
    }

    @Test fun `the gap after the cap note is between max of 45 and wait plus 35, and 60 ms`() {
        for (seed in 0L..199L) {
            val runs = capRunGaps(notesOf(generateGameChanges(seed)))
            assertWithMessage("seed $seed").that(runs).hasSize(4)
            for (gaps in runs) {
                val g10 = gaps[G10_INDEX]
                val wait = if (g10 < 30) 30 - g10 else 0
                assertWithMessage("seed $seed").that(gaps[G11_INDEX]).isAtLeast(maxOf(45L, wait + 35L))
                assertWithMessage("seed $seed").that(gaps[G11_INDEX]).isAtMost(60L)
            }
        }
    }

    @Test fun `every hold cluster pair arrives while the first hold is under 350 ms old and the fast kind under 30 ms`() {
        for (seed in seeds) {
            val gaps = quickShortGaps(notesOf(generateGameChanges(seed)))
            assertThat(gaps.filter { it < 30 }.all { it in 20L..29L }).isTrue()
            assertThat(gaps.filter { it >= 30 }.all { it in 32L..45L }).isTrue()
        }
    }
}
