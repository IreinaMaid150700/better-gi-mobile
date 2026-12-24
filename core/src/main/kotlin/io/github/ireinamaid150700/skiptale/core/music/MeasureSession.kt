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
 * @property baselineStillMs nền chỉ được nhận khi nửa trên cột yên liên tục chừng này ms. Phải lâu hơn thời gian một
 *   nốt đi qua nửa trên cột (khoảng 290 ms), để quãng hở giữa hai nốt khi bài đang chạy không bị nhận nhầm là nền.
 * @property probeSameLaneGapMs hai lần chạm thử vào cùng một làn cách nhau (tính từ lúc gửi) ít nhất chừng này ms: game cần
 *   thời gian để ánh sáng của lần trước tắt, nếu không vành trong còn sáng sẽ lẫn vào lần sau.
 * @property notCountdownFrames số khung khác nhau liên tiếp (bỏ khung trùng) thấy combo ẩn hoặc lớn hơn 0 trước lần chạm đầu
 *   thì bỏ chạm thử ([ProbeSkipReason.NOT_COUNTDOWN]). Một khung đọc sai (chữ số bị che, nhãn bị che) không được làm mất cả lần
 *   đo, còn bài đã chạy thì combo ẩn hay lớn hơn 0 ở mọi khung nên ba khung (khoảng 30 ms) là đủ chắc. `Value(0)` xen giữa
 *   thì đếm lại; `NoLabel` và `Unreadable` chỉ hoãn lần chạm, không tính.
 * @property fallSteps số bước dời xuống liền nhau ở một làn để coi là có nốt rơi ([NoteFallDetector]).
 * @property columnWindowsMs các cửa sổ ghi cột thô, tính từ lúc bắt đầu ghi: mỗi cửa sổ `[bắt đầu, bắt đầu + dài)`.
 *   Mọi khung trong cửa sổ được đưa cho ngân sách ảnh, và ngân sách chọn khung nào được lưu theo [columnPlan]: một đợt
 *   [columnBurstFrames] khung liền nhau bắt đầu ở [columnBurstOffsetMs] tính từ đầu cửa sổ, và các khung thưa cách
 *   nhau ít nhất [columnSparseMinGapMs].
 */
data class MeasureConfig(
    val findTimeoutMs: Long = 2_000,
    val baselineStillMs: Long = 400,
    val fallSteps: Int = 3,
    val probeHoldsMs: List<Long> = listOf(50, 30, 20),
    val probePairs: List<List<Int>> = listOf(listOf(0, 3), listOf(1, 4), listOf(2, 5)),
    val probeTimeoutMs: Long = 400,
    val probeGapMs: Long = 150,
    val probeSameLaneGapMs: Long = 400,
    val notCountdownFrames: Int = 3,
    val probeMaxMs: Long = 3_500,
    val noteDelta: Float = 60f,
    val visibleDotMin: Int = 180,
    val visibleLanesMin: Int = 4,
    val lanesGoneMs: Long = 5_000,
    val timeLimitMs: Long = 600_000,
    val fullFrameEveryMs: Long = 10_000,
    val columnWindowsMs: List<LongRange> = listOf(15_000L until 30_000L, 60_000L until 75_000L),
    val columnSparseMinGapMs: Long = 125,
    val columnBurstOffsetMs: Long = 7_000,
    val columnBurstFrames: Int = 60,
) {
    /** Cách ngân sách ảnh chọn khung cột trong mỗi cửa sổ. */
    fun columnPlan() = ColumnPlan(
        windowsMs = columnWindowsMs.map { it.last - it.first + 1 },
        burstFrames = columnBurstFrames,
        sparseMinGapMs = columnSparseMinGapMs,
    )
}

/**
 * Vì sao chạm thử kết thúc sớm: trước lần chạm đầu ([MeasureAction.ProbesSkipped]), hoặc giữa một lần chạm
 * ([ProbeResult.abortedBy]).
 */
enum class ProbeSkipReason {
    /** Bộ dò nốt rơi thấy nốt dời xuống qua nhiều khung liền ở nửa trên một cột: bài đã chạy. */
    NOTES_FALLING,

