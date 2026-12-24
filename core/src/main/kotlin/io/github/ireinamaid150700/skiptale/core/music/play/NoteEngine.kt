package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.music.FrameSample
import io.github.ireinamaid150700.skiptale.core.music.LaneGeometry
import kotlin.math.abs

/** Việc của một lệnh chạm có giờ. */
enum class TouchAction {
    /** Nhấn nốt nhấn ([io.github.ireinamaid150700.skiptale.core.touch.PressKind.SHORT]). */
    PRESS_SHORT,

    /** Nhấn đầu nốt giữ ([io.github.ireinamaid150700.skiptale.core.touch.PressKind.HOLD]). */
    PRESS_HOLD,

    RELEASE,

    /** Ngắt thử: ngắt lượt chạm một lần giữa nốt giữ của làn này (chỉ khi đó là ngón duy nhất đang giữ). */
    BREAK_RUN,
}

/**
 * Một lệnh chạm, gửi lúc [atNanos] (cùng đồng hồ với mốc khung). [id] tăng dần trong một lần chơi, dùng để hủy lệnh
 * ([NoteFrame.cancel]); [noteId] là nốt sinh ra lệnh ([SeenNote.id]).
 */
data class TimedTouch(val id: Long, val atNanos: Long, val lane: Int, val action: TouchAction, val noteId: Int)

/** Vì sao một nốt giữ có hoặc không có lần ngắt thử. */
enum class BreakOutcome {
    /**
     * Đã đặt lần ngắt: lúc gần giữa nốt nhất mà không làn nào khác đang giữ (ngắt lượt chỉ gửi được khi nốt giữ là ngón
     * duy nhất, xem `MultiLaneTouchController.breakRun`), cách lúc nhấn và lúc nhả ít nhất [PlayConfig.breakMinGapMs] và
     * sau mốc khung ít nhất [PlayConfig.breakMinLeadMs].
     */
    SCHEDULED,

    /** Nốt giữ dài từ [PlayConfig.breakMinHoldMs] nhưng là nốt thứ lẻ, và không có lượt ngắt nào đang nợ: không ngắt. */
    ODD,

    /** Lúc biết đuôi thì không còn chỗ nào cách lúc nhấn và lúc nhả đủ [PlayConfig.breakMinGapMs]: bỏ. */
    TOO_LATE,

    /**
     * Có chỗ cách lúc nhấn và lúc nhả đủ xa, nhưng suốt chỗ đó luôn có làn khác đang giữ: không ngắt nốt này, lượt ngắt
     * chuyển sang nốt đủ dài kế tiếp (kể cả nốt thứ lẻ), để số lần ngắt của bài vẫn khoảng một nửa số nốt đủ dài.
     */
    NO_GAP,
}

/** Quyết định ngắt thử cho nốt giữ [noteId] (đầu): [holdMs] từ đầu tới đuôi theo lúc tới vạch, [ordinal] thứ tự nốt đủ dài. */
data class BreakDecision(val noteId: Int, val lane: Int, val holdMs: Long, val ordinal: Int, val outcome: BreakOutcome, val atNanos: Long?)

/** Điều bất thường của luật nhận nốt, để ghi log. */
sealed interface NoteAnomaly {
    val noteId: Int

    /** Đuôi tới khi làn không có đầu đang mở (đầu đã bị nhả vì quá [PlayConfig.maxHoldMs]): không gửi gì. */
    data class TailWithoutHead(override val noteId: Int, val lane: Int) : NoteAnomaly

    /** Nốt nhấn tới khi làn còn đầu chưa thấy đuôi: nhả đầu đó ngay trước lần nhấn. */
    data class TapDuringHold(override val noteId: Int, val lane: Int, val headId: Int) : NoteAnomaly

    /** Đầu nốt giữ không thấy đuôi trong [PlayConfig.maxHoldMs]: nhả theo hạn đó. */
    data class HoldTimedOut(override val noteId: Int, val lane: Int) : NoteAnomaly
}

