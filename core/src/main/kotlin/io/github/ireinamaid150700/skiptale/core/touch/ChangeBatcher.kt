package io.github.ireinamaid150700.skiptale.core.touch

/** Các thay đổi cách thay đổi đầu lô dưới số ms này được gom vào một cử chỉ (issue 8). */
const val BATCH_WINDOW_MS = 4L

/**
 * Một lô thay đổi gửi bằng một cử chỉ, ở thời điểm [atMs] (thời điểm của thay đổi đầu lô).
 * Mỗi làn xuất hiện nhiều nhất một lần trong lô.
 */
data class ChangeBatch(val atMs: Long, val pressed: Set<Int>, val released: Set<Int>)

/**
 * Gom [changes] (sắp theo [LaneChange.atMs] tăng dần) thành các lô: một thay đổi vào lô đang mở khi nó cách thay đổi
 * đầu lô dưới [windowMs] ms và làn của nó chưa có trong lô. Vì vậy cặp nhả rồi nhấn lại (hay nhấn rồi nhả) của cùng
 * một làn không bao giờ chung một lô.
 */
fun batchChanges(changes: List<LaneChange>, windowMs: Long = BATCH_WINDOW_MS): List<ChangeBatch> {
    require(windowMs >= 0) { "windowMs $windowMs < 0" }
    val batches = mutableListOf<ChangeBatch>()
    var start = 0L
    val pressed = mutableSetOf<Int>()
    val released = mutableSetOf<Int>()
    fun close() {
        if (pressed.isNotEmpty() || released.isNotEmpty()) {
            batches += ChangeBatch(start, pressed.toSet(), released.toSet())
            pressed.clear()
            released.clear()
        }
    }
    var previousAt = Long.MIN_VALUE
    for (change in changes) {
        require(change.atMs >= previousAt) { "changes not sorted at ${change.atMs}" }
        previousAt = change.atMs
        val open = pressed.isNotEmpty() || released.isNotEmpty()
        val fits = open && change.atMs - start < windowMs && change.lane !in pressed && change.lane !in released
        if (!fits) {
            close()
            start = change.atMs
        }
        if (change.down) pressed += change.lane else released += change.lane
    }
    close()
    return batches
}
