package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.MAX_LANES
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import kotlin.random.Random

/** Độ dài Bài 3, ms. Mọi làn đã nhả trước mốc này. */
const val GAME_DURATION_MS = 300_000L

/** Thời gian giữ nốt ngắn mặc định của Bài 3, ms (mặc định của luật né, issue #13); đổi được qua tham số `shortHoldMs`. */
const val GAME_SHORT_HOLD_MS = 50L

/** Seed mặc định của Bài 3. */
const val GAME_DEFAULT_SEED = 20261223L

private const val GAME_START_MS = 500L
private const val GAME_END_MARGIN_MS = 500L

/** Khoảng nhả rồi nhấn lại cùng làn tối thiểu của Bài 3, ms (như `RETRIGGER_GAP_MS` của bài 2). */
private const val GAME_RETRIGGER_GAP_MS = 40L

/** Số lần đổi ước tính của Bài 3, chỉ để cấp sẵn bộ nhớ. */
private const val GAME_EXPECTED_CHANGES = 2_800

/** Độ dài lớn nhất của một đoạn, ms (đoạn dài nhất là nốt giữ 5 s, hoặc hai nốt giữ 4 s). */
private const val GAME_MAX_SEGMENT_MS = 8_000L

private val GAME_HOLD_MS = 1_000L..5_000L
private val GAME_SEGMENT_GAP_MS = 60L..160L

// Nốt thưa.
private val SPARSE_LENGTH_MS = 5_000L..6_999L
private val SPARSE_GAP_MS = 150L..399L
private const val SPARSE_CHORD_CHANCE = 0.2

// Giữ cùng chạm.
private const val HOLD_TOUCH_FIRST_MS = 100L
private const val HOLD_TOUCH_LAST_MARGIN_MS = 100L
private val HOLD_TOUCH_GAP_MS = 120L..250L
private const val HOLD_TOUCH_CHORD_CHANCE = 0.15

// Hợp âm 3 làn: khoảng cách giữa hai lần.
private val TRIPLE_EVERY_MS = 15_000L..24_999L
private const val TRIPLE_AFTER_MS = 300L

// Hai nốt giữ chồng nhau.
private const val DOUBLE_LONG_SHARE = 0.8
private val DOUBLE_LONG_HOLD_MS = 3_000L..4_000L
private val DOUBLE_SHORT_HOLD_MS = 2_000L..2_999L
private val DOUBLE_HOLD_DIFF_MS = -400L..400L
private val DOUBLE_HOLD_LIMITS_MS = 2_000L..4_000L
private val DOUBLE_OFFSET_MS = 100L..299L
private val DOUBLE_OTHERS_GAP_MS = 150L..250L
private const val DOUBLE_MARGIN_MS = 100L

// Ba ngón sát nhau.
private const val QUICK_SHORTS_REPEATS = 2
private val QUICK_SHORTS_HOLD_MS = 1_000L..1_399L

/** Nốt ngắn đầu tới sau lần nhấn nốt giữ; cộng khoảng cách tối đa dưới 350 ms, nên luật 300 ms luôn kích hoạt. */
private val QUICK_SHORTS_FIRST_MS = 50L..250L

/** Hai nốt ngắn cách nhau dưới 30 ms: nốt đầu chưa giữ đủ 30 ms khi nốt sau tới. */
private val QUICK_SHORTS_FAST_GAP_MS = 20L..29L

/** Khoảng cách nhỏ nhất của kiểu chậm, ms: nốt đầu đã giữ đủ 30 ms khi nốt sau tới. */
private const val QUICK_SHORTS_SLOW_GAP_MIN_MS = 32L

/** Nốt đầu của kiểu chậm còn giữ thêm ít nhất bấy nhiêu ms nữa khi nốt sau tới, ms. */
private const val QUICK_SHORTS_SLOW_GAP_MARGIN_MS = 5L

/**
 * Hai nốt ngắn cách nhau từ 32 ms tới `shortHoldMs - 5` ms (32–45 ms với nốt ngắn giữ 50 ms): nốt đầu đã giữ đủ 30 ms
 * nhưng chưa nhả, nên phải nhả sớm.
 */
private fun slowGapMs(shortHoldMs: Long) = QUICK_SHORTS_SLOW_GAP_MIN_MS..(shortHoldMs - QUICK_SHORTS_SLOW_GAP_MARGIN_MS)

