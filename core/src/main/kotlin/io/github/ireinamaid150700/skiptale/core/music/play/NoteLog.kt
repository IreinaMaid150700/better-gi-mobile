package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent

/** Chuyện gì đã xảy ra với một lệnh chạm ([TimedTouch]) của lần chơi. */
enum class TouchFate {
    /** Chưa tới giờ hoặc chưa giao cho bộ điều khiển khi lần chơi kết thúc hay tạm dừng. */
    PENDING,

    /** Đã giao cho bộ điều khiển, chưa thấy cử chỉ nào làm nó. */
    HANDED,

    /** Đã nằm trong một cử chỉ được nhận. */
    SENT,

    /** Lần nhả: luật né đã nhả sớm làn này trước giờ ([ControllerEvent.EarlyRelease]). */
    EARLY,

    /** Lần nhả: làn đã được nhả (nhả sớm, bị bỏ, đặt lại) trước khi lệnh này tới, nên bộ điều khiển bỏ qua. */
    IGNORED,

    /** Lần nhấn bị bỏ ở trần 10 lần nhấn ([ControllerEvent.Dropped]). */
    DROPPED,

    /** Điểm của làn nằm trong nút nổi, không gửi. */
    BLOCKED,

    /** Bị hủy trước giờ (lần nhả an toàn của đầu nốt giữ khi đã thấy đuôi). */
    CANCELLED,

    /** Cử chỉ chứa lệnh này bị Android từ chối. */
    REJECTED,

    /** Lần nhả: bộ điều khiển đặt lại (cử chỉ bị hủy hay bị từ chối) khi làn đang giữ. */
    LOST,
}

/** Một lệnh chạm của lần chơi: giờ đặt lịch, giờ giao cho bộ điều khiển, giờ nhấn hay nhả thật, và [fate]. */
data class TouchRecord(
    val touch: TimedTouch,
    val handedNanos: Long? = null,
    val actualNanos: Long? = null,
    val fate: TouchFate = TouchFate.PENDING,
)

/**
 * Một dòng của log từng nốt (kế hoạch #13, mục "Log của mỗi lần chơi"): nốt [note], lệnh nhấn [press] và lệnh nhả
 * [release] mang id của nốt (`null` khi không có: đuôi nốt giữ chỉ có lần nhả; đầu nốt giữ có lần nhả khi bị nhả vì quá
 * hạn hoặc vì nốt nhấn chen vào). [earlyReleaseNanos] là lúc luật né nhả sớm làn của nốt này, nếu có.
 */
data class NoteRow(
    val note: SeenNote,
    val press: TouchRecord?,
    val release: TouchRecord?,
    val earlyReleaseNanos: Long? = null,
)

/**
 * Ghép từng lệnh chạm với cử chỉ thật của bộ điều khiển để ghi log theo nốt. Không an toàn đa luồng: gọi từ luồng chạm,
 * theo đúng thứ tự xảy ra.
 *
 * Cách ghép: lệnh được giao cho bộ điều khiển ([onHanded]) vào hàng chờ theo làn; mỗi lần nhấn (DOWN) của một cử chỉ
 * được nhận lấy lệnh nhấn chờ sớm nhất của làn, mỗi lần nhả (UP) lấy lệnh nhả chờ sớm nhất thuộc nốt đang giữ làn đó.
 * Lần nhả không có lệnh như vậy là luật né nhả sớm. Ở cử chỉ ngắt lượt, cặp nhả rồi nhấn lại của làn giữ tiếp không phải
 * lệnh nào.
 */
class NoteLog {
    private val notes = LinkedHashMap<Int, SeenNote>()
    private val records = LinkedHashMap<Long, TouchRecord>()
    private val waitingPress = HashMap<Int, ArrayDeque<Long>>()
    private val waitingRelease = HashMap<Int, ArrayDeque<Long>>()

    /** Nốt đang giữ từng làn theo cử chỉ đã gửi: id lệnh nhấn. */
    private val heldBy = HashMap<Int, Long>()

