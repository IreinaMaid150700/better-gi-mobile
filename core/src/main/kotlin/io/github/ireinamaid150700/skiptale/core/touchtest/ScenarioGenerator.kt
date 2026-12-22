package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.MAX_LANES
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import kotlin.math.ln
import kotlin.random.Random

/** Số lần nhấn của bài 1. */
const val TAP_COUNT = 1000

/** Các mức thời gian giữ của bài 1, ms. Lần nhấn dư (do chia không đều) rơi vào mức đầu. */
val TAP_HOLD_LEVELS_MS: List<Long> = listOf(30L, 50L, 80L)

/** Khoảng tối thiểu giữa hai lần nhấn liên tiếp của bài 1, ms. */
const val TAP_MIN_GAP_MS = 200L

/** Phần ngẫu nhiên cộng thêm vào khoảng giữa hai lần nhấn của bài 1, từ 0 tới giá trị này (ms). */
const val TAP_JITTER_MAX_MS = 100L

/** Lúc lần nhấn đầu tiên của bài 1, ms từ đầu bài. */
const val TAPS_START_MS = 500L

/** Seed mặc định của bài 1. */
const val TAPS_DEFAULT_SEED = 20261222L

/** Độ dài bài 2, ms. Mọi làn đã nhả trước mốc này. */
const val RANDOM_DURATION_MS = 600_000L

/** Seed mặc định của bài 2. */
const val RANDOM_DEFAULT_SEED = 20261222L

/** Thời gian giữ nhỏ nhất của bài 2, ms. */
const val MIN_HOLD_MS = 50L

/** Thời gian giữ lớn nhất của lần giữ thường, ms. */
const val MAX_NORMAL_HOLD_MS = 3_000L

/** Cận dưới của lần giữ dài, ms. */
const val LONG_HOLD_MIN_MS = 5_000L

/** Cận trên của lần giữ dài, ms. */
const val LONG_HOLD_MAX_MS = 10_000L

/** Số lần đổi trạng thái tối đa trong một cửa sổ 1 s của bài 2 (trừ đoạn giữ đủ 6 làn, vốn nằm xa đoạn dày). */
const val MAX_CHANGES_PER_SECOND = 32

/** Khoảng nhả rồi nhấn lại cùng làn tối thiểu mà ràng buộc đòi, ms; bộ sinh dùng [RETRIGGER_GAP_MS] để có dư. */
const val MIN_RETRIGGER_MS = 30L

private const val RETRIGGER_GAP_MS = 40L
private const val RANDOM_START_MS = 500L
private const val END_MARGIN_MS = 500L

/** Ước lượng số lần đổi của bài 2, chỉ để cấp sẵn bộ nhớ. */
private const val EXPECTED_CHANGES = 6000
private const val WINDOW_MS = 1_000L

// Đoạn giữ đủ 6 làn: nhấn lần lượt, rồi nhả sau một khoảng giữ chung.
private const val FIRST_EPISODE_MS = 20_000L
private const val EPISODE_EVERY_MS = 45_000L
private const val EPISODE_PRESS_STEP_MS = 30L
private const val EPISODE_COMMON_HOLD_MS = 250L
private const val EPISODE_RELEASE_STEP_MS = 20L
private const val EPISODE_RELEASE_JITTER_MS = 100L
private const val EPISODE_AFTER_MS = 100L
private const val EPISODE_MIN_ROOM_MS = 400L
private const val EPISODE_QUIET_MS = 200L

// Đoạn dày: nhấn đều tay, giữ ngắn, không hợp âm, để cửa sổ 1 s dày nhất khoảng 30 lần đổi.
private const val FIRST_DENSE_MS = 10_000L
private const val DENSE_LENGTH_MS = 2_000L
private const val DENSE_EVERY_MS = 20_000L
private const val DENSE_EVERY_JITTER_MS = 10_000L
private const val DENSE_GAP_MIN_MS = 72L
private const val DENSE_GAP_SPREAD_MS = 7L
private const val DENSE_HOLD_MAX_MS = 70L
private const val DENSE_EPISODE_SEPARATION_MS = 500L