/**
 * Nốt ngắn giữ ít nhất bấy nhiêu ms: dưới mức này khoảng [slowGapMs] (32 tới `shortHoldMs - 5`) rỗng, nên đoạn ba ngón
 * kiểu chậm và đoạn chạm trần kiểu chậm không có khoảng cách nào để lấy.
 */
const val GAME_SHORT_HOLD_MIN_MS = QUICK_SHORTS_SLOW_GAP_MIN_MS + QUICK_SHORTS_SLOW_GAP_MARGIN_MS

/**
 * Nốt ngắn giữ nhiều nhất bấy nhiêu ms: đoạn chạm trần kiểu nhanh xoay qua 5 làn, hai nốt cùng làn cách nhau ít nhất
 * 5 × 20 = 100 ms, mà làn chỉ được nhấn lại sau `shortHoldMs + 40` ms; quá 60 ms thì luật nhấn lại bị vi phạm.
 */
const val GAME_SHORT_HOLD_MAX_MS = 60L

private val QUICK_SHORTS_BETWEEN_MS = 150L..299L

// Chạm trần: các mốc cố định (ms); đoạn đầu tiên bắt đầu từ mỗi mốc là đoạn chạm trần. Lần lượt chậm, nhanh, chậm, nhanh.
private val CAP_AT_MS = listOf(40_000L, 100_000L, 160_000L, 220_000L)

/** Kiểu của từng đoạn chạm trần ở [CAP_AT_MS]: hai đoạn nhanh luân phiên, đoạn nhanh đầu có lần đợi dài. */
private val CAP_KINDS = listOf(CapKind.SLOW, CapKind.FAST_LONG_WAIT, CapKind.SLOW, CapKind.FAST)
private val CAP_HOLD_MS = 1_500L..1_999L

/** Nốt ngắn đầu tới sau lần nhấn nốt giữ; quá 350 ms nên nốt giữ không còn tính trong luật 300 ms. */
private const val CAP_FIRST_SHORT_MS = 400L

/** Số nốt ngắn: cùng nốt giữ là 12 lần nhấn mới, nên lần thứ 11 (nốt ngắn thứ 10) chạm trần 10 lần nhấn mỗi lượt. */
private const val CAP_SHORTS = 11

/** `g10` của đoạn nhanh có lần đợi dài: nốt ngắn thứ 10 tới 8–14 ms sau nốt thứ 9, nên bộ điều khiển đợi 16–22 ms. */
private val CAP_FAST_WAIT_G10_MS = 8L..14L

/**
 * Vị trí của `g_k` (khoảng cách nốt ngắn thứ k−1 tới thứ k) trong danh sách khoảng cách của một đoạn: danh sách bắt đầu
 * ở `g2`, nên `g_k` nằm ở vị trí k − 2.
 */
private fun capGapIndex(k: Int) = k - 2

private val CAP_G10_INDEX = capGapIndex(10)
private val CAP_G11_INDEX = capGapIndex(11)

/** Vị trí của `g6..g9` trong danh sách khoảng cách. */
private val CAP_G6_TO_G9_INDICES = capGapIndex(6)..capGapIndex(9)

/** `g11` nhỏ nhất, ms. */
private const val CAP_AFTER_MIN_MS = 45L

/** `g11` lớn nhất, ms. */
private const val CAP_AFTER_MAX_MS = 60L

/** Nốt ngắn tối thiểu phải giữ trước khi nhả sớm được, ms (luật né ColorOS). */
private const val CAP_MIN_SHORT_HOLD_MS = 30L

/** Dư thêm cho nốt ngắn thứ 10 trước khi nốt thứ 11 tới, ms. */
private const val CAP_AFTER_SPARE_MS = 5L

/** Kiểu đoạn chạm trần: nhả sớm, đợi như thường, hoặc đợi lâu nhờ `g10` ngắn. */
private enum class CapKind { SLOW, FAST, FAST_LONG_WAIT }

private enum class GameSegment { SPARSE, HOLD_TOUCH, QUICK_SHORTS_FAST, DOUBLE_HOLD, QUICK_SHORTS_SLOW }

