package io.github.ireinamaid150700.skiptale.core.music.play

/** Loại một nốt đã chốt (luật #16, mục 6). */
enum class NoteKind {
    /** Hoa vàng: nhấn rồi nhả sau [PlayConfig.shortHoldMs]. */
    TAP,

    /** Hoa hồng mở nốt giữ: nhấn và giữ. */
    HOLD_HEAD,

    /** Hoa hồng kế tiếp trong cùng làn sau một đầu: lúc nhả. */
    HOLD_TAIL,
}

/**
 * Một nốt đã chốt lịch.
 *
 * @property id số thứ tự trong lần chơi, từ 1.
 * @property arrivalNanos lúc hoa tới vạch: trung vị các lần ước (đồng hồ của mốc khung).
 * @property sightings số lần nhìn (khung game khác nhau).
 * @property slope độ dốc của mép trên theo thời gian, px/ms ở khung 1080; `null` khi chỉ có một mốc. Mép trên không bị
 *   thanh nốt giữ hay hiệu ứng phía dưới kéo lệch như mép dưới (Tech lead, bộ ước tốc độ của PR 18).
 * @property barSeen có lần nhìn thấy thanh nốt giữ ngay phía trên hoa.
 * @property firstSeenNanos mốc khung của lần nhìn đầu.
 * @property decidedNanos mốc khung lúc chốt.
 */
data class SeenNote(
    val id: Int,
    val lane: Int,
    val kind: NoteKind,
    val arrivalNanos: Long,
    val sightings: Int,
    val slope: Double?,
    val barSeen: Boolean,
    val firstSeenNanos: Long,
    val decidedNanos: Long,
)

/** Một nốt đang theo, chưa chốt: lúc tới vạch ước tới giờ (trung vị), số lần nhìn, màu. */
data class OpenNote(val lane: Int, val arrivalNanos: Long, val sightings: Int, val pink: Boolean)

/**
 * Theo các hoa qua các khung game khác nhau và chốt thành nốt (luật #16, mục 5 và 6).
 *
 * Mỗi lần nhìn một hoa cho một lần ước lúc tới vạch: `t_khung + (y_vạch − (y_mép_dưới − nửa_hoa)) / v`. Lần ước vào nốt
 * đang theo của cùng làn khi cách trung vị của nốt đó tối đa [PlayConfig.groupMs]; không thì mở nốt mới. Nốt đang theo
 * mà ở khung game kế tiếp không còn được nhìn thấy (hoa rời vùng đọc, hoặc bị che) thì chốt; nốt có ít hơn
 * [PlayConfig.minSightings] lần nhìn bị bỏ. Lần ước nằm trong [PlayConfig.groupMs] quanh nốt vừa chốt của làn đó thì bỏ
 * qua, để một hoa bị che giữa chừng không thành hai nốt.
 *
 * Loại nốt gán lúc chốt, theo thứ tự trong làn: hoa vàng là nhấn; hoa hồng là đuôi khi làn đang có đầu mở, không thì là
 * đầu (có thanh hay không).
 *
 * Mọi vị trí tính theo pixel của khung rồi đổi về khung 1080 bằng [scale] (chiều cao khung / 1080).
 *
 * @param laneY y của vạch (tâm chấm) trên khung, pixel.
 * @param blockTopPx mép trên (pixel) của khối [it] trong vùng đọc; mép dưới của khối là mép trên của khối kế tiếp.
 */