// Đoạn thường.
private const val NORMAL_GAP_MEAN_MS = 360.0
private const val CHORD_CHANCE = 0.2
private const val CHORD_OF_TWO_CHANCE = 0.7
private const val FAST_HOLD_SHARE = 0.6
private const val FAST_HOLD_MAX_MS = 300L
private const val MEDIUM_HOLD_SHARE = 0.9
private const val MEDIUM_HOLD_MAX_MS = 1_000L
private const val SHORT_FALLBACK_SPREAD_MS = 200L

// Lần giữ dài: bám tỉ lệ này trên tổng số lần nhấn, trễ nhiều nhất vài lần nhấn.
private const val LONG_HOLD_TARGET_SHARE = 0.0105
private const val LONG_HOLD_LAG_MIN = 1.0
private const val LONG_HOLD_LAG_SPREAD = 2.0

/**
 * Sinh kịch bản của [part] với [seed]; `null` thì dùng seed mặc định của bài đó
 * ([TAPS_DEFAULT_SEED], [RANDOM_DEFAULT_SEED]).
 */
fun generateScenario(part: TouchTestPart, seed: Long? = null): Scenario = when (part) {
    TouchTestPart.TAPS -> generateTapsScenario(seed ?: TAPS_DEFAULT_SEED)
    TouchTestPart.RANDOM -> generateRandomScenario(seed ?: RANDOM_DEFAULT_SEED)
}

/**
 * Bài 1: [TAP_COUNT] lần nhấn đơn, không chồng nhau, làn ngẫu nhiên, mức giữ chia đều cho [TAP_HOLD_LEVELS_MS]
 * rồi xáo, hai lần nhấn cách nhau [TAP_MIN_GAP_MS] cộng 0..[TAP_JITTER_MAX_MS]. Cùng [seed] ra cùng kịch bản.
 */
fun generateTapsScenario(seed: Long = TAPS_DEFAULT_SEED): Scenario {
    val rnd = Random(seed)
    val holds = List(TAP_COUNT) { TAP_HOLD_LEVELS_MS[it % TAP_HOLD_LEVELS_MS.size] }.shuffled(rnd)
    val changes = ArrayList<LaneChange>(TAP_COUNT * 2)
    var t = TAPS_START_MS
    for (hold in holds) {
        val lane = rnd.nextInt(MAX_LANES)
        changes += LaneChange(t, lane, true)
        changes += LaneChange(t + hold, lane, false)
        t += TAP_MIN_GAP_MS + rnd.nextLong(0, TAP_JITTER_MAX_MS + 1)
    }
    return Scenario(TouchTestPart.TAPS, seed, changes)
}

/**
 * Bài 2: [RANDOM_DURATION_MS] ms nhấn chồng nhau trên 6 làn. Thời gian giữ từ [MIN_HOLD_MS] tới
 * [MAX_NORMAL_HOLD_MS], khoảng 1% lần giữ dài [LONG_HOLD_MIN_MS]..[LONG_HOLD_MAX_MS]; có hợp âm 2–3 làn cùng lúc;
 * thỉnh thoảng giữ đủ 6 làn; thỉnh thoảng một đoạn dày (cửa sổ 1 s dày nhất không quá [MAX_CHANGES_PER_SECOND]
 * lần đổi); trung bình khoảng 8 lần đổi mỗi giây. Cùng [seed] ra cùng kịch bản.
 */
fun generateRandomScenario(seed: Long = RANDOM_DEFAULT_SEED): Scenario {
    val unsorted = RandomScenarioBuilder(Random(seed)).build()
    val sorted = unsorted.sortedWith(compareBy<LaneChange>({ it.atMs }, { it.down }, { it.lane }))
    return Scenario(TouchTestPart.RANDOM, seed, sorted)
}