/** Thứ tự xoay vòng các đoạn của Bài 3. */
private val GAME_CYCLE = listOf(
    GameSegment.SPARSE, GameSegment.HOLD_TOUCH, GameSegment.QUICK_SHORTS_FAST, GameSegment.HOLD_TOUCH,
    GameSegment.DOUBLE_HOLD, GameSegment.HOLD_TOUCH, GameSegment.QUICK_SHORTS_SLOW, GameSegment.HOLD_TOUCH,
)

/**
 * Bài 3 "kiểu game" (issue 13): các lần đổi trên [MAX_LANES] làn, sắp theo (`atMs`, `down`, `lane`) như bài 2. Dùng để
 * thử các luật chạm mới trên máy thật, nên xoay vòng các đoạn sau, mỗi đoạn vài giây, lặp lại trong [GAME_DURATION_MS]:
 *
 * 1. **Nốt thưa:** nốt ngắn đơn cách nhau 150–400 ms, làn ngẫu nhiên; khoảng 20% là hợp âm 2 làn.
 * 2. **Giữ cùng chạm** (bốn lần mỗi vòng): một nốt giữ dài 1–5 s; trong lúc giữ, các làn khác (không gồm làn đang giữ) có
 *    nốt ngắn liên tục cách nhau 120–250 ms, thỉnh thoảng hợp âm 2 làn.
 * 3. **Hợp âm 3 làn:** nốt ngắn, cứ 15–25 s một lần, chen vào giữa hai đoạn (không thế chỗ đoạn nào của vòng xoay).
 * 4. **Hai nốt giữ chồng nhau:** hai nốt giữ dài 2–4 s ở hai làn, nốt sau vào trễ 100–300 ms, độ dài hai nốt chênh nhau
 *    không quá 400 ms nên cùng giữ ít nhất 60% độ dài nốt dài hơn; các làn còn lại có nốt ngắn cách nhau 150–250 ms.
 *    Phần lớn đoạn có hai nốt giữ 3–4 s, nên có từ 10 lần nhấn mới lúc cả hai cùng giữ.
 * 5. **Ba ngón sát nhau** (mỗi đoạn lặp hai lần): một nốt giữ 1–1,4 s; 50–250 ms sau đó có hai nốt ngắn ở hai làn khác
 *    nhau và khác làn giữ, cách nhau 20–29 ms (nốt đầu chưa giữ đủ 30 ms khi nốt sau tới) ở một đoạn, 32–45 ms (nốt
 *    đầu đã giữ đủ 30 ms nhưng chưa nhả) ở đoạn kế. Nốt ngắn thứ hai luôn tới khi nốt giữ chưa quá 350 ms tuổi.
 * 6. **Chạm trần** (đề xuất của Tech lead, chen giữa hai đoạn như hợp âm 3 làn, ở đoạn đầu tiên bắt đầu từ các mốc cố
 *    định 40 s, 100 s, 160 s, 220 s; nên seed nào cũng có đúng 2 lần mỗi kiểu, chậm rồi nhanh xen kẽ): một nốt giữ
 *    1,5–2 s; 400 ms sau đó có 11 nốt ngắn liên tiếp, xoay vòng qua 5 làn còn lại, cách nhau 32–45 ms ở một lần và
 *    20–29 ms ở lần kế. Hai đoạn nhanh của kịch bản luân phiên nhau: đoạn thứ nhất có `g10` (khoảng cách nốt ngắn thứ 9 tới
 *    thứ 10) 8–14 ms nên bộ điều khiển đợi 16–22 ms (`30 - g10`) rồi mới ngắt lượt, đoạn thứ hai có `g10` 20–29 ms như
 *    các khoảng khác nên đợi 1–10 ms. Cách chọn `g6..g9` và `g11` ghi ở [GameBuilder.capGaps]. Lần nhấn mới thứ 11 của
 *    lượt chạm trần khi nốt giữ cùng một nốt ngắn đang giữ: kiểu 32–45 ms đi đường nhả sớm nốt ngắn rồi ngắt lượt nốt
 *    giữ, kiểu 20–29 ms đi đường đợi nốt ngắn đủ 30 ms. Xoay qua 5 làn chứ không 2 làn vì nốt ngắn giữ [shortHoldMs]
 *    (50 ms mặc định): 2 làn thì một làn bị nhấn lại chưa tới 40 ms sau khi nhả, hoặc trước khi nhả.
 *
 * Nốt ngắn giữ đúng [shortHoldMs] (mặc định [GAME_SHORT_HOLD_MS]) và mang [PressKind.SHORT]; nốt giữ mang [PressKind.HOLD], dài
 * 1 000–5 000 ms. Cùng một làn nhả rồi nhấn lại cách nhau ít nhất 40 ms. Các đoạn không chồng nhau: đoạn sau bắt đầu
 * khi mọi làn đã nhả. Lần nhấn đầu ở 500 ms, mọi làn nhả trước `GAME_DURATION_MS - 500`. Cùng [seed] và [shortHoldMs] ra
 * cùng kết quả. [shortHoldMs] phải trong [GAME_SHORT_HOLD_MIN_MS]..[GAME_SHORT_HOLD_MAX_MS], không thì ném
 * [IllegalArgumentException]. Khoảng cách 32–45 ms của kiểu chậm ghi ở [slowGapMs].
 */
