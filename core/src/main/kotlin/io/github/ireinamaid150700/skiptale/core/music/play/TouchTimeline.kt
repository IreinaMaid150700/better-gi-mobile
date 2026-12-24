package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.touch.BATCH_WINDOW_MS

/** Việc tới giờ của [TouchTimeline]. */
sealed interface DueTouch {
    /**
     * Một lô đổi làn cho `MultiLaneTouchController.apply`: [pressed] (trong đó [short] là nốt nhấn), [released]; [dueNanos]
     * là giờ định gửi (giờ của chạm sớm nhất trong lô); [touches] là các chạm làm nên lô, để ghi log theo nốt.
     */
    data class Batch(
        val dueNanos: Long,
        val pressed: Set<Int>,
        val released: Set<Int>,
        val short: Set<Int>,
        val touches: List<TimedTouch>,
    ) : DueTouch

    /** Một lần ngắt thử cho `MultiLaneTouchController.breakRun`. */
    data class Break(val dueNanos: Long, val touch: TimedTouch) : DueTouch

    /** Chạm không gửi vì điểm của làn nằm trong nút nổi ([TouchTimeline.blockedLanes]). */
    data class Blocked(val touch: TimedTouch) : DueTouch
}

/**
 * Hàng đợi chạm theo giờ giữa [NoteEngine] (đặt lịch ở luồng xử lý khung) và bộ điều khiển chạm. Không an toàn đa luồng:
 * gọi từ một luồng (luồng chạm).
 *
 * - [add] thêm chạm, [cancel] bỏ chạm chưa tới giờ theo id (ví dụ lần nhả an toàn của đầu nốt giữ khi đã thấy đuôi).
 * - [takeDue] lấy các chạm đã tới giờ, gom thành lô theo cùng luật với Thử chạm (`batchChanges`): một chạm vào lô đang mở
 *   khi cách chạm đầu lô dưới [windowNanos] và làn của nó chưa có trong lô, kể cả khi nó chưa tới giờ. Nhờ vậy nhả rồi nhấn
 *   lại cùng một làn không bao giờ chung một lô. Ngắt thử luôn đứng riêng.
 * - Chạm vào làn trong [blockedLanes] (điểm chạm nằm trong nút nổi) không gửi mà trả [DueTouch.Blocked], để không chạm
 *   trúng chính nút nổi.
 */
class TouchTimeline(private val windowNanos: Long = BATCH_WINDOW_MS * NS_PER_MS) {

    private val pending = ArrayList<TimedTouch>()

    /** Làn không được chạm, vì điểm chạm nằm trong nút nổi. */
    var blockedLanes: Set<Int> = emptySet()

    val size: Int get() = pending.size

    fun add(touches: List<TimedTouch>) {
        if (touches.isEmpty()) return
        pending += touches
        pending.sortWith(ORDER)
    }

    /** Bỏ các chạm chưa lấy có id trong [ids]; trả các chạm đã bỏ. */
    fun cancel(ids: Collection<Long>): List<TimedTouch> {
        if (ids.isEmpty()) return emptyList()
        val set = ids.toHashSet()
        val removed = pending.filter { it.id in set }
        pending.removeAll { it.id in set }
        return removed
    }

    /** Giờ của chạm sớm nhất chưa lấy, `null` khi hàng đợi rỗng. */
    fun nextDueNanos(): Long? = pending.firstOrNull()?.atNanos

    /** Giờ nhả theo lịch sớm nhất của [lane], `null` khi không có (cho `MultiLaneTouchController.plannedRelease`). */
    fun plannedRelease(lane: Int): Long? = pending.firstOrNull { it.lane == lane && it.action == TouchAction.RELEASE }?.atNanos

    /** Lấy các chạm tới giờ lúc [nowNanos], theo thứ tự giờ. */
    fun takeDue(nowNanos: Long): List<DueTouch> {
        val out = ArrayList<DueTouch>()
        while (pending.isNotEmpty() && pending[0].atNanos <= nowNanos) {
            val first = pending.removeAt(0)
            when {
                first.lane in blockedLanes -> out += DueTouch.Blocked(first)
                first.action == TouchAction.BREAK_RUN -> out += DueTouch.Break(first.atNanos, first)
                else -> out += collectBatch(first, out)
            }
        }
        return out
    }

    private fun collectBatch(first: TimedTouch, out: MutableList<DueTouch>): DueTouch.Batch {
        val touches = arrayListOf(first)
        val lanes = hashSetOf(first.lane)
        val iterator = pending.listIterator()
        while (iterator.hasNext()) {
            val t = iterator.next()
            if (t.atNanos - first.atNanos >= windowNanos) break
            if (t.action == TouchAction.BREAK_RUN || t.lane in lanes) continue
            iterator.remove()
            if (t.lane in blockedLanes) {
                out += DueTouch.Blocked(t)
                continue
            }
            touches += t
            lanes += t.lane
        }
        val pressed = touches.filter { it.action != TouchAction.RELEASE }.mapTo(sortedSetOf()) { it.lane }
        val released = touches.filter { it.action == TouchAction.RELEASE }.mapTo(sortedSetOf()) { it.lane }
        val short = touches.filter { it.action == TouchAction.PRESS_SHORT }.mapTo(sortedSetOf()) { it.lane }
        return DueTouch.Batch(first.atNanos, pressed, released, short, touches)
    }

    /** Bỏ mọi chạm chưa lấy (tạm dừng hay kết thúc lần chơi); trả các chạm đã bỏ. */
    fun clear(): List<TimedTouch> {
        val all = pending.toList()
        pending.clear()
        return all
    }

    private companion object {
        const val NS_PER_MS = 1_000_000L
        val ORDER: Comparator<TimedTouch> = compareBy({ it.atNanos }, { it.id })
    }
}