private class RandomScenarioBuilder(private val rnd: Random) {
    private val changes = ArrayList<LaneChange>(EXPECTED_CHANGES)
    private val freeAt = LongArray(MAX_LANES)
    private val limit = RANDOM_DURATION_MS - END_MARGIN_MS
    private var presses = 0
    private var longs = 0
    private val perMs = IntArray(RANDOM_DURATION_MS.toInt() + 1)

    /** Thêm 2 lần đổi vào [at] và [end] có làm cửa sổ 1 s nào vượt [MAX_CHANGES_PER_SECOND] không. */
    private fun fitsDensity(at: Long, end: Long): Boolean {
        perMs[at.toInt()]++; perMs[end.toInt()]++
        val ok = windowFits(at) && windowFits(end)
        if (!ok) { perMs[at.toInt()]--; perMs[end.toInt()]-- }
        return ok
    }

    private fun windowFits(x: Long): Boolean {
        val first = maxOf(0L, x - WINDOW_MS + 1).toInt()
        var sum = 0
        for (i in first until minOf(first + WINDOW_MS.toInt(), perMs.size)) sum += perMs[i]
        var start = first
        while (true) {
            if (sum > MAX_CHANGES_PER_SECOND) return false
            if (start >= x) return true
            sum -= perMs[start]
            val incoming = start + WINDOW_MS.toInt()
            if (incoming < perMs.size) sum += perMs[incoming]
            start++
        }
    }

    /** Nhấn [lane] lúc [at] giữ [hold] ms; trả false khi không còn chỗ trước cuối bài. */
    private fun press(lane: Int, at: Long, hold: Long, force: Boolean = false): Boolean {
        var h = hold
        if (at + h > limit) h = MIN_HOLD_MS + rnd.nextLong(0, SHORT_FALLBACK_SPREAD_MS)
        if (at + h > limit) return false
        if (force) { perMs[at.toInt()]++; perMs[(at + h).toInt()]++ } else if (!fitsDensity(at, at + h)) return false
        changes += LaneChange(at, lane, true)
        changes += LaneChange(at + h, lane, false)
        freeAt[lane] = at + h + RETRIGGER_GAP_MS
        presses++
        if (h >= LONG_HOLD_MIN_MS) longs++
        return true
    }

    private fun sampleHold(dense: Boolean): Long {
        if (dense) return rnd.nextLong(MIN_HOLD_MS, DENSE_HOLD_MAX_MS + 1)
        val behind = LONG_HOLD_TARGET_SHARE * (presses + 1) - longs
        if (behind >= LONG_HOLD_LAG_MIN + rnd.nextDouble() * LONG_HOLD_LAG_SPREAD) {
            return rnd.nextLong(LONG_HOLD_MIN_MS, LONG_HOLD_MAX_MS + 1)
        }
        val u = rnd.nextDouble()
        return when {
            u < FAST_HOLD_SHARE -> rnd.nextLong(MIN_HOLD_MS, FAST_HOLD_MAX_MS + 1)
            u < MEDIUM_HOLD_SHARE -> rnd.nextLong(FAST_HOLD_MAX_MS, MEDIUM_HOLD_MAX_MS + 1)
            else -> rnd.nextLong(MEDIUM_HOLD_MAX_MS, MAX_NORMAL_HOLD_MS + 1)
        }
    }

    /** Giữ đủ 6 làn; trả mốc thời gian sau đoạn này, hoặc `null` khi hết chỗ. */
    private fun episode(start: Long): Long? {
        val lastPress = (MAX_LANES - 1) * EPISODE_PRESS_STEP_MS
        val releaseBase = start + lastPress + EPISODE_COMMON_HOLD_MS
        if (releaseBase + EPISODE_MIN_ROOM_MS > limit) return null
        for (lane in 0 until MAX_LANES) {
            val at = start + lane * EPISODE_PRESS_STEP_MS
            val release = releaseBase + lane * EPISODE_RELEASE_STEP_MS + rnd.nextLong(0, EPISODE_RELEASE_JITTER_MS)
            press(lane, at, release - at, force = true)
        }
        return start + lastPress + EPISODE_AFTER_MS
    }

