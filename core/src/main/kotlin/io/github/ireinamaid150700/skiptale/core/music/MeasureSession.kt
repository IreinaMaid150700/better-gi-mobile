package io.github.ireinamaid150700.skiptale.core.music

import kotlin.math.abs
import kotlin.math.max

/** Giai đoạn của một lần đo 千音雅集. */
enum class MeasurePhase {
    /** Đang tìm 6 làn và vạch trên các khung đầu. */
    FINDING_LANES,

    /** Đang chạm thử lúc đếm ngược. */
    PROBING,

    /** Đang ghi, không chạm gì. */
    RECORDING,
}

/**
 * Các mốc thời gian và ngưỡng của một lần đo (issue #13, định dạng chốt với Tech lead ngày 2026-12-22).
 *
 * @property probeHoldsMs các mức thời gian giữ khi chạm thử; mỗi mức chạm mọi làn một lần, theo cặp làn ở [probePairs].
 *   Các lần chạm xếp thành từng vòng, mỗi vòng thử đủ các mức theo thứ tự này, mỗi mức một cặp làn khác nhau. Vì vậy
 *   nếu hết giờ chạm thử giữa chừng (làn không sáng thì mỗi lần tốn [probeTimeoutMs] + [probeGapMs]), mức nào cũng đã
 *   được thử.
 * @property probePairs các cặp làn chạm cùng lúc, cách xa nhau để ánh sáng của làn này không lẫn sang làn kia. Mỗi lần
 *   chỉ 2 ngón, nên không chạm tới cử chỉ ba ngón của ColorOS.
 * @property columnWindowsMs các cửa sổ ghi cột thô, tính từ lúc bắt đầu ghi: mỗi cửa sổ `[bắt đầu, bắt đầu + dài)`.
 *   Trong cửa sổ lấy 1 khung mỗi [columnEvery] khung, và thêm một đợt [columnBurstMs] lấy đủ mọi khung, bắt đầu ở
 *   [columnBurstOffsetMs] tính từ đầu cửa sổ.
 */
data class MeasureConfig(
    val findTimeoutMs: Long = 2_000,
    val baselineFrames: Int = 3,
    val probeHoldsMs: List<Long> = listOf(50, 30, 20),
    val probePairs: List<List<Int>> = listOf(listOf(0, 3), listOf(1, 4), listOf(2, 5)),
    val probeTimeoutMs: Long = 400,
    val probeGapMs: Long = 150,
    val probeMaxMs: Long = 3_500,
    val litDelta: Int = 35,
    val noteDelta: Float = 60f,
    val visibleDotMin: Int = 180,
    val visibleLanesMin: Int = 4,
    val lanesGoneMs: Long = 5_000,
    val timeLimitMs: Long = 600_000,
    val fullFrameEveryMs: Long = 10_000,
    val columnWindowsMs: List<LongRange> = listOf(15_000L until 30_000L, 60_000L until 75_000L),
    val columnEvery: Int = 8,
    val columnBurstOffsetMs: Long = 7_000,
    val columnBurstMs: Long = 1_000,
)

/** Việc phần Android phải làm sau mỗi lần gọi [MeasureSession]. */
sealed interface MeasureAction {
    data class PhaseChanged(val phase: MeasurePhase) : MeasureAction

    /** Đã tìm thấy làn trên khung vừa nhận: ghi vị trí làn và lưu khung này (đã che UID). */
    data class LanesFound(val layout: LaneLayout) : MeasureAction

    /**
     * Gửi một cử chỉ chạm thử: chạm cùng lúc các làn [lanes], giữ [holdMs] ms. Báo kết quả qua
     * [MeasureSession.onTapResult] với [probeId].
     */
    data class Tap(val probeId: Int, val lanes: List<Int>, val holdMs: Long) : MeasureAction

    /** Số đọc của khung vừa nhận, ghi vào log mỗi khung. */
    data class Sample(val sample: FrameSample) : MeasureAction

    /**
     * Chép cột thô của khung vừa nhận. [window] là chỉ số cửa sổ trong [MeasureConfig.columnWindowsMs]; [burst] = trong
     * đợt lấy đủ mọi khung.
     */
    data class SaveColumns(val window: Int, val burst: Boolean) : MeasureAction

