package io.github.ireinamaid150700.skiptale.core.music

private const val NS_PER_MS = 1_000_000.0

/**
 * Nhịp khung từ mốc thời gian của từng khung ([timestampsNanos], ns, tăng dần) và thời gian xử lý từng khung
 * ([processingNanos], ns, cùng độ dài). `null` khi có dưới 2 khung.
 *
 * - `fps = (frames - 1) / durationMs * 1000`, với `durationMs` từ khung đầu tới khung cuối.
 * - Khoảng cách khung là hiệu giữa hai mốc liền nhau; p50, p99 của khoảng cách và p95 của thời gian xử lý
 *   dùng phân vị rank gần nhất, giống `TouchTestScorer.percentile`.
 *
 * @throws IllegalArgumentException khi hai mảng khác độ dài.
 */
fun frameTiming(timestampsNanos: LongArray, processingNanos: LongArray): FrameTiming? {
    require(timestampsNanos.size == processingNanos.size) {
        "timestamps ${timestampsNanos.size} != processing ${processingNanos.size}"
    }
    val n = timestampsNanos.size
    if (n < 2) return null
    val durationMs = (timestampsNanos[n - 1] - timestampsNanos[0]) / NS_PER_MS
    val intervals = List(n - 1) { timestampsNanos[it + 1] - timestampsNanos[it] }.sorted()
    val processing = processingNanos.sorted()
    return FrameTiming(
        frames = n,
        durationMs = durationMs,
        fps = if (durationMs > 0) (n - 1) / durationMs * 1000.0 else 0.0,
        intervalP50Ms = nearestRank(intervals, 50)!! / NS_PER_MS,
        intervalP99Ms = nearestRank(intervals, 99)!! / NS_PER_MS,
        processingP95Ms = nearestRank(processing, 95)!! / NS_PER_MS,
    )
}