    /** Sinh các lần đổi, chưa sắp thứ tự. Mỗi builder chỉ dùng cho một kịch bản. */
    fun build(): List<LaneChange> {
        var t = RANDOM_START_MS
        var nextEpisode = FIRST_EPISODE_MS
        var nextDense = FIRST_DENSE_MS
        var denseUntil = -1L
        var quietUntil = 0L
        while (t < limit - MIN_HOLD_MS) {
            if (t >= nextEpisode && t >= denseUntil + DENSE_EPISODE_SEPARATION_MS) {
                t = maxOf(t, freeAt.max()) // chờ mọi làn rảnh
                val after = episode(t) ?: break
                quietUntil = t + EPISODE_COMMON_HOLD_MS + EPISODE_QUIET_MS + EPISODE_RELEASE_JITTER_MS
                t = after
                nextEpisode += EPISODE_EVERY_MS
                continue
            }
            if (t >= nextDense && denseUntil < t && t >= quietUntil) {
                denseUntil = t + DENSE_LENGTH_MS
                nextDense = t + DENSE_EVERY_MS + rnd.nextLong(0, DENSE_EVERY_JITTER_MS)
            }
            val dense = t < denseUntil
            val free = (0 until MAX_LANES).filter { freeAt[it] <= t }
            if (free.isEmpty()) { t = freeAt.min(); continue }
            val chord = !dense && rnd.nextDouble() < CHORD_CHANCE
            val want = if (!chord) 1 else if (rnd.nextDouble() < CHORD_OF_TWO_CHANCE) 2 else 3
            for (lane in free.shuffled(rnd).take(want)) press(lane, t, sampleHold(dense))
            t += if (dense) {
                DENSE_GAP_MIN_MS + rnd.nextLong(0, DENSE_GAP_SPREAD_MS)
            } else {
                RETRIGGER_GAP_MS + (-ln(1.0 - rnd.nextDouble()) * NORMAL_GAP_MEAN_MS).toLong()
            }
        }
        return changes.toList()
    }
}

/** Độ dài Bài 3, ms. Mọi làn đã nhả trước mốc này. */
const val GAME_DURATION_MS = 300_000L

/** Thời gian giữ nốt ngắn của Bài 3, ms (mặc định của luật né, issue #13). */
const val GAME_SHORT_HOLD_MS = 50L

/** Seed mặc định của Bài 3. */
const val GAME_DEFAULT_SEED = 20261223L

private const val GAME_START_MS = 500L
private const val GAME_HOLD_MIN_MS = 1_000L
private const val GAME_HOLD_MAX_MS = 5_000L
private const val GAME_SEGMENT_GAP_MIN_MS = 60L
private const val GAME_SEGMENT_GAP_SPREAD_MS = 100L

// Nốt thưa.
private const val SPARSE_LENGTH_MIN_MS = 5_000L
private const val SPARSE_LENGTH_SPREAD_MS = 2_000L
private const val SPARSE_GAP_MIN_MS = 150L
private const val SPARSE_GAP_SPREAD_MS = 250L
private const val SPARSE_CHORD_CHANCE = 0.2

// Giữ cùng chạm.
private const val HOLD_TOUCH_FIRST_MS = 100L
private const val HOLD_TOUCH_LAST_MARGIN_MS = 100L
private const val HOLD_TOUCH_GAP_MIN_MS = 120L
private const val HOLD_TOUCH_GAP_SPREAD_MS = 131L
private const val HOLD_TOUCH_CHORD_CHANCE = 0.15

// Hợp âm 3 làn: khoảng cách giữa hai lần.
private const val TRIPLE_EVERY_MIN_MS = 15_000L
private const val TRIPLE_EVERY_SPREAD_MS = 10_000L
private const val TRIPLE_AFTER_MS = 300L