    /** Lưu khung vừa nhận (đã che UID), [tag] dùng làm tên file. */
    data class SaveFullFrame(val tag: String) : MeasureAction

    /** Một lần chạm thử đã có kết quả cho từng làn. */
    data class ProbeDone(val results: List<ProbeResult>) : MeasureAction

    /**
     * Đã lấy đủ một lượt nền. [maxDelta] là độ chuyển động của nửa trên cột trong lượt nền này (xem
     * [MeasureSession]); [moving] = lớn hơn [MeasureConfig.noteDelta], khi đó nền được lấy lại. Ghi vào log để chỉnh
     * ngưỡng.
     */
    data class BaselineChecked(val maxDelta: Float, val moving: Boolean) : MeasureAction

    /** Nửa trên của cột vẫn chuyển động tới khi hết giờ chạm thử (bài đang chạy): bỏ chạm thử, chuyển sang ghi. */
    data object ProbesSkipped : MeasureAction

    /** Lần đo kết thúc. [miss] chỉ có khi [reason] là [MeasureStopReason.NO_LANES]. */
    data class Stopped(val reason: MeasureStopReason, val miss: LaneMiss?) : MeasureAction
}

/**
 * Phiên đo 千音雅集 (PR A, issue #14), Kotlin thuần: nhận khung và nhịp đồng hồ, trả việc cần làm. Không chạm gì sau
 * giai đoạn chạm thử.
 *
 * Trình tự:
 * 1. [MeasurePhase.FINDING_LANES]: tìm làn trên từng khung ([findLanes]). Quá [MeasureConfig.findTimeoutMs] mà chưa
 *    thấy thì dừng với [MeasureStopReason.NO_LANES].
 * 2. [MeasurePhase.PROBING]: lấy nền của vành quanh chấm và của cột trong [MeasureConfig.baselineFrames] khung. Nếu
 *    nửa trên của cột chuyển động giữa các khung nền (nốt đang rơi, lửa đổi màu, hiệu ứng đếm ngược...), thì lấy lại
 *    nền trên các khung kế tiếp, tới khi yên. Mỗi lượt nền báo độ chuyển động ([MeasureAction.BaselineChecked]). Hết
 *    [MeasureConfig.probeMaxMs] mà nền chưa yên (bài đã chạy, ví dụ chủ chạm nút nổi giữa bài) thì bỏ chạm thử
 *    ([MeasureAction.ProbesSkipped]) và ghi luôn. Có nền rồi thì chạm thử từng cặp làn với từng mức giữ. Một lần chạm
 *    có kết quả khi mọi làn của nó sáng xanh (độ xanh của vành tăng ít nhất [MeasureConfig.litDelta] so với nền) hoặc
 *    quá [MeasureConfig.probeTimeoutMs]. Thời gian một vòng là từ lúc gửi tới mốc của khung đầu tiên thấy sáng. Không
 *    bắt đầu lần chạm mới khi còn chưa tới [MeasureConfig.probeTimeoutMs] trước hạn [MeasureConfig.probeMaxMs], để lần
 *    chạm nào cũng chờ đủ. Giai đoạn này kết thúc khi chạm xong, khi tới hạn đó, hoặc khi thấy nốt xuất hiện ở nửa trên
 *    của cột (bài sắp bắt đầu).
 * 3. [MeasurePhase.RECORDING]: chỉ ghi. Cột thô theo [MeasureConfig.columnWindowsMs], khung đầy đủ mỗi
 *    [MeasureConfig.fullFrameEveryMs].
 *
 * Từ lúc thấy làn, mỗi khung trả một [MeasureAction.Sample]. Lần đo tự dừng khi không còn thấy làn (ít hơn
 * [MeasureConfig.visibleLanesMin] tâm chấm sáng) quá [MeasureConfig.lanesGoneMs], hoặc đủ [MeasureConfig.timeLimitMs].
 * Màn hình đứng yên thì không có khung mới, nên phần Android phải gọi [onTick] đều đặn để các mốc này vẫn chạy.
 *
 * Mọi mốc quyết định dùng [nowNanos] (đồng hồ đơn điệu); mốc của khung chỉ dùng cho thời gian một vòng và số đọc.
 * Không an toàn khi gọi từ nhiều luồng.
 */