fun generateGameChanges(seed: Long = GAME_DEFAULT_SEED, shortHoldMs: Long = GAME_SHORT_HOLD_MS): List<LaneChange> {
    require(shortHoldMs in GAME_SHORT_HOLD_MIN_MS..GAME_SHORT_HOLD_MAX_MS) {
        "shortHoldMs must be in $GAME_SHORT_HOLD_MIN_MS..$GAME_SHORT_HOLD_MAX_MS, got $shortHoldMs"
    }
    return GameBuilder(Random(seed), shortHoldMs).build()
}

/** Bài 3 với [seed]: kịch bản [TouchTestPart.GAME] gồm các lần đổi của [generateGameChanges]. Cùng [seed] ra cùng kết quả. */
fun generateGameScenario(seed: Long = GAME_DEFAULT_SEED): Scenario = Scenario(TouchTestPart.GAME, seed, generateGameChanges(seed))

private fun ceilDiv(a: Long, b: Long) = (a + b - 1) / b

private class GameBuilder(private val rnd: Random, private val shortHoldMs: Long) {
    private val slowGap = slowGapMs(shortHoldMs)

    private val changes = ArrayList<LaneChange>(GAME_EXPECTED_CHANGES)

    /** Lúc mỗi làn được nhấn lại (sau lần nhả gần nhất cộng [GAME_RETRIGGER_GAP_MS]). */
    private val freeAt = LongArray(MAX_LANES)

    /**
     * Lần nhấn muộn nhất của một nốt ngắn: nhả sau [shortHoldMs] vẫn trước `GAME_DURATION_MS - 500`, trừ thêm
     * [GAME_RETRIGGER_GAP_MS] cho dư.
     */
    private val limit = GAME_DURATION_MS - GAME_END_MARGIN_MS - shortHoldMs - GAME_RETRIGGER_GAP_MS

    private fun LongRange.pick(): Long = rnd.nextLong(first, last + 1)

    private fun press(lane: Int, at: Long, holdMs: Long, kind: PressKind) {
        changes += LaneChange(at, lane, true, kind)
        changes += LaneChange(at + holdMs, lane, false)
        freeAt[lane] = at + holdMs + GAME_RETRIGGER_GAP_MS
    }

    private fun short(lane: Int, at: Long) = press(lane, at, shortHoldMs, PressKind.SHORT)

    private fun hold(lane: Int, at: Long, holdMs: Long) = press(lane, at, holdMs, PressKind.HOLD)

    private fun freeLanes(at: Long) = (0 until MAX_LANES).filter { freeAt[it] <= at }

    /** [want] nốt ngắn cùng lúc [at] ở các làn rảnh ngẫu nhiên (ít hơn nếu không đủ làn rảnh). */
    private fun chord(at: Long, want: Int) {
        for (lane in freeLanes(at).shuffled(rnd).take(want)) short(lane, at)
    }