    /** Đuôi → đầu cùng nốt giữ, để lần nhả của đuôi thuộc về lần nhấn của đầu. */
    private val headOfTail = HashMap<Int, Int>()
    private val openHead = HashMap<Int, Int>()
    private val earlyRelease = HashMap<Int, Long>()

    /** Nốt → id lệnh nhấn của nó. */
    private val pressOf = HashMap<Int, Long>()
    private val breaks = ArrayList<TouchRecord>()

    /** Số lần nhấn đã gửi (cho "Đã chạm N nốt"). */
    var pressesSent: Int = 0
        private set

    fun onNote(note: SeenNote) {
        notes[note.id] = note
        when (note.kind) {
            NoteKind.HOLD_HEAD -> openHead[note.lane] = note.id
            NoteKind.HOLD_TAIL -> openHead.remove(note.lane)?.let { headOfTail[note.id] = it }
            NoteKind.TAP -> Unit
        }
    }

    fun onScheduled(touches: List<TimedTouch>) {
        for (t in touches) {
            records[t.id] = TouchRecord(t)
            if (t.action == TouchAction.PRESS_SHORT || t.action == TouchAction.PRESS_HOLD) pressOf[t.noteId] = t.id
        }
    }

    fun onCancelled(touches: List<TimedTouch>) = touches.forEach { update(it.id) { r -> r.copy(fate = TouchFate.CANCELLED) } }

    fun onBlocked(touch: TimedTouch) = update(touch.id) { it.copy(fate = TouchFate.BLOCKED) }

    /** [touches] vừa được giao cho bộ điều khiển lúc [atNanos] (một lô, hoặc một lần ngắt thử). */
    fun onHanded(touches: List<TimedTouch>, atNanos: Long) {
        for (t in touches) {
            if (t.action == TouchAction.RELEASE && laneAlreadyFree(t)) {
                update(t.id) { it.copy(handedNanos = atNanos, fate = TouchFate.IGNORED) }
                continue
            }
            update(t.id) { it.copy(handedNanos = atNanos, fate = TouchFate.HANDED) }
            when (t.action) {
                TouchAction.PRESS_SHORT, TouchAction.PRESS_HOLD -> waitingPress.getOrPut(t.lane) { ArrayDeque() }.addLast(t.id)
                TouchAction.RELEASE -> waitingRelease.getOrPut(t.lane) { ArrayDeque() }.addLast(t.id)
                TouchAction.BREAK_RUN -> records[t.id]?.let { breaks += it }
            }
        }
    }

    fun onControllerEvent(e: ControllerEvent) {
        when (e) {
            is ControllerEvent.Sent -> onSent(e)
            is ControllerEvent.Dropped -> for (lane in e.lanes) {
                waitingPress[lane]?.removeLastOrNull()?.let { id -> update(id) { it.copy(fate = TouchFate.DROPPED) } }
            }
            is ControllerEvent.EarlyRelease -> for (lane in e.heldMs.keys) {
                heldBy[lane]?.let { pressId -> records[pressId]?.let { earlyRelease[it.touch.noteId] = e.atNanos } }
            }
            is ControllerEvent.Reset -> for (lane in e.lanesLost) {
                val pressId = heldBy.remove(lane) ?: continue
                val noteId = records[pressId]?.touch?.noteId ?: continue
                waitingRelease[lane]?.toList()?.forEach { id ->
                    val r = records[id] ?: return@forEach
                    if (pressOwnerOf(r.touch.noteId) == noteId) {
                        waitingRelease[lane]?.remove(id)
                        update(id) { it.copy(actualNanos = e.atNanos, fate = TouchFate.LOST) }
                    }
                }
            }
            else -> Unit
        }
    }