class NoteTracker(
    private val lanes: Int,
    private val laneY: Int,
    private val scale: Double,
    private val blockTopPx: (Int) -> Int,
    private val config: PlayConfig = PlayConfig(),
) {
    private class Group(val firstSeen: Long) {
        val estimates = ArrayList<Double>(16)
        val times = ArrayList<Double>(16)
        val tops = ArrayList<Double>(16)
        var pinks = 0
        var yellows = 0
        var bar = false
        var median = 0.0
        var seenThisFrame = false

        fun add(estimateMs: Double, tMs: Double, top1080: Double, flower: Flower) {
            estimates += estimateMs
            times += tMs
            tops += top1080
            if (flower.pink) pinks++ else yellows++
            bar = bar || flower.barAbove
            median = medianOf(estimates)
            seenThisFrame = true
        }
    }

    private val open = Array(lanes) { ArrayList<Group>(3) }
    private val lastDecidedMs = DoubleArray(lanes) { Double.NEGATIVE_INFINITY }
    private val headOpen = BooleanArray(lanes)
    private var nextId = 1

    /** Có hoa nào trong vùng đọc ở khung game gần nhất. */
    var notesInZone: Boolean = false
        private set

    /**
     * Một khung game khác khung trước, mốc [timestampNanos]; [flowers]`[làn]` là các hoa của làn đó. [speed] là tốc độ
     * rơi đang dùng, px/ms ở khung 1080. Trả các nốt chốt ở khung này, theo làn rồi theo thứ tự tới vạch.
     */
    fun onFrame(timestampNanos: Long, flowers: List<List<Flower>>, speed: Double): List<SeenNote> {
        require(flowers.size == lanes) { "flowers for ${flowers.size} lanes, expected $lanes" }
        val tMs = timestampNanos / NS_PER_MS
        val pxPerMs = speed * scale
        notesInZone = flowers.any { it.isNotEmpty() }
        val out = ArrayList<SeenNote>(2)
        for (lane in 0 until lanes) {
            val groups = open[lane]
            groups.forEach { it.seenThisFrame = false }
            for (flower in flowers[lane]) {
                val bottom = blockTopPx(flower.bottom + 1).toDouble()
                val estimate = tMs + (laneY - (bottom - config.flowerHalfPx * scale)) / pxPerMs
                if (kotlin.math.abs(estimate - lastDecidedMs[lane]) <= config.groupMs) continue
                val group = groups.filter { !it.seenThisFrame && kotlin.math.abs(estimate - it.median) <= config.groupMs }
                    .minByOrNull { kotlin.math.abs(estimate - it.median) }
                    ?: Group(timestampNanos).also { groups += it }
                group.add(estimate, tMs, blockTopPx(flower.top) / scale, flower)
            }
            val gone = groups.filter { !it.seenThisFrame }.sortedBy { it.median }
            groups.removeAll(gone.toSet())
            for (group in gone) decide(lane, group, timestampNanos)?.let { out += it }
        }
        return out
    }

    /** Các nốt đang theo của làn [lane], theo thứ tự tới vạch. */
    fun openNotes(lane: Int): List<OpenNote> = open[lane].sortedBy { it.median }
        .map { OpenNote(lane, (it.median * NS_PER_MS).toLong(), it.estimates.size, it.pinks > it.yellows) }

    /** Làn [lane] đang có đầu nốt giữ chưa thấy đuôi. */
    fun holdOpen(lane: Int): Boolean = headOpen[lane]

    private fun decide(lane: Int, group: Group, nowNanos: Long): SeenNote? {
        if (group.estimates.size < config.minSightings) return null
        lastDecidedMs[lane] = group.median
        val pink = group.pinks > group.yellows
        val kind = when {
            !pink -> NoteKind.TAP
            headOpen[lane] -> NoteKind.HOLD_TAIL
            else -> NoteKind.HOLD_HEAD
        }
        headOpen[lane] = kind == NoteKind.HOLD_HEAD
        return SeenNote(
            id = nextId++,
            lane = lane,
            kind = kind,
            arrivalNanos = (group.median * NS_PER_MS).toLong(),
            sightings = group.estimates.size,
            slope = slope(group.times, group.tops),
            barSeen = group.bar,
            firstSeenNanos = group.firstSeen,
            decidedNanos = nowNanos,
        )
    }

    private companion object {
        const val NS_PER_MS = 1_000_000.0

        fun medianOf(values: List<Double>): Double {
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        }

        /** Độ dốc bình phương tối thiểu của [ys] theo [xs]; `null` khi mọi mốc trùng nhau. */
        fun slope(xs: List<Double>, ys: List<Double>): Double? {
            val mx = xs.average()
            val my = ys.average()
            var sxx = 0.0
            var sxy = 0.0
            for (i in xs.indices) {
                sxx += (xs[i] - mx) * (xs[i] - mx)
                sxy += (xs[i] - mx) * (ys[i] - my)
            }
            return if (sxx == 0.0) null else sxy / sxx
        }
    }
}
