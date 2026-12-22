package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.MAX_LANES
import kotlin.math.ln
import kotlin.random.Random

/** Số lần nhấn của bài 1. */
const val TAP_COUNT = 1000

/** Ba mức thời gian giữ của bài 1, ms. Mức đầu nhận phần dư (334/333/333). */
val TAP_HOLD_LEVELS_MS: List<Long> = listOf(30L, 50L, 80L)

/** Khoảng tối thiểu giữa hai lần nhấn của bài 1, ms; cộng thêm ngẫu nhiên 0..[TAP_JITTER_MAX_MS]. */
const val TAP_MIN_GAP_MS = 200L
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

/** Khoảng của lần giữ dài (khoảng 1% số lần giữ), ms. */
const val LONG_HOLD_MIN_MS = 5_000L
const val LONG_HOLD_MAX_MS = 10_000L

/** Khoảng nhả rồi nhấn lại cùng làn tối thiểu mà ràng buộc đòi (ms); bộ sinh dùng [RETRIGGER_GAP_MS] để có dư. */
const val MIN_RETRIGGER_MS = 30L
private const val RETRIGGER_GAP_MS = 40L

private const val EPISODE_EVERY_MS = 45_000L
private const val DENSE_LENGTH_MS = 2_000L
private const val NORMAL_GAP_MEAN_MS = 480.0
private const val CHORD_CHANCE = 0.2
private const val LONG_HOLD_CHANCE = 0.015
private const val END_MARGIN_MS = 500L

fun generateScenario(part: TouchTestPart, seed: Long? = null): Scenario = when (part) {
    TouchTestPart.TAPS -> generateTapsScenario(seed ?: TAPS_DEFAULT_SEED)
    TouchTestPart.RANDOM -> generateRandomScenario(seed ?: RANDOM_DEFAULT_SEED)
}

/**
 * Bài 1: [TAP_COUNT] lần nhấn đơn, không chồng nhau. Làn ngẫu nhiên; mức giữ chia 334/333/333 rồi xáo;
 * hai lần nhấn cách nhau 200 ms cộng 0..100 ms. Cùng [seed] ra cùng kịch bản.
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
 * Bài 2: [RANDOM_DURATION_MS] ms nhấn chồng nhau trên 6 làn: giữ 50 ms–3 s (khoảng 1% giữ 5–10 s), hợp âm 2–3 làn
 * cùng lúc, thỉnh thoảng giữ đủ 6 làn, thỉnh thoảng một đoạn dày trên 30 lần đổi mỗi giây, trung bình khoảng
 * 8 lần mỗi giây. Cùng [seed] ra cùng kịch bản.
 */
fun generateRandomScenario(seed: Long = RANDOM_DEFAULT_SEED): Scenario {
    val rnd = Random(seed)
    val freeAt = LongArray(MAX_LANES)
    val changes = ArrayList<LaneChange>(6000)
    val limit = RANDOM_DURATION_MS - END_MARGIN_MS

    // Trả false khi không còn chỗ cho lần nhấn này.
    fun press(lane: Int, at: Long, hold: Long): Boolean {
        var h = hold
        if (at + h > limit) h = MIN_HOLD_MS + rnd.nextLong(0, 200)
        if (at + h > limit) return false
        changes += LaneChange(at, lane, true)
        changes += LaneChange(at + h, lane, false)
        freeAt[lane] = at + h + RETRIGGER_GAP_MS
        return true
    }

    var t = 500L
    var nextEpisode = 20_000L
    var nextDense = 10_000L
    var denseUntil = -1L
    while (t < limit - MIN_HOLD_MS) {
        if (t >= nextEpisode) {
            // Đủ 6 làn: chờ mọi làn rảnh, nhấn lần lượt cách 30 ms, giữ chung một khoảng.
            t = maxOf(t, freeAt.max())
            val releaseBase = t + 5 * 30 + 250
            if (releaseBase + 400 > limit) break
            for (lane in 0 until MAX_LANES) {
                val at = t + lane * 30L
                press(lane, at, releaseBase + lane * 20L + rnd.nextLong(0, 100) - at)
            }
            t += 5 * 30 + 100
            nextEpisode += EPISODE_EVERY_MS
            continue
        }
        if (t >= nextDense && denseUntil < t) {
            denseUntil = t + DENSE_LENGTH_MS
            nextDense = t + 20_000 + rnd.nextLong(0, 10_000)
        }
        val dense = t < denseUntil
        val free = (0 until MAX_LANES).filter { freeAt[it] <= t }
        if (free.isEmpty()) { t = freeAt.min(); continue }
        val chordChance = if (dense) CHORD_CHANCE / 2 else CHORD_CHANCE
        val want = if (rnd.nextDouble() < chordChance) (if (rnd.nextDouble() < 0.7) 2 else 3) else 1
        for (lane in free.shuffled(rnd).take(want)) press(lane, t, sampleHold(rnd, dense))
        t += if (dense) 40 + rnd.nextLong(0, 21)
        else RETRIGGER_GAP_MS + (-ln(1.0 - rnd.nextDouble()) * NORMAL_GAP_MEAN_MS).toLong()
    }
    val sorted = changes.sortedWith(compareBy<LaneChange>({ it.atMs }, { it.down }, { it.lane }))
    return Scenario(TouchTestPart.RANDOM, seed, sorted)
}

private fun sampleHold(rnd: Random, dense: Boolean): Long {
    if (dense) return rnd.nextLong(MIN_HOLD_MS, 101)
    val u = rnd.nextDouble()
    return when {
        u < LONG_HOLD_CHANCE -> rnd.nextLong(LONG_HOLD_MIN_MS, LONG_HOLD_MAX_MS + 1)
        u < 0.6 -> rnd.nextLong(MIN_HOLD_MS, 301)
        u < 0.9 -> rnd.nextLong(300, 1_001)
        else -> rnd.nextLong(1_000, MAX_NORMAL_HOLD_MS + 1)
    }
}