    fun build(): List<LaneChange> {
        var t = GAME_START_MS
        var nextTriple = GAME_START_MS + TRIPLE_EVERY_MS.pick()
        var capIndex = 0
        var index = 0
        while (true) {
            val room = limit - t
            // Còn ít chỗ thì chỉ chạy nốt thưa tới hết giờ.
            if (room < GAME_MAX_SEGMENT_MS) {
                sparse(t, room)
                break
            }
            if (t >= nextTriple) {
                chord(t, 3)
                t = freeAt.max() + TRIPLE_AFTER_MS
                nextTriple = t + TRIPLE_EVERY_MS.pick()
                continue
            }
            if (capIndex < CAP_AT_MS.size && t >= CAP_AT_MS[capIndex]) {
                val end = capRun(t, CAP_KINDS[capIndex])
                capIndex++
                t = maxOf(end, freeAt.max()) + GAME_SEGMENT_GAP_MS.pick()
                continue
            }
            val end = when (GAME_CYCLE[index++ % GAME_CYCLE.size]) {
                GameSegment.SPARSE -> sparse(t, room)
                GameSegment.HOLD_TOUCH -> holdTouch(t)
                GameSegment.DOUBLE_HOLD -> doubleHold(t)
                GameSegment.QUICK_SHORTS_FAST -> holdWithTwoQuickShorts(t, QUICK_SHORTS_FAST_GAP_MS)
                GameSegment.QUICK_SHORTS_SLOW -> holdWithTwoQuickShorts(t, slowGap)
            }
            t = maxOf(end, freeAt.max()) + GAME_SEGMENT_GAP_MS.pick()
        }
        return changes.sortedWith(compareBy<LaneChange>({ it.atMs }, { it.down }, { it.lane }))
    }

    /** Nốt thưa từ [start], không quá [room]; trả về lúc kết thúc. */
    private fun sparse(start: Long, room: Long): Long {
        val length = minOf(SPARSE_LENGTH_MS.pick(), room)
        var t = start
        while (t < start + length) {
            chord(t, if (rnd.nextDouble() < SPARSE_CHORD_CHANCE) 2 else 1)
            t += SPARSE_GAP_MS.pick()
        }
        return t
    }

    /** Một nốt giữ, các làn khác có nốt ngắn liên tục trong lúc giữ. */
    private fun holdTouch(start: Long): Long {
        val lane = freeLanes(start).random(rnd)
        val holdMs = GAME_HOLD_MS.pick()
        hold(lane, start, holdMs)
        var t = start + HOLD_TOUCH_FIRST_MS
        while (t + HOLD_TOUCH_LAST_MARGIN_MS <= start + holdMs) {
            chord(t, if (rnd.nextDouble() < HOLD_TOUCH_CHORD_CHANCE) 2 else 1)
            t += HOLD_TOUCH_GAP_MS.pick()
        }
        return start + holdMs
    }

    /** Hai nốt giữ chồng nhau; các làn còn lại có nốt ngắn trong lúc cả hai cùng giữ. */
    private fun doubleHold(start: Long): Long {
        val lanes = freeLanes(start).shuffled(rnd)
        val offset = DOUBLE_OFFSET_MS.pick()
        val first = if (rnd.nextDouble() < DOUBLE_LONG_SHARE) DOUBLE_LONG_HOLD_MS.pick() else DOUBLE_SHORT_HOLD_MS.pick()
        val second = (first + DOUBLE_HOLD_DIFF_MS.pick()).coerceIn(DOUBLE_HOLD_LIMITS_MS)
        val firstEnd = start + first
        val secondEnd = start + offset + second
        hold(lanes[0], start, first)
        hold(lanes[1], start + offset, second)
        val bothEnd = minOf(firstEnd, secondEnd)
        var t = start + offset + DOUBLE_MARGIN_MS
        while (t + DOUBLE_MARGIN_MS <= bothEnd) {
            short(freeLanes(t).random(rnd), t)
            t += DOUBLE_OTHERS_GAP_MS.pick()
        }
        return maxOf(firstEnd, secondEnd)
    }