// Hai nốt giữ chồng nhau.
private const val DOUBLE_LONG_SHARE = 0.8
private const val DOUBLE_LONG_MIN_MS = 3_000L
private const val DOUBLE_SHORT_MIN_MS = 2_000L
private const val DOUBLE_HOLD_SPREAD_MS = 1_000L
private const val DOUBLE_OFFSET_MIN_MS = 100L
private const val DOUBLE_OFFSET_SPREAD_MS = 200L
private const val DOUBLE_OTHERS_GAP_MIN_MS = 150L
private const val DOUBLE_OTHERS_GAP_SPREAD_MS = 101L
private const val DOUBLE_MARGIN_MS = 100L

// Ba ngón sát nhau.
private const val FINGERS_REPEATS = 2
private const val FINGERS_HOLD_MIN_MS = 1_000L
private const val FINGERS_HOLD_SPREAD_MS = 400L
private const val FINGERS_FIRST_MIN_MS = 200L
private const val FINGERS_FIRST_SPREAD_MS = 200L
private const val FINGERS_FAST_GAP_MIN_MS = 20L
private const val FINGERS_FAST_GAP_SPREAD_MS = 20L
private const val FINGERS_SLOW_GAP_MIN_MS = 60L
private const val FINGERS_SLOW_GAP_SPREAD_MS = 61L
private const val FINGERS_BETWEEN_MIN_MS = 150L
private const val FINGERS_BETWEEN_SPREAD_MS = 150L

private enum class GameSegment { SPARSE, HOLD_TOUCH, FINGERS_FAST, DOUBLE_HOLD, FINGERS_SLOW }

/** Thứ tự xoay vòng các đoạn của Bài 3. */
private val GAME_CYCLE = listOf(
    GameSegment.SPARSE, GameSegment.HOLD_TOUCH, GameSegment.FINGERS_FAST, GameSegment.HOLD_TOUCH,
    GameSegment.DOUBLE_HOLD, GameSegment.HOLD_TOUCH, GameSegment.FINGERS_SLOW, GameSegment.HOLD_TOUCH,
)

/**
 * Bài 3 "kiểu game" (issue 13): các lần đổi trên [MAX_LANES] làn, sắp theo (`atMs`, `down`, `lane`) như bài 2. Dùng để
 * thử các luật chạm mới trên máy thật, nên xoay vòng các đoạn sau, mỗi đoạn vài giây, lặp lại trong [GAME_DURATION_MS]:
 *
 * 1. **Nốt thưa:** nốt ngắn đơn cách nhau 150–400 ms, làn ngẫu nhiên; khoảng 20% là hợp âm 2 làn.
 * 2. **Giữ cùng chạm** (bốn lần mỗi vòng): một nốt giữ dài 1–5 s; trong lúc giữ, các làn khác (không gồm làn đang giữ) có
 *    nốt ngắn liên tục cách nhau 120–250 ms, thỉnh thoảng hợp âm 2 làn.
 * 3. **Hợp âm 3 làn:** nốt ngắn, cứ 15–25 s một lần, chen vào giữa hai đoạn.
 * 4. **Hai nốt giữ chồng nhau:** hai nốt giữ dài 2–4 s ở hai làn, nốt sau vào trễ 100–300 ms; các làn còn lại có nốt
 *    ngắn cách nhau 150–250 ms. Phần lớn đoạn có hai nốt giữ 3–4 s, nên cùng giữ trên 2,5 s và có từ 10 lần nhấn mới.
 * 5. **Ba ngón sát nhau** (mỗi đoạn lặp hai lần): một nốt giữ 1–1,4 s cộng hai nốt ngắn ở hai làn khác, cách nhau
 *    20–39 ms (nốt đầu chưa giữ đủ 30 ms khi nốt sau tới), hoặc 60–120 ms ở đoạn kế.
 *
 * Nốt ngắn giữ đúng [GAME_SHORT_HOLD_MS] và mang [PressKind.SHORT]; nốt giữ mang [PressKind.HOLD], dài
 * 1 000–5 000 ms. Cùng một làn nhả rồi nhấn lại cách nhau ít nhất 40 ms. Các đoạn không chồng nhau: đoạn sau bắt đầu
 * khi mọi làn đã nhả. Lần nhấn đầu ở 500 ms, mọi làn nhả trước `GAME_DURATION_MS - 500`. Cùng [seed] ra cùng kết quả.
 */