/**
 * Kết quả một khung.
 *
 * @property duplicate khung trùng khung trước ở vùng đọc của cả 6 làn: bị bỏ, các trường khác rỗng trừ [anomalies].
 * @property notes các nốt chốt ở khung này.
 * @property touches lệnh chạm mới.
 * @property cancel mã các lệnh chạm đã gửi trước đó phải hủy (hạn nhả của nốt giữ, khi thấy đuôi).
 * @property speed tốc độ rơi ước được tới khung này, chỉ để cảnh báo và ghi log: lúc tới vạch luôn tính bằng
 *   [PlayConfig.defaultSpeed].
 * @property notesInZone có hoa trong vùng đọc ở khung này.
 */
data class NoteFrame(
    val duplicate: Boolean,
    val notes: List<SeenNote> = emptyList(),
    val touches: List<TimedTouch> = emptyList(),
    val cancel: List<Long> = emptyList(),
    val speed: FallSpeed? = null,
    val notesInZone: Boolean = false,
    val breaks: List<BreakDecision> = emptyList(),
    val anomalies: List<NoteAnomaly> = emptyList(),
)

/**
 * Engine tự chơi (#16): nhận từng [FrameSample] (dải giữa 40 px của mỗi làn, vùng đọc y 509–790 ở khung 1080) và trả lệnh
 * nhấn, nhả có giờ theo mốc của khung.
 *
 * - Bỏ khung trùng: vùng đọc của mọi làn giống hệt khung trước ([NoteFrame.duplicate]).
 * - Nhận hoa ([classifyBlock], [findFlowers]), theo và chốt nốt ([NoteTracker]). Lúc tới vạch tính bằng tốc độ cố định
 *   [PlayConfig.defaultSpeed]. Tốc độ ước trong lúc chơi ([FallSpeedTracker]) chỉ để cảnh báo và ghi log, vì trung vị của nó
 *   dao động 0,619–0,651 trên Lần A, làm lúc tới vạch lệch từ +14 tới −7 ms (Tech lead, #16).
 * - Đặt lịch (#13 mục 2): nhấn = lúc tới vạch − [PlayConfig.touchLatencyMs] + độ lệch; nốt nhấn nhả sau
 *   [PlayConfig.shortHoldMs]; nhả nốt giữ = lúc đuôi tới vạch − [PlayConfig.touchLatencyMs] + độ lệch +
 *   [PlayConfig.tailReleaseExtraMs]. Độ lệch đọc ở mỗi lần đặt lịch, nên đổi giữa chừng có hiệu lực ngay cho nốt chốt sau.
 * - Đầu nốt giữ có sẵn lệnh nhả ở [PlayConfig.maxHoldMs] sau lúc nhấn; thấy đuôi thì hủy lệnh đó và đặt lệnh nhả đúng.
 * - Ngắt thử ([breakTest]): nốt giữ dài từ [PlayConfig.breakMinHoldMs], cứ nốt thứ hai thì một lệnh [TouchAction.BREAK_RUN]
 *   ở giữa lúc nhấn và lúc nhả, cách mỗi đầu ít nhất [PlayConfig.breakMinGapMs]. Đuôi được ước sớm từ các lần nhìn đầu
 *   tiên (trước khi chốt), để kịp ngắt ở giữa các nốt giữ tới khoảng 0,85 giây; nốt dài hơn thì ngắt sớm nhất có thể.
 *
 * Không an toàn khi gọi từ nhiều luồng.
 */