    private fun onSent(e: ControllerEvent.Sent) {
        val reheld = if (e.plan.breaksRun) e.heldBefore.intersect(e.plan.heldAfter) else emptySet()
        if (e.plan.breaksRun && reheld.size == 1) {
            val lane = reheld.first()
            breaks.indexOfFirst { it.touch.lane == lane && it.fate == TouchFate.HANDED }.takeIf { it >= 0 }?.let { i ->
                val fate = if (e.accepted) TouchFate.SENT else TouchFate.REJECTED
                breaks[i] = breaks[i].copy(actualNanos = e.atNanos, fate = fate)
                records[breaks[i].touch.id] = breaks[i]
            }
        }
        for (change in e.plan.changes()) {
            if (change.lane in reheld) continue
            val at = e.atNanos + change.offsetMs * NS_PER_MS
            val fate = if (e.accepted) TouchFate.SENT else TouchFate.REJECTED
            if (change.down) {
                val id = waitingPress[change.lane]?.removeFirstOrNull() ?: continue
                update(id) { it.copy(actualNanos = at, fate = fate) }
                if (e.accepted) {
                    heldBy[change.lane] = id
                    pressesSent++
                }
            } else {
                val pressId = heldBy.remove(change.lane) ?: continue
                val pressNote = records[pressId]?.touch?.noteId ?: continue
                val queue = waitingRelease[change.lane]
                val id = queue?.firstOrNull { rid -> records[rid]?.touch?.noteId?.let { pressOwnerOf(it) } == pressNote }
                if (id != null) {
                    queue.remove(id)
                    update(id) { it.copy(actualNanos = at, fate = fate) }
                } else {
                    earlyRelease.putIfAbsent(pressNote, at)
                }
            }
        }
    }

    /**
     * Lần nhả [release] tới khi lần nhấn của nó đã gửi mà làn không còn giữ cho nó (đã nhả sớm, bị đặt lại), hoặc lần
     * nhấn không bao giờ được gửi (bị bỏ, bị chặn, bị từ chối): bộ điều khiển sẽ bỏ qua nó.
     */
    private fun laneAlreadyFree(release: TimedTouch): Boolean {
        val owner = pressOwnerOf(release.noteId) ?: return false
        val press = pressOf[owner]?.let { records[it] } ?: return false
        return when (press.fate) {
            TouchFate.SENT -> heldBy[release.lane] != press.touch.id
            TouchFate.DROPPED, TouchFate.BLOCKED, TouchFate.REJECTED, TouchFate.CANCELLED -> true
            else -> false
        }
    }

    /** Nốt có lần nhấn tương ứng với lần nhả mang id [noteId]: chính nó, hoặc đầu nốt giữ khi [noteId] là đuôi. */
    private fun pressOwnerOf(noteId: Int): Int? = headOfTail[noteId] ?: noteId.takeIf { notes[it]?.kind != NoteKind.HOLD_TAIL }

    private inline fun update(id: Long, change: (TouchRecord) -> TouchRecord) {
        val r = records[id] ?: return
        records[id] = change(r)
    }

    /** Lần ngắt thử đã giao cho bộ điều khiển, theo thứ tự. */
    fun breakRecords(): List<TouchRecord> = breaks.toList()

    /** Mỗi nốt một dòng, theo thứ tự chốt. */
    fun rows(): List<NoteRow> {
        val byNote = records.values.filter { it.touch.action != TouchAction.BREAK_RUN }.groupBy { it.touch.noteId }
        return notes.values.map { note ->
            val touches = byNote[note.id].orEmpty()
            val press = touches.firstOrNull { it.touch.action != TouchAction.RELEASE }
            val releases = touches.filter { it.touch.action == TouchAction.RELEASE }
            // Đầu nốt giữ có thể có lần nhả an toàn đã bị hủy và lần nhả thật; lấy lần không bị hủy.
            val release = releases.firstOrNull { it.fate != TouchFate.CANCELLED } ?: releases.firstOrNull()
            NoteRow(note, press, release, earlyRelease[note.id])
        }
    }

    private companion object {
        const val NS_PER_MS = 1_000_000L
    }
}