fun generateGameChanges(seed: Long = GAME_DEFAULT_SEED): List<LaneChange> = GameBuilder(Random(seed)).build()

private class GameBuilder(private val rnd: Random) {
    private val changes = ArrayList<LaneChange>(2500)

    /** Lúc mỗi làn được nhấn lại (sau lần nhả gần nhất cộng [RETRIGGER_GAP_MS]). */
    private val freeAt = LongArray(MAX_LANES)

    private val limit = GAME_DURATION_MS - END_MARGIN_MS - GAME_SHORT_HOLD_MS - RETRIGGER_GAP_MS

    private fun press(lane: Int, at: Long, holdMs: Long, kind: PressKind) {
        changes += LaneChange(at, lane, true, kind)
        changes += LaneChange(at + holdMs, lane, false)
        freeAt[lane] = at + holdMs + RETRIGGER_GAP_MS
    }

    private fun short(lane: Int, at: Long) = press(lane, at, GAME_SHORT_HOLD_MS, PressKind.SHORT)

    private fun hold(lane: Int, at: Long, holdMs: Long) = press(lane, at, holdMs, PressKind.HOLD)

    private fun freeLanes(at: Long) = (0 until MAX_LANES).filter { freeAt[it] <= at }

    private fun between(min: Long, spread: Long) = min + rnd.nextLong(0, spread)

    /** [want] nốt ngắn cùng lúc [at] ở các làn rảnh ngẫu nhiên (ít hơn nếu không đủ làn rảnh). */
    private fun chord(at: Long, want: Int) {
        for (lane in freeLanes(at).shuffled(rnd).take(want)) short(lane, at)
    }

    fun build(): List<LaneChange> {
        var t = GAME_START_MS
        var nextTriple = GAME_START_MS + between(TRIPLE_EVERY_MIN_MS, TRIPLE_EVERY_SPREAD_MS)
        var index = 0
        while (true) {
            // Mỗi đoạn dài tối đa khoảng 8 s; còn ít chỗ thì chỉ chạy nốt thưa tới hết giờ.
            val room = limit - t
            val segment = if (room < MAX_SEGMENT_MS) GameSegment.SPARSE else GAME_CYCLE[index++ % GAME_CYCLE.size]
            if (t >= nextTriple && room >= MAX_SEGMENT_MS) {
                chord(t, 3)
                t = freeAt.max() + TRIPLE_AFTER_MS
                nextTriple = t + between(TRIPLE_EVERY_MIN_MS, TRIPLE_EVERY_SPREAD_MS)
                continue
            }
            val end = when (segment) {
                GameSegment.SPARSE -> sparse(t, room)
                GameSegment.HOLD_TOUCH -> holdTouch(t)
                GameSegment.DOUBLE_HOLD -> doubleHold(t)
                GameSegment.FINGERS_FAST -> fingers(t, FINGERS_FAST_GAP_MIN_MS, FINGERS_FAST_GAP_SPREAD_MS)
                GameSegment.FINGERS_SLOW -> fingers(t, FINGERS_SLOW_GAP_MIN_MS, FINGERS_SLOW_GAP_SPREAD_MS)
            }
            if (room < MAX_SEGMENT_MS) break
            t = maxOf(end, freeAt.max()) + between(GAME_SEGMENT_GAP_MIN_MS, GAME_SEGMENT_GAP_SPREAD_MS)
        }
        return changes.sortedWith(compareBy<LaneChange>({ it.atMs }, { it.down }, { it.lane }))
    }

