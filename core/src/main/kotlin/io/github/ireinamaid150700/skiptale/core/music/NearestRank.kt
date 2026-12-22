package io.github.ireinamaid150700.skiptale.core.music

/**
 * Phân vị rank gần nhất của [sorted] (đã sắp tăng): `rank = ceil(p * n / 100)`, kẹp trong `1..n`; `null` khi rỗng.
 * Giống hệt cách tính của `TouchTestScorer.percentile` (chép lại, không dùng chung code để không đụng vào scorer).
 */
internal fun nearestRank(sorted: List<Long>, p: Int): Long? {
    if (sorted.isEmpty()) return null
    val rank = ((p.toLong() * sorted.size + 99) / 100).toInt().coerceIn(1, sorted.size)
    return sorted[rank - 1]
}