    /**
     * Khoảng cách `g2..g11` (vị trí k − 2, xem [capGapIndex]) giữa [CAP_SHORTS] nốt ngắn của đoạn chạm trần kiểu [kind].
     *
     * - [CapKind.FAST_LONG_WAIT] lấy `g10` trong [CAP_FAST_WAIT_G10_MS]. Hai nốt cùng làn cách nhau 5 nốt (số làn xoay
     *   vòng là `MAX_LANES - 1`), nên tổng 5 khoảng liên tiếp phải đủ `shortHoldMs + 40` để làn được nhấn lại sau khi nhả;
     *   `g6..g9` lấy từ mức đủ lớn cho hai cửa sổ chứa `g10` ngay cả khi `g10` nhỏ nhất.
     * - `g11` lấy trong `[max(45, w + 35), 60]` ms, với `w` là thời gian đợi của đoạn (`30 - g10` khi `g10 < 30`, ngược
     *   lại 0). Khi phải đợi, nốt thứ 10 chỉ thật sự được nhấn ở `s10 + w`; nó cần giữ đủ 30 ms (cộng 5 ms dư) trước khi
     *   nốt thứ 11 tới thì mới nhả sớm được. Nếu `g11` chỉ 45–60 ms thì lần đợi 22 ms vẫn khiến nốt thứ 11 tới lúc nốt
     *   thứ 10 mới giữ 23 ms, nên phải đặt xuống ngón thứ ba (và nốt giữ vừa nhấn lại cũng tính là vừa đặt xuống).
     */
    private fun capGaps(kind: CapKind): MutableList<Long> {
        val base = if (kind == CapKind.SLOW) slowGap else QUICK_SHORTS_FAST_GAP_MS
        val gaps = MutableList(CAP_SHORTS - 1) { base.pick() }
        if (kind == CapKind.FAST_LONG_WAIT) {
            gaps[CAP_G10_INDEX] = CAP_FAST_WAIT_G10_MS.pick()
            val rotation = MAX_LANES - 1
            val windowMs = shortHoldMs + GAME_RETRIGGER_GAP_MS
            val g6ToG9AtLeastMs = windowMs - CAP_FAST_WAIT_G10_MS.first // g6..g10 = 4 khoảng cộng g10 nhỏ nhất
            val g7ToG9AtLeastMs = g6ToG9AtLeastMs - base.first // g7..g11 = 3 khoảng, g10 nhỏ nhất, g11 nhỏ nhất
            val low = maxOf(
                base.first,
                ceilDiv(g6ToG9AtLeastMs, rotation - 1L),
                ceilDiv(g7ToG9AtLeastMs, rotation - 2L),
            )
            for (i in CAP_G6_TO_G9_INDICES) gaps[i] = (low..base.last).pick()
        }
        val wait = if (gaps[CAP_G10_INDEX] < CAP_MIN_SHORT_HOLD_MS) CAP_MIN_SHORT_HOLD_MS - gaps[CAP_G10_INDEX] else 0L
        gaps[CAP_G11_INDEX] = (maxOf(CAP_AFTER_MIN_MS, wait + CAP_MIN_SHORT_HOLD_MS + CAP_AFTER_SPARE_MS)..CAP_AFTER_MAX_MS).pick()
        return gaps
    }

    /**
     * Đoạn chạm trần từ [start] (mọi làn rảnh): một nốt giữ, rồi [CAP_SHORTS] nốt ngắn cách nhau theo [capGaps] của [kind],
     * xoay vòng qua các làn còn lại; trả về lúc nhả nốt giữ.
     */
    private fun capRun(start: Long, kind: CapKind): Long {
        val lanes = freeLanes(start).shuffled(rnd)
        check(lanes.size == MAX_LANES) { "cap run needs every lane free, got $lanes" }
        val holdMs = CAP_HOLD_MS.pick()
        hold(lanes[0], start, holdMs)
        val others = lanes.drop(1)
        val gaps = capGaps(kind)
        var t = start + CAP_FIRST_SHORT_MS
        for (i in 0 until CAP_SHORTS) {
            short(others[i % others.size], t)
            if (i < gaps.size) t += gaps[i]
        }
        return start + holdMs
    }

    /**
     * Một nốt giữ, rồi hai nốt ngắn ở hai làn khác nhau và khác làn giữ: nốt đầu tới sau nốt giữ [QUICK_SHORTS_FIRST_MS],
     * nốt sau tới sau nốt đầu [gap] (luôn khi nốt đầu còn giữ). Lặp [QUICK_SHORTS_REPEATS] lần; trả về lúc kết thúc.
     */
    private fun holdWithTwoQuickShorts(start: Long, gap: LongRange): Long {
        var t = start
        repeat(QUICK_SHORTS_REPEATS) {
            val lanes = freeLanes(t).shuffled(rnd)
            val holdMs = QUICK_SHORTS_HOLD_MS.pick()
            hold(lanes[0], t, holdMs)
            val first = t + QUICK_SHORTS_FIRST_MS.pick()
            short(lanes[1], first)
            short(lanes[2], first + gap.pick())
            t = maxOf(t + holdMs, freeAt.max()) + QUICK_SHORTS_BETWEEN_MS.pick()
        }
        return t
    }
}