    /** Nốt thưa từ [start], dài tới [SPARSE_LENGTH_MIN_MS] cộng thêm ngẫu nhiên, không quá [room]; trả về lúc kết thúc. */
    private fun sparse(start: Long, room: Long): Long {
        val length = minOf(between(SPARSE_LENGTH_MIN_MS, SPARSE_LENGTH_SPREAD_MS), room)
        var t = start
        while (t < start + length) {
            chord(t, if (rnd.nextDouble() < SPARSE_CHORD_CHANCE) 2 else 1)
            t += between(SPARSE_GAP_MIN_MS, SPARSE_GAP_SPREAD_MS)
        }
        return t
    }

    /** Một nốt giữ, các làn khác có nốt ngắn liên tục trong lúc giữ. */
    private fun holdTouch(start: Long): Long {
        val lane = freeLanes(start).random(rnd)
        val holdMs = rnd.nextLong(GAME_HOLD_MIN_MS, GAME_HOLD_MAX_MS + 1)
        hold(lane, start, holdMs)
        var t = start + HOLD_TOUCH_FIRST_MS
        while (t + HOLD_TOUCH_LAST_MARGIN_MS <= start + holdMs) {
            chord(t, if (rnd.nextDouble() < HOLD_TOUCH_CHORD_CHANCE) 2 else 1)
            t += between(HOLD_TOUCH_GAP_MIN_MS, HOLD_TOUCH_GAP_SPREAD_MS)
        }
        return start + holdMs
    }

    /** Hai nốt giữ chồng nhau; các làn còn lại có nốt ngắn trong lúc cả hai cùng giữ. */
    private fun doubleHold(start: Long): Long {
        val lanes = freeLanes(start).shuffled(rnd)
        val offset = between(DOUBLE_OFFSET_MIN_MS, DOUBLE_OFFSET_SPREAD_MS)
        fun holdLength() = if (rnd.nextDouble() < DOUBLE_LONG_SHARE) {
            between(DOUBLE_LONG_MIN_MS, DOUBLE_HOLD_SPREAD_MS + 1)
        } else {
            between(DOUBLE_SHORT_MIN_MS, DOUBLE_HOLD_SPREAD_MS)
        }
        val firstEnd = start + holdLength()
        val secondEnd = start + offset + holdLength()
        hold(lanes[0], start, firstEnd - start)
        hold(lanes[1], start + offset, secondEnd - start - offset)
        val bothEnd = minOf(firstEnd, secondEnd)
        var t = start + offset + DOUBLE_MARGIN_MS
        while (t + DOUBLE_MARGIN_MS <= bothEnd) {
            short(freeLanes(t).random(rnd), t)
            t += between(DOUBLE_OTHERS_GAP_MIN_MS, DOUBLE_OTHERS_GAP_SPREAD_MS)
        }
        return maxOf(firstEnd, secondEnd)
    }

    /** Một nốt giữ cộng hai nốt ngắn ở hai làn khác cách nhau [gapMin] + 0 tới [gapSpread] − 1 ms; lặp [FINGERS_REPEATS] lần. */
    private fun fingers(start: Long, gapMin: Long, gapSpread: Long): Long {
        var t = start
        repeat(FINGERS_REPEATS) {
            val lanes = freeLanes(t).shuffled(rnd)
            val holdMs = between(FINGERS_HOLD_MIN_MS, FINGERS_HOLD_SPREAD_MS)
            hold(lanes[0], t, holdMs)
            val first = t + between(FINGERS_FIRST_MIN_MS, FINGERS_FIRST_SPREAD_MS)
            short(lanes[1], first)
            short(lanes[2], first + between(gapMin, gapSpread))
            t = maxOf(t + holdMs, freeAt.max()) + between(FINGERS_BETWEEN_MIN_MS, FINGERS_BETWEEN_SPREAD_MS)
        }
        return t
    }

    private companion object {
        /** Độ dài lớn nhất của một đoạn, ms (đoạn dài nhất là nốt giữ 5 s, hoặc hai nốt giữ 4 s). */
        const val MAX_SEGMENT_MS = 8_000L
    }
}