class NoteEngine(
    private val geometry: LaneGeometry,
    private val config: PlayConfig = PlayConfig(),
    private val breakTest: Boolean = false,
) {
    private val lanes = geometry.layout.xs.size
    private val scale = geometry.frameHeight / 1080.0
    private val zoneBlocks = LaneGeometry.READ_ZONE_BLOCKS
    private val tracker = NoteTracker(
        lanes = lanes,
        laneY = geometry.layout.y,
        scale = scale,
        blockTopPx = { geometry.columnTop + geometry.blockStart(it) },
        config = config,
    )
    private val speed = FallSpeedTracker(config)
    private var previousZone: ByteArray? = null
    private var nextTouchId = 1L

    private class Hold(val noteId: Int, val pressAt: Long, val arrival: Long, val timeoutId: Long, val timeoutAt: Long) {
        var breakDecided = false
    }

    private val holds = arrayOfNulls<Hold>(lanes)
    private var eligibleHolds = 0

    /** Số lượt ngắt đã tới (mỗi nốt đủ dài thứ chẵn một lượt) mà chưa đặt được. */
    private var owedBreaks = 0

    /** Khoảng làn [lane] được giữ theo lịch đã đặt, từ [from] tới [to] (ns); đầu nốt giữ chưa có đuôi thì tới hạn nhả. */
    private class Busy(val lane: Int, val from: Long, var to: Long, val holdOf: Int? = null)

    private val busy = ArrayList<Busy>()
    private var lastOffsetMs = 0

    /** Khung [sample]; [offsetMs] là độ lệch đang dùng. */
    fun onFrame(sample: FrameSample, offsetMs: Int): NoteFrame {
        val now = sample.timestampNanos
        lastOffsetMs = offsetMs
        val anomalies = ArrayList<NoteAnomaly>(1)
        // Hạn nhả tính theo thời gian, cả ở khung trùng: thanh nốt giữ dài phủ kín vùng đọc thì mọi khung đều trùng.
        expireHolds(now, anomalies)
        val zone = readZone(sample)
        val previous = previousZone
        if (previous != null && previous.contentEquals(zone)) return NoteFrame(duplicate = true, anomalies = anomalies)
        previousZone = zone
        val touches = ArrayList<TimedTouch>(2)
        val cancel = ArrayList<Long>(1)
        val breaks = ArrayList<BreakDecision>(1)
        val flowers = List(lanes) { lane -> findFlowers(Array(zoneBlocks) { block -> zoneColor(zone, lane, block) }) }
        val v = speed.update(now)
        // Lúc tới vạch luôn tính bằng tốc độ mặc định; giá trị ước chỉ để cảnh báo và ghi log (Tech lead, #16).
        val notes = tracker.onFrame(now, flowers, config.defaultSpeed)
        for (note in notes) {
            speed.offer(note, now)
            schedule(note, offsetMs, now, touches, cancel, breaks, anomalies)
        }
        if (breakTest) planBreaks(offsetMs, now, touches, breaks)
        return NoteFrame(
            duplicate = false,
            notes = notes,
            touches = touches,
            cancel = cancel,
            speed = v,
            notesInZone = tracker.notesInZone,
            breaks = breaks,
            anomalies = anomalies,
        )
    }

    private fun schedule(
        note: SeenNote,
        offsetMs: Int,
        now: Long,
        touches: MutableList<TimedTouch>,
        cancel: MutableList<Long>,
        breaks: MutableList<BreakDecision>,
        anomalies: MutableList<NoteAnomaly>,
    ) {
        val lane = note.lane
        val pressAt = note.arrivalNanos + (offsetMs - config.touchLatencyMs) * NS_PER_MS
        when (note.kind) {
            NoteKind.TAP -> {
                holds[lane]?.let { head ->
                    anomalies += NoteAnomaly.TapDuringHold(note.id, lane, head.noteId)
                    cancel += head.timeoutId
                    val released = maxOf(head.pressAt + NS_PER_MS, pressAt - TAP_AFTER_HOLD_NS)
                    touches += touch(released, lane, TouchAction.RELEASE, head.noteId)
                    endBusy(head.noteId, released)
                    holds[lane] = null
                }
                touches += touch(pressAt, lane, TouchAction.PRESS_SHORT, note.id)
                touches += touch(pressAt + config.shortHoldMs * NS_PER_MS, lane, TouchAction.RELEASE, note.id)
                busy += Busy(lane, pressAt, pressAt + config.shortHoldMs * NS_PER_MS)
            }
            NoteKind.HOLD_HEAD -> {
                touches += touch(pressAt, lane, TouchAction.PRESS_HOLD, note.id)
                val timeoutAt = pressAt + config.maxHoldMs * NS_PER_MS
                val timeout = touch(timeoutAt, lane, TouchAction.RELEASE, note.id)
                touches += timeout
                holds[lane] = Hold(note.id, pressAt, note.arrivalNanos, timeout.id, timeoutAt)
                busy += Busy(lane, pressAt, timeoutAt, holdOf = note.id)
            }
            NoteKind.HOLD_TAIL -> {
                val head = holds[lane]
                if (head == null) {
                    anomalies += NoteAnomaly.TailWithoutHead(note.id, lane)
                    return
                }
                holds[lane] = null
                cancel += head.timeoutId
                val releaseAt = maxOf(head.pressAt + config.shortHoldMs * NS_PER_MS, releaseAt(note.arrivalNanos, offsetMs))
                touches += touch(releaseAt, lane, TouchAction.RELEASE, note.id)
                endBusy(head.noteId, releaseAt)
                if (breakTest && !head.breakDecided) decideBreak(head, lane, note.arrivalNanos, releaseAt, now, touches, breaks)
            }
        }
    }

    private fun releaseAt(tailArrival: Long, offsetMs: Int): Long =
        tailArrival + (offsetMs - config.touchLatencyMs + config.tailReleaseExtraMs) * NS_PER_MS

    /** Nốt giữ đang mở mà đuôi đã có lần nhìn (chưa chốt): quyết định ngắt thử theo lúc đuôi ước tới giờ. */
    private fun planBreaks(offsetMs: Int, now: Long, touches: MutableList<TimedTouch>, breaks: MutableList<BreakDecision>) {
        for (lane in 0 until lanes) {
            val head = holds[lane] ?: continue
            if (head.breakDecided) continue
            val tail = tracker.openNotes(lane).firstOrNull {
                it.pink && it.sightings >= TAIL_MIN_SIGHTINGS && it.arrivalNanos - head.arrival > config.groupMs * NS_PER_MS
            } ?: continue
            decideBreak(head, lane, tail.arrivalNanos, releaseAt(tail.arrivalNanos, offsetMs), now, touches, breaks)
        }
    }

    private fun decideBreak(
        head: Hold,
        lane: Int,
        tailArrival: Long,
        releaseAt: Long,
        now: Long,
        touches: MutableList<TimedTouch>,
        breaks: MutableList<BreakDecision>,
    ) {
        head.breakDecided = true
        val holdMs = (tailArrival - head.arrival) / NS_PER_MS
        if (holdMs < config.breakMinHoldMs) return
        val ordinal = ++eligibleHolds
        if (ordinal % 2 == 0) owedBreaks++
        if (owedBreaks == 0) {
            breaks += BreakDecision(head.noteId, lane, holdMs, ordinal, BreakOutcome.ODD, null)
            return
        }
        val gap = config.breakMinGapMs * NS_PER_MS
        val from = maxOf(head.pressAt + gap, now + config.breakMinLeadMs * NS_PER_MS)
        val to = releaseAt - gap
        if (from > to) {
            breaks += BreakDecision(head.noteId, lane, holdMs, ordinal, BreakOutcome.TOO_LATE, null)
            return
        }
        val at = freePoint(lane, from, to, (head.pressAt + releaseAt) / 2, now)
        if (at == null) {
            breaks += BreakDecision(head.noteId, lane, holdMs, ordinal, BreakOutcome.NO_GAP, null)
            return
        }
        owedBreaks--
        touches += touch(at, lane, TouchAction.BREAK_RUN, head.noteId)
        breaks += BreakDecision(head.noteId, lane, holdMs, ordinal, BreakOutcome.SCHEDULED, at)
    }

    /**
     * Lúc trong `[from, to]` gần [mid] nhất mà không làn nào khác [lane] đang giữ, cách mỗi khoảng giữ của làn khác ít nhất
     * [BREAK_CLEAR_NS]; `null` khi không có. Tính cả các nốt đã thấy mà chưa chốt của làn khác (ước lúc nhấn từ lúc tới vạch
     * đang ước): nốt nào tới vạch trước đuôi thì lúc này đã nằm trong vùng đọc hoặc đã chốt. Hoa hồng chưa chốt không phải
     * đuôi của nốt giữ đang mở thì coi là đầu, giữ tới hết khoảng.
     */
    private fun freePoint(lane: Int, from: Long, to: Long, mid: Long, now: Long): Long? {
        busy.removeAll { it.to < now - BUSY_KEEP_NS }
        val blocked = ArrayList<LongArray>()
        for (b in busy) if (b.lane != lane) blocked += longArrayOf(b.from - BREAK_CLEAR_NS, b.to + BREAK_CLEAR_NS)
        val pressShift = (lastOffsetMs - config.touchLatencyMs) * NS_PER_MS
        for (other in 0 until lanes) {
            if (other == lane) continue
            for (open in tracker.openNotes(other)) {
                val press = open.arrivalNanos + pressShift
                val end = when {
                    !open.pink -> press + config.shortHoldMs * NS_PER_MS
                    holds[other] != null -> continue // đuôi của nốt giữ đang mở: khoảng giữ đã có trong busy
                    else -> Long.MAX_VALUE / 2
                }
                blocked += longArrayOf(press - BREAK_CLEAR_NS, end + BREAK_CLEAR_NS)
            }
        }
        // Các điểm ứng viên: mid, và hai mép của mỗi khoảng bị chặn; lấy điểm tự do gần mid nhất.
        val candidates = ArrayList<Long>()
        candidates += mid.coerceIn(from, to)
        for (b in blocked) {
            candidates += (b[0] - 1).coerceIn(from, to)
            candidates += (b[1] + 1).coerceIn(from, to)
        }
        return candidates.filter { c -> blocked.none { c >= it[0] && c <= it[1] } }.minByOrNull { abs(it - mid) }
    }

    private fun endBusy(headId: Int, at: Long) {
        busy.lastOrNull { it.holdOf == headId }?.to = at
    }

    /** Đầu nốt giữ đã quá hạn nhả mà chưa thấy đuôi: lệnh nhả theo hạn đã chạy, coi làn đã nhả. */
    private fun expireHolds(now: Long, anomalies: MutableList<NoteAnomaly>) {
        for (lane in 0 until lanes) {
            val head = holds[lane] ?: continue
            if (now >= head.timeoutAt) {
                anomalies += NoteAnomaly.HoldTimedOut(head.noteId, lane)
                holds[lane] = null
            }
        }
    }

    private fun touch(at: Long, lane: Int, action: TouchAction, noteId: Int) = TimedTouch(nextTouchId++, at, lane, action, noteId)

    /** R, G, B của dải giữa ở [zoneBlocks] khối đầu cột của mọi làn, theo làn rồi khối. */
    private fun readZone(sample: FrameSample): ByteArray {
        val out = ByteArray(lanes * zoneBlocks * 3)
        var i = 0
        for (lane in 0 until lanes) for (block in 0 until zoneBlocks) for (c in 0..2) {
            out[i++] = sample.core(lane, block, c).toByte()
        }
        return out
    }

    private fun zoneColor(zone: ByteArray, lane: Int, block: Int): BlockColor {
        val i = (lane * zoneBlocks + block) * 3
        return classifyBlock(zone[i].toInt() and 0xFF, zone[i + 1].toInt() and 0xFF, zone[i + 2].toInt() and 0xFF)
    }

    private companion object {
        const val NS_PER_MS = 1_000_000L

        /** Nốt nhấn tới khi làn còn giữ: nhả đầu chừng này trước lần nhấn. */
        const val TAP_AFTER_HOLD_NS = 10 * NS_PER_MS

        /** Đuôi cần chừng này lần nhìn để ước sớm cho ngắt thử. */
        const val TAIL_MIN_SIGHTINGS = 2

        /**
         * Lần ngắt thử cách khoảng giữ của làn khác ít nhất chừng này: bộ điều khiển gom lô 4 ms và gửi lần lượt từng cử
         * chỉ, nên lần ngắt có thể đi sớm hay muộn vài ms so với giờ đặt.
         */
        const val BREAK_CLEAR_NS = 20 * NS_PER_MS

        /** Giữ khoảng giữ đã qua thêm chừng này để còn so với lần ngắt đặt ngay sau đó. */
        const val BUSY_KEEP_NS = 1_000 * NS_PER_MS
    }
}