    /**
     * Nửa trên cột lệch khỏi nền đã lấy (hai khối liền nhau đổi hơn [MeasureConfig.noteDelta]) mà bộ dò nốt rơi chưa thấy
     * nốt rơi: có thể nốt vừa vào cột, hoặc nền đổi (lửa, ánh sáng cảnh). Không phân biệt được hai trường hợp.
     */
    COLUMNS_CHANGED,

    /** Nửa trên cột không lần nào yên đủ [MeasureConfig.baselineStillMs] trước khi hết giờ chạm thử. */
    NEVER_STILL,

    /** Nền yên quá muộn, không còn đủ thời gian cho một lần chạm thử. */
    NO_TIME_LEFT,

    /**
     * Chưa chạm lần nào mà combo ẩn hoặc lớn hơn 0 trên [MeasureConfig.notCountdownFrames] khung khác nhau liên tiếp: không
     * phải lúc đếm ngược (lúc đếm ngược combo hiện "0"; giữa bài combo về 0 thì ẩn, không hiện "0"). Khung không có nhãn hay
     * có chữ số không đọc được chỉ hoãn lần chạm, không tính.
     */
    NOT_COUNTDOWN,
}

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
     * Khung vừa nhận nằm trong cửa sổ cột thô: đưa cho ngân sách ảnh ([ImageBudget.offerColumns]) để quyết định có chép
     * cột không. [window] là chỉ số cửa sổ trong [MeasureConfig.columnWindowsMs], [offsetMs] là thời điểm tính từ đầu
     * cửa sổ, [burst] = khung thuộc đợt [MeasureConfig.columnBurstFrames] khung liền nhau.
     */
    data class OfferColumns(val window: Int, val offsetMs: Long, val burst: Boolean) : MeasureAction

    /** Lưu khung vừa nhận (đã che UID), [tag] dùng làm tên file. */
    data class SaveFullFrame(val tag: String) : MeasureAction

    /** Một lần chạm thử đã có kết quả cho từng làn. */
    data class ProbeDone(val results: List<ProbeResult>) : MeasureAction

    /**
     * Nền đang lấy vừa bị bỏ hoặc vừa được nhận. [moving] = nửa trên cột vừa đổi hơn [MeasureConfig.noteDelta] trong 3
     * khung gần nhất, nên nền được lấy lại từ khung này; [maxDelta] là độ chuyển động đó. [moving] = `false`: nền đã
     * yên đủ [MeasureConfig.baselineStillMs] và được nhận; [maxDelta] là độ chuyển động lớn nhất trong lượt nền. Ghi
     * vào log để chỉnh ngưỡng.
     */
    data class BaselineChecked(val maxDelta: Float, val moving: Boolean) : MeasureAction

    /** Chạm thử kết thúc mà chưa chạm lần nào, vì [reason]; chuyển sang ghi. */
    data class ProbesSkipped(val reason: ProbeSkipReason) : MeasureAction

    /** Chạm thử đã kết thúc, dù vì sao: [end] có lý do và số lần đã chạm. Đến trước [Stopped] khi lần đo dừng giữa chừng. */
    data class ProbingEnded(val end: ProbingEnd) : MeasureAction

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
 * 2. [MeasurePhase.PROBING]: khi bài đã chạy thì không được chạm gì, nên:
 *    - Thấy nốt rơi ở nửa trên cột ([NoteFallDetector]) thì bỏ hẳn chạm thử, kể cả khi đang chạm dở.
 *    - Nền của cột chỉ được nhận khi nửa trên cột yên liên tục [MeasureConfig.baselineStillMs].
 *      Thay đổi tại chỗ (lửa nhấp nháy, số đếm ngược) chỉ làm lấy lại nền từ khung đó. Mỗi lần bỏ hay nhận nền đều báo
 *      độ chuyển động ([MeasureAction.BaselineChecked]).
 *    - Hết [MeasureConfig.probeMaxMs] (tính từ lúc tìm làn xong) mà nền chưa yên thì bỏ chạm thử và ghi luôn.
 *    Có nền rồi thì chạm thử từng cặp làn với từng mức giữ. Một lần chạm có kết quả khi mọi làn của nó sáng (theo
 *    [LaneLight]: vành trong sáng thêm ít nhất [LaneLight.RISE] so với trung vị 100 ms trước lúc gửi, trong 150 ms
 *    sau lúc gửi) hoặc quá [MeasureConfig.probeTimeoutMs]. Thời gian một vòng là từ lúc gửi tới mốc của khung đầu tiên
 *    thấy sáng. Không bắt đầu lần chạm mới khi còn chưa tới [MeasureConfig.probeTimeoutMs] trước hạn
 *    [MeasureConfig.probeMaxMs], để lần chạm nào cũng chờ đủ. Giai đoạn này kết thúc khi chạm xong, khi tới hạn đó,
 *    khi thấy nốt rơi, hoặc khi nửa trên của cột lệch khỏi nền (bài sắp bắt đầu). Kết thúc mà chưa chạm lần nào thì
 *    báo [MeasureAction.ProbesSkipped] kèm lý do. Kết thúc vì bất kỳ lý do gì, kể cả khi lần đo dừng giữa chạm thử,
 *    đều báo [MeasureAction.ProbingEnded]. Không có mức giữ nào để thử thì ghi ngay từ khung thấy làn.
 * 3. [MeasurePhase.RECORDING]: chỉ ghi. Mọi khung trong [MeasureConfig.columnWindowsMs] được đưa cho ngân sách cột,
 *    khung đầy đủ mỗi [MeasureConfig.fullFrameEveryMs].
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
    private val config: MeasureConfig = MeasureConfig(),
    private val readCombo: (RgbaFrame) -> ComboReading = ComboReader()::read,
) {
    /** Cách ngân sách ảnh chọn khung cột ([MeasureConfig.columnPlan]). */
    val columnPlan: ColumnPlan get() = config.columnPlan()

    var phase: MeasurePhase = MeasurePhase.FINDING_LANES
        private set
    var layout: LaneLayout? = null
        private set
    var stopped: MeasureAction.Stopped? = null
        private set

    private val _probes = ArrayList<ProbeResult>()
    val probes: List<ProbeResult> get() = _probes

    /** Lý do chạm thử kết thúc mà chưa chạm lần nào (xem [MeasureAction.ProbesSkipped]); `null` khi đã chạm. */
    var probesSkipped: ProbeSkipReason? = null
        private set

    /** Chạm thử đã kết thúc thế nào (xem [MeasureAction.ProbingEnded]); `null` khi chưa kết thúc hoặc không chạm thử. */
    var probingEnd: ProbingEnd? = null
        private set

    private var startedAt = 0L
    private var lastMiss: LaneMiss? = null
    private var sampler: FrameSampler? = null
    private var lastLanesSeenAt = 0L

    // Chạm thử
    private var lanesFoundAt = 0L
    private var falls: NoteFallDetector? = null

    /** 3 khung gần nhất, để đo độ chuyển động của nửa trên cột. */
    private val recent = ArrayDeque<FrameSample>()

    /** Lượt nền đang lấy: các khung từ lúc nửa trên cột yên ([stillSince]). */
    private val baselineSamples = ArrayList<FrameSample>()
    private var stillSince = 0L
    private var stillMaxDelta = 0f

    /** Nền của dải giữa mỗi cột: `[làn][khối * 3 + kênh]`; `null` khi chưa nhận nền. */
    private var columnBase: List<FloatArray>? = null

    /** Vành trong của các khung gần đây trong lúc chạm thử, để lấy nền của từng lần chạm ([LaneLight.reference]). */
    private val recentRings = ArrayDeque<RingFrame>()
    private val plan = ArrayDeque<Pair<List<Int>, Long>>()
    private var plannedProbes = 0
    private var nextProbeId = 1
    private var nextProbeAt = 0L
    private var pending: PendingProbe? = null

    /** Khung chạm thử trước, để bỏ khung trùng khi đếm [notCountdownRun]. */
    private var lastProbeSample: FrameSample? = null

    /** Số khung khác nhau liên tiếp thấy Hidden hay số lớn hơn 0; về 0 khi thấy `Value(0)`. */
    private var notCountdownRun = 0

    /** Lúc gửi lần chạm thử gần nhất vào từng làn; làn chưa chạm thì chưa có mục. */
    private val lastTapAt = HashMap<Int, Long>()

    // Ghi
    private var recordingAt = 0L
    private var nextFullFrameAt = 0L
    private val burstFrames = IntArray(config.columnWindowsMs.size)

    /** Lần chạm thử đang chờ; [references] là nền của từng làn trong [lanes] (`null` khi không có khung để lấy nền). */
    private class PendingProbe(
        val id: Int,
        val lanes: List<Int>,
        val holdMs: Long,
        val sentAt: Long,
        val references: Map<Int, Float?>,
    ) {
        val litAt = HashMap<Int, Long>()
        var accepted: Boolean? = null
    }

    fun start() {
        startedAt = nowNanos()
    }

    fun onFrame(frame: RgbaFrame): List<MeasureAction> {
        if (stopped != null) return emptyList()
        val out = ArrayList<MeasureAction>()
        var now = nowNanos()
        if (phase == MeasurePhase.FINDING_LANES) {
            when (val search = findLanes(frame)) {
                is LaneSearch.NotFound -> {
                    lastMiss = search.miss
                    checkClock(now, out)
                    return out
                }
                is LaneSearch.Found -> {
                    // Tìm làn trên khung đầu tốn thời gian (khoảng 140 ms trên máy chủ): mốc chạm thử tính từ lúc tìm xong.
                    now = nowNanos()
                    layout = search.layout
                    sampler = FrameSampler(LaneGeometry(search.layout, frame.width, frame.height))
                    lanesFoundAt = now
                    lastLanesSeenAt = now
                    falls = NoteFallDetector(search.layout.xs.size, config.noteDelta, config.fallSteps)
                    planProbes()
                    out += MeasureAction.LanesFound(search.layout)
                    if (plan.isEmpty()) {
                        beginRecording(now, out)
                    } else {
                        phase = MeasurePhase.PROBING
                        out += MeasureAction.PhaseChanged(MeasurePhase.PROBING)
                    }
                }
            }
        }
        val sample = requireNotNull(sampler).sample(frame)
        out += MeasureAction.Sample(sample)
        if (lanesVisible(sample)) lastLanesSeenAt = now
        when (phase) {
            MeasurePhase.PROBING -> probe(sample, readCombo(frame), now, out)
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

    private fun probe(sample: FrameSample, combo: ComboReading, now: Long, out: MutableList<MeasureAction>) {
        val lanes = requireNotNull(layout).xs.size
        if (requireNotNull(falls).offer(sample)) {
            endProbing(now, ProbeSkipReason.NOTES_FALLING, out)
            return
        }
        // Chỉ chạm lúc đếm ngược (combo hiện "0"). NoLabel và Unreadable chỉ hoãn. Chưa chạm lần nào mà thấy Hidden hay
        // số lớn hơn 0 trên đủ [MeasureConfig.notCountdownFrames] khung khác nhau liên tiếp thì thôi chạm thử.
        val countdown = combo == ComboReading.Value(0)
        val duplicate = lastProbeSample?.let { sameReadings(it, sample) } == true
        lastProbeSample = sample
        if (countdown) {
            notCountdownRun = 0
        } else if (!duplicate && (combo == ComboReading.Hidden || combo is ComboReading.Value)) {
            notCountdownRun++
            if (nextProbeId == 1 && notCountdownRun >= config.notCountdownFrames) {
                endProbing(now, ProbeSkipReason.NOT_COUNTDOWN, out)
                return
            }
        }
        val ring = RingFrame(sample.timestampNanos, sample.ringInner)
        recentRings.addLast(ring)
        while (sample.timestampNanos - recentRings.first().timestampNanos > RING_HISTORY_MS * NS_PER_MS) recentRings.removeFirst()
        if (columnBase == null) {
            if (probeTimeUp(now)) {
                endProbing(now, ProbeSkipReason.NEVER_STILL, out)
                return
            }
            if (!takeBaseline(sample, now, lanes, out)) return
            nextProbeAt = now
        }
        pending?.let { p ->
            for (lane in p.lanes) {
                val reference = p.references[lane] ?: continue
                if (lane !in p.litAt && LaneLight.isLit(ring, lane, reference, p.sentAt)) p.litAt[lane] = sample.timestampNanos
            }
            val allLit = p.litAt.size == p.lanes.size
            if (allLit || now - p.sentAt > config.probeTimeoutMs * NS_PER_MS) {
                resolvePending(out)
                nextProbeAt = now + config.probeGapMs * NS_PER_MS
            }
        }
        val columnsChanged = upperColumnsDifferFromBase(sample, lanes)
        val noTimeForNext = pending == null &&
            lanesFoundAt + config.probeMaxMs * NS_PER_MS - now < config.probeTimeoutMs * NS_PER_MS
        val allSent = plan.isEmpty() && pending == null
        if (columnsChanged || probeTimeUp(now) || noTimeForNext || allSent) {
            val reason = when {
                columnsChanged -> ProbeSkipReason.COLUMNS_CHANGED
                allSent -> null
                else -> ProbeSkipReason.NO_TIME_LEFT
            }
            endProbing(now, reason, out)
            return
        }
        if (pending == null && now >= nextProbeAt && countdown && sameLaneGapPassed(plan.first().first, now)) {
            val (pair, hold) = plan.removeFirst()
            val usable = pair.filter { it < lanes }
            val sentAt = nowNanos()
            usable.forEach { lastTapAt[it] = sentAt }
            val references = usable.associateWith { LaneLight.reference(recentRings, it, sentAt) }
            val p = PendingProbe(nextProbeId++, usable, hold, sentAt, references)
            pending = p
            out += MeasureAction.Tap(p.id, usable, hold)
        }
    }

    /**
     * Thêm [sample] vào lượt nền. Nửa trên cột đổi hơn [MeasureConfig.noteDelta] trong 3 khung gần nhất thì bỏ lượt
     * đang lấy và bắt đầu lại từ khung này. Trả `true` khi lượt nền đã yên đủ [MeasureConfig.baselineStillMs]: khi đó
     * nền của cột là trung bình các khung trong lượt.
     */
    private fun takeBaseline(sample: FrameSample, now: Long, lanes: Int, out: MutableList<MeasureAction>): Boolean {
        recent.addLast(sample)
        if (recent.size > MOVEMENT_FRAMES) recent.removeFirst()
        val movement = upperColumnMovement(recent, lanes)
        if (movement > config.noteDelta) {
            out += MeasureAction.BaselineChecked(movement, moving = true)
            baselineSamples.clear()
        }
        if (baselineSamples.isEmpty()) {
            stillSince = now
            stillMaxDelta = 0f
        } else {
            stillMaxDelta = max(stillMaxDelta, movement)
        }
        baselineSamples += sample
        if (now - stillSince < config.baselineStillMs * NS_PER_MS) return false
        out += MeasureAction.BaselineChecked(stillMaxDelta, moving = false)
        columnBase = List(lanes) { lane ->
            FloatArray(LaneGeometry.PROFILE_BLOCKS * 3) { i ->
                baselineSamples.map { it.core(lane, i / 3, i % 3) }.average().toFloat()
            }
        }
        return true
    }

    /**
     * Kết thúc chạm thử vì [reason] (`null` khi đã gửi hết lịch) và chuyển sang ghi. Lần chạm đang chờ (chưa sáng đủ, chưa
     * hết giờ chờ) bị cắt ngang, ghi [reason] vào [ProbeResult.abortedBy]. Chưa chạm lần nào thì báo
     * [MeasureAction.ProbesSkipped] với [reason].
     */
    private fun endProbing(now: Long, reason: ProbeSkipReason?, out: MutableList<MeasureAction>) {
        resolvePending(out, abortedBy = reason)
        plan.clear()
        if (nextProbeId == 1 && reason != null) {
            probesSkipped = reason
            out += MeasureAction.ProbesSkipped(reason)
        }
        probingEnded(ProbingEnd(reason, sent = nextProbeId - 1, planned = plannedProbes), out)
        beginRecording(now, out)
    }

    private fun probingEnded(end: ProbingEnd, out: MutableList<MeasureAction>) {
        probingEnd = end
        out += MeasureAction.ProbingEnded(end)
    }

    private fun resolvePending(out: MutableList<MeasureAction>, abortedBy: ProbeSkipReason? = null) {
        val p = pending ?: return
        pending = null
        val accepted = p.accepted ?: true
        val results = p.lanes.map { lane ->
            val lit = p.litAt[lane]
            ProbeResult(lane, p.holdMs, accepted, lit?.let { (it - p.sentAt) / NS_PER_MS.toDouble() }, abortedBy)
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
        plannedProbes = plan.size
    }

    /** Mọi làn của [pair] đã quá [MeasureConfig.probeSameLaneGapMs] kể từ lần chạm thử trước vào làn đó. */
    private fun sameLaneGapPassed(pair: List<Int>, now: Long): Boolean =
        pair.all { lane -> lastTapAt[lane]?.let { now - it >= config.probeSameLaneGapMs * NS_PER_MS } ?: true }

    /** Hai khung có mọi số đọc (chấm, vành, hồ sơ cột) giống hệt nhau: coi là khung trùng (game vẽ ít khung hơn nhịp chụp). */
    private fun sameReadings(a: FrameSample, b: FrameSample): Boolean =
        a.dot.contentEquals(b.dot) && a.ringInner.contentEquals(b.ringInner) &&
            a.ringOuter.contentEquals(b.ringOuter) && a.profile.contentEquals(b.profile)

    private fun probeTimeUp(now: Long)
 = now - lanesFoundAt > config.probeMaxMs * NS_PER_MS

    /**
     * Độ chuyển động của nửa trên cột qua các khung [samples]. Mỗi khối của dải giữa lấy kênh màu chênh nhiều nhất giữa
     * khung sáng nhất và tối nhất; kết quả là số lớn nhất, trên mọi làn và mọi cặp khối liền nhau, của số nhỏ hơn trong
     * cặp. Lớn hơn [MeasureConfig.noteDelta] nghĩa là có hai khối liền nhau cùng đổi hơn ngưỡng. Cảnh đếm ngược đứng yên
     * cho 0; nốt đang rơi thì dời vài khối mỗi khung, nên qua 3 khung đã đổi trọn vài khối.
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
     * Nửa trên của cột lệch khỏi nền: hai khối liền nhau của dải giữa một làn có một kênh màu lệch khỏi nền hơn
     * [MeasureConfig.noteDelta]. Xét từng kênh chứ không xét độ sáng, vì hoa vàng và nền lửa cam sáng gần bằng nhau.
     * Nốt vào cột hay nền đổi đều làm lệch (xem [ProbeSkipReason.COLUMNS_CHANGED]).
     */
    private fun upperColumnsDifferFromBase(sample: FrameSample, lanes: Int): Boolean {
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
            val offset = sinceMs - window.first
            val burst = offset >= config.columnBurstOffsetMs && burstFrames[i] < config.columnBurstFrames
            if (burst) burstFrames[i]++
            out += MeasureAction.OfferColumns(i, offset, burst)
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
        if (phase == MeasurePhase.PROBING) {
            probingEnded(ProbingEnd(reason = null, sent = nextProbeId - 1, planned = plannedProbes, stoppedBy = reason), out)
        }
        val miss = if (reason == MeasureStopReason.NO_LANES) lastMiss ?: LaneMiss.NOT_ENOUGH_DOTS else null
        val s = MeasureAction.Stopped(reason, miss)
        stopped = s
        out += s
    }

    private companion object {
        const val NS_PER_MS = 1_000_000L

        /** Số khung gần nhất dùng để đo độ chuyển động khi lấy nền. */
        const val MOVEMENT_FRAMES = 3

        /** Giữ vành trong của chừng này ms gần nhất: đủ cho cửa sổ lấy nền [LaneLight.REFERENCE_MS] trước lúc gửi. */
        const val RING_HISTORY_MS = 2 * LaneLight.REFERENCE_MS
    }
}