class MeasureSession(
    private val nowNanos: () -> Long,
    val config: MeasureConfig = MeasureConfig(),
) {
    var phase: MeasurePhase = MeasurePhase.FINDING_LANES
        private set
    var layout: LaneLayout? = null
        private set
    var stopped: MeasureAction.Stopped? = null
        private set

    private val _probes = ArrayList<ProbeResult>()
    val probes: List<ProbeResult> get() = _probes

    /** Đã bỏ chạm thử vì nền không yên tới khi hết giờ chạm thử (xem [MeasureAction.ProbesSkipped]). */
    var probesSkipped = false
        private set

    private var startedAt = 0L
    private var lastMiss: LaneMiss? = null
    private var sampler: FrameSampler? = null
    private var lastLanesSeenAt = 0L

    // Chạm thử
    private var lanesFoundAt = 0L
    private val baselineBlue = ArrayList<IntArray>()
    private val baselineSamples = ArrayList<FrameSample>()
    private var ringBase: IntArray? = null
    /** Nền của dải giữa mỗi cột: `[làn][khối * 3 + kênh]`. */
    private var columnBase: List<FloatArray>? = null
    private val plan = ArrayDeque<Pair<List<Int>, Long>>()
    private var nextProbeId = 1
    private var nextProbeAt = 0L
    private var pending: PendingProbe? = null

    // Ghi
    private var recordingAt = 0L
    private var nextFullFrameAt = 0L
    private var windowFrame = IntArray(config.columnWindowsMs.size)

    private class PendingProbe(val id: Int, val lanes: List<Int>, val holdMs: Long, val sentAt: Long) {
        val litAt = HashMap<Int, Long>()
        var accepted: Boolean? = null
    }

    fun start() {
        startedAt = nowNanos()
    }

    fun onFrame(frame: RgbaFrame): List<MeasureAction> {
        if (stopped != null) return emptyList()
        val out = ArrayList<MeasureAction>()
        val now = nowNanos()
        if (phase == MeasurePhase.FINDING_LANES) {
            when (val search = findLanes(frame)) {
                is LaneSearch.NotFound -> {
                    lastMiss = search.miss
                    checkClock(now, out)
                    return out
                }
                is LaneSearch.Found -> {
                    layout = search.layout
                    sampler = FrameSampler(LaneGeometry(search.layout, frame.width, frame.height))
                    lanesFoundAt = now
                    lastLanesSeenAt = now
                    planProbes()
                    phase = MeasurePhase.PROBING
                    out += MeasureAction.LanesFound(search.layout)
                    out += MeasureAction.PhaseChanged(MeasurePhase.PROBING)
                }
            }
        }
        val sample = requireNotNull(sampler).sample(frame)
        out += MeasureAction.Sample(sample)
        if (lanesVisible(sample)) lastLanesSeenAt = now
        when (phase) {
            MeasurePhase.PROBING -> probe(sample, now, out)
            MeasurePhase.RECORDING -> record(now, out)
            MeasurePhase.FINDING_LANES -> Unit
        }
        checkClock(now, out)
        return out
    }

    /** Kết quả của cử chỉ chạm thử [probeId]: [accepted] = hệ thống tiêm xong (không bị từ chối hay hủy). */
    fun onTapResult(probeId: Int, accepted: Boolean) {
        val p = pending ?: return
        if (p.id == probeId) p.accepted = accepted
    }

    /** Gọi đều đặn (khoảng mỗi 500 ms) để các mốc dừng vẫn chạy khi không có khung mới. */
    fun onTick(): List<MeasureAction> {
        if (stopped != null) return emptyList()
        val out = ArrayList<MeasureAction>()
        checkClock(nowNanos(), out)
        return out
    }

    /** Dừng vì [reason] (chủ chạm nút nổi, mất quyền...). Đã dừng thì không làm gì. */
    fun stop(reason: MeasureStopReason): List<MeasureAction> {
        if (stopped != null) return emptyList()
        val out = ArrayList<MeasureAction>()
        finish(reason, out)
        return out
    }

    private fun lanesVisible(sample: FrameSample): Boolean {
        val lanes = layout?.xs?.size ?: return false
        return (0 until lanes).count { sample.dotMin(it) >= config.visibleDotMin } >= config.visibleLanesMin
    }

    private fun blueness(sample: FrameSample, lanes: Int) = IntArray(lanes) {
        max(sample.blueness(it, outer = false), sample.blueness(it, outer = true))
    }

    private fun probe(sample: FrameSample, now: Long, out: MutableList<MeasureAction>) {
        val lanes = requireNotNull(layout).xs.size
        if (ringBase == null) {
            if (probeTimeUp(now)) {
                probesSkipped = true
                plan.clear()
                out += MeasureAction.ProbesSkipped
                beginRecording(now, out)
                return
            }
            baselineBlue += blueness(sample, lanes)
            baselineSamples += sample
            if (baselineBlue.size < config.baselineFrames) return
            val movement = upperColumnMovement(baselineSamples, lanes)
            val moving = movement > config.noteDelta
            out += MeasureAction.BaselineChecked(movement, moving)
            if (moving) {
                baselineBlue.clear()
                baselineSamples.clear()
                return
            }
            ringBase = IntArray(lanes) { lane -> baselineBlue.sumOf { it[lane] } / baselineBlue.size }
            columnBase = List(lanes) { lane ->
                FloatArray(LaneGeometry.PROFILE_BLOCKS * 3) { i ->
                    baselineSamples.map { it.core(lane, i / 3, i % 3) }.average().toFloat()
                }
            }
            nextProbeAt = now
        }
        pending?.let { p ->
            val blue = blueness(sample, lanes)
            val base = requireNotNull(ringBase)
            for (lane in p.lanes) {
                if (lane !in p.litAt && sample.timestampNanos > p.sentAt && blue[lane] - base[lane] >= config.litDelta) {
                    p.litAt[lane] = sample.timestampNanos
                }
            }
            val allLit = p.litAt.size == p.lanes.size
            if (allLit || now - p.sentAt > config.probeTimeoutMs * NS_PER_MS) {
                resolvePending(out)
                nextProbeAt = now + config.probeGapMs * NS_PER_MS
            }
        }
        val notesComing = notesInUpperColumns(sample, lanes)
        val noTimeForNext = pending == null &&
            lanesFoundAt + config.probeMaxMs * NS_PER_MS - now < config.probeTimeoutMs * NS_PER_MS
        if (notesComing || probeTimeUp(now) || noTimeForNext || (plan.isEmpty() && pending == null)) {
            resolvePending(out)
            beginRecording(now, out)
            return
        }
        if (pending == null && now >= nextProbeAt) {
            val (pair, hold) = plan.removeFirst()
            val usable = pair.filter { it < lanes }
            val p = PendingProbe(nextProbeId++, usable, hold, nowNanos())
            pending = p
            out += MeasureAction.Tap(p.id, usable, hold)
        }
    }

    private fun resolvePending(out: MutableList<MeasureAction>) {
        val p = pending ?: return
        pending = null
        val accepted = p.accepted ?: true
        val results = p.lanes.map { lane ->
            val lit = p.litAt[lane]
            ProbeResult(lane, p.holdMs, accepted, lit?.let { (it - p.sentAt) / NS_PER_MS.toDouble() })
        }
        _probes += results
        out += MeasureAction.ProbeDone(results)
    }

    /**
     * Xếp lịch chạm thử thành từng vòng: vòng `r` chạm mức thứ `i` của [MeasureConfig.probeHoldsMs] trên cặp làn thứ
     * `(i + r) mod số cặp`. Sau đủ số vòng bằng số cặp, mọi cặp đã được chạm với mọi mức đúng một lần.
     */
    private fun planProbes() {
        val pairs = config.probePairs
        if (pairs.isEmpty()) return
        for (round in pairs.indices) {
            config.probeHoldsMs.forEachIndexed { i, hold -> plan.addLast(pairs[(i + round) % pairs.size] to hold) }
        }
    }

    private fun probeTimeUp(now: Long) = now - lanesFoundAt > config.probeMaxMs * NS_PER_MS

    /**
     * Độ chuyển động của nửa trên cột giữa các khung nền. Mỗi khối của dải giữa lấy kênh màu chênh nhiều nhất giữa khung
     * sáng nhất và tối nhất; kết quả là số lớn nhất, trên mọi làn và mọi cặp khối liền nhau, của số nhỏ hơn trong cặp.
     * Lớn hơn [MeasureConfig.noteDelta] nghĩa là có hai khối liền nhau cùng đổi hơn ngưỡng. Cảnh đếm ngược đứng yên cho
     * 0; nốt đang rơi thì dời vài khối mỗi khung.
     */
    private fun upperColumnMovement(samples: List<FrameSample>, lanes: Int): Float {
        if (samples.size < 2) return 0f
        val upper = LaneGeometry.PROFILE_BLOCKS / 2
        var movement = 0f
        for (lane in 0 until lanes) {
            val spread = FloatArray(upper) { b ->
                (0..2).maxOf { c ->
                    val values = samples.map { it.core(lane, b, c) }
                    values.max() - values.min()
                }.toFloat()
            }
            for (b in 1 until upper) movement = max(movement, minOf(spread[b - 1], spread[b]))
        }
        return movement
    }

    /**
     * Có nốt ở nửa trên của cột: hai khối liền nhau của dải giữa một làn có một kênh màu lệch khỏi nền hơn
     * [MeasureConfig.noteDelta]. Xét từng kênh chứ không xét độ sáng, vì hoa vàng và nền lửa cam sáng gần bằng nhau.
     */
    private fun notesInUpperColumns(sample: FrameSample, lanes: Int): Boolean {
        val base = columnBase ?: return false
        val upper = LaneGeometry.PROFILE_BLOCKS / 2
        for (lane in 0 until lanes) {
            var run = 0
            for (b in 0 until upper) {
                val differs = (0..2).any { c -> abs(sample.core(lane, b, c) - base[lane][b * 3 + c]) > config.noteDelta }
                run = if (differs) run + 1 else 0
                if (run >= 2) return true
            }
        }
        return false
    }

    private fun beginRecording(now: Long, out: MutableList<MeasureAction>) {
        phase = MeasurePhase.RECORDING
        recordingAt = now
        nextFullFrameAt = now + config.fullFrameEveryMs * NS_PER_MS
        out += MeasureAction.PhaseChanged(MeasurePhase.RECORDING)
    }

    private fun record(now: Long, out: MutableList<MeasureAction>) {
        val sinceMs = (now - recordingAt) / NS_PER_MS
        config.columnWindowsMs.forEachIndexed { i, window ->
            if (sinceMs !in window) return@forEachIndexed
            val inWindow = sinceMs - window.first
            val burst = inWindow >= config.columnBurstOffsetMs && inWindow < config.columnBurstOffsetMs + config.columnBurstMs
            if (burst || windowFrame[i] % config.columnEvery == 0) out += MeasureAction.SaveColumns(i, burst)
            windowFrame[i]++
        }
        if (now >= nextFullFrameAt) {
            out += MeasureAction.SaveFullFrame("t${(now - recordingAt) / (1_000 * NS_PER_MS)}s")
            nextFullFrameAt += config.fullFrameEveryMs * NS_PER_MS
        }
    }

    private fun checkClock(now: Long, out: MutableList<MeasureAction>) {
        if (stopped != null) return
        val reason = when {
            phase == MeasurePhase.FINDING_LANES && now - startedAt > config.findTimeoutMs * NS_PER_MS -> MeasureStopReason.NO_LANES
            now - startedAt >= config.timeLimitMs * NS_PER_MS -> MeasureStopReason.TIME_LIMIT
            phase != MeasurePhase.FINDING_LANES && now - lastLanesSeenAt > config.lanesGoneMs * NS_PER_MS -> MeasureStopReason.LANES_GONE
            else -> return
        }
        finish(reason, out)
    }

    private fun finish(reason: MeasureStopReason, out: MutableList<MeasureAction>) {
        resolvePending(out)
        val miss = if (reason == MeasureStopReason.NO_LANES) lastMiss ?: LaneMiss.NOT_ENOUGH_DOTS else null
        val s = MeasureAction.Stopped(reason, miss)
        stopped = s
        out += s
    }

    private companion object {
        const val NS_PER_MS = 1_000_000L
    }
}
