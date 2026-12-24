package io.github.ireinamaid150700.skiptale.core.music.play

/** Nguồn của tốc độ rơi đang dùng, ghi vào log. */
enum class SpeedSource {
    /** Chưa ước được lần nào: dùng [PlayConfig.defaultSpeed]. */
    DEFAULT,

    /** Ước từ các nốt trong cửa sổ trượt. */
    ESTIMATED,

    /** Lần ước gần nhất không cho kết quả dùng được: giữ giá trị ước trước đó. */
    LAST,
}

/** Tốc độ rơi đang dùng, px/ms ở khung 1080, kèm nguồn. [warn]: lệch quá [PlayConfig.speedWarnRatio] so với mặc định. */
data class FallSpeed(val value: Double, val source: SpeedSource, val warn: Boolean)

/**
 * Ước tốc độ rơi trong lúc chơi (Tech lead #16 mục 7, ghi chú QA trên item C1):
 * - mỗi nốt chốt có từ [PlayConfig.speedMinSightings] lần nhìn cho một độ dốc;
 * - giá trị ước là trung vị độ dốc của nhiều nhất [PlayConfig.speedMaxNotes] nốt gần nhất, chỉ lấy nốt chốt trong
 *   [PlayConfig.speedWindowMs] gần nhất, và cần ít nhất [PlayConfig.speedMinNotes] nốt;
 * - tính lại nhiều nhất mỗi [PlayConfig.speedRecomputeMs];
 * - chỉ nhận giá trị trong [PlayConfig.minSpeed]..[PlayConfig.maxSpeed]. Ước không ra hoặc ra ngoài khoảng thì giữ giá
 *   trị gần nhất; chưa có thì dùng [PlayConfig.defaultSpeed]. Không bao giờ trả 0.
 */
class FallSpeedTracker(private val config: PlayConfig = PlayConfig()) {
    private class Sample(val atNanos: Long, val slope: Double)

    private val samples = ArrayDeque<Sample>()
    private var lastEstimate: Double? = null
    private var lastComputedAt = Long.MIN_VALUE

    /** Tốc độ đang dùng. */
    var current: FallSpeed = FallSpeed(config.defaultSpeed, SpeedSource.DEFAULT, warn = false)
        private set

    /** Thêm nốt vừa chốt lúc [atNanos]. Nốt không đủ lần nhìn hay không có độ dốc thì bỏ. */
    fun offer(note: SeenNote, atNanos: Long) {
        val slope = note.slope ?: return
        if (note.sightings < config.speedMinSightings) return
        samples.addLast(Sample(atNanos, slope))
        while (samples.size > config.speedMaxNotes) samples.removeFirst()
    }

    /** Tính lại nếu đã quá [PlayConfig.speedRecomputeMs] từ lần trước; trả tốc độ đang dùng. */
    fun update(nowNanos: Long): FallSpeed {
        if (lastComputedAt != Long.MIN_VALUE && nowNanos - lastComputedAt < config.speedRecomputeMs * NS_PER_MS) return current
        lastComputedAt = nowNanos
        val from = nowNanos - config.speedWindowMs * NS_PER_MS
        while (samples.isNotEmpty() && samples.first().atNanos < from) samples.removeFirst()
        val estimate = if (samples.size < config.speedMinNotes) null else median(samples.map { it.slope })
        val usable = estimate != null && estimate >= config.minSpeed && estimate <= config.maxSpeed
        if (usable) lastEstimate = estimate
        val value = lastEstimate ?: config.defaultSpeed
        val source = when {
            usable -> SpeedSource.ESTIMATED
            lastEstimate != null -> SpeedSource.LAST
            else -> SpeedSource.DEFAULT
        }
        val warn = kotlin.math.abs(value - config.defaultSpeed) > config.speedWarnRatio * config.defaultSpeed
        current = FallSpeed(value, source, warn)
        return current
    }

    private companion object {
        const val NS_PER_MS = 1_000_000L

        fun median(values: List<Double>): Double {
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        }
    }
}
