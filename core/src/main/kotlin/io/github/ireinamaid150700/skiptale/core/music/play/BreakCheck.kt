package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.music.MissSignal

/**
 * Một lần ngắt thử đối với các tín hiệu trượt quanh nó, để đọc kết quả ngắt thử của Lần B (Tech lead, #16): ngắt làm hỏng
 * nốt giữ thì có Thất Bại cùng làn từ lúc ngắt tới đuôi + [afterTailMs][checkBreaks].
 *
 * @property breakAtNanos lúc gửi cử chỉ ngắt thật; `null` khi không gửi (khi đó dùng giờ định gửi để đếm).
 * @property tailArrivalNanos lúc đuôi của nốt giữ tới vạch; `null` khi không thấy đuôi (nốt quá hạn giữ).
 * @property windowEndNanos hết cửa sổ đếm: đuôi + `afterTailMs`; `null` khi không thấy đuôi.
 * @property redRingsSameLane số vòng đỏ ở cùng làn trong cửa sổ.
 * @property comboDrops số lần combo giảm trong cửa sổ (combo không cho biết làn).
 */
data class BreakCheck(
    val record: TouchRecord,
    val breakAtNanos: Long?,
    val tailArrivalNanos: Long?,
    val windowEndNanos: Long?,
    val redRingsSameLane: Int,
    val comboDrops: Int,
)

/**
 * Đối mỗi lần ngắt thử đã giao ([breaks], của một đoạn chơi) với [signals] cùng đoạn. Đuôi của nốt giữ là nốt đuôi đầu
 * tiên cùng làn tới vạch sau đầu nốt (trong [rows] của cùng đoạn). Cửa sổ đếm từ lúc ngắt (lúc gửi thật, không có thì giờ
 * định gửi) tới đuôi + [afterTailMs]; không thấy đuôi thì không đếm.
 */
fun checkBreaks(
    breaks: List<TouchRecord>,
    rows: List<NoteRow>,
    signals: List<MissSignal>,
    afterTailMs: Long = 200,
): List<BreakCheck> {
    val notes = rows.map { it.note }
    return breaks.map { record ->
        val head = notes.firstOrNull { it.id == record.touch.noteId }
        val tail = head?.let { h ->
            notes.filter { it.kind == NoteKind.HOLD_TAIL && it.lane == h.lane && it.arrivalNanos > h.arrivalNanos }
                .minByOrNull { it.arrivalNanos }
        }
        val from = record.actualNanos ?: record.touch.atNanos
        val end = tail?.let { it.arrivalNanos + afterTailMs * NS_PER_MS }
        val inWindow = if (end == null) emptyList() else signals.filter { it.atNanos in from..end }
        BreakCheck(
            record = record,
            breakAtNanos = record.actualNanos,
            tailArrivalNanos = tail?.arrivalNanos,
            windowEndNanos = end,
            redRingsSameLane = inWindow.count { it is MissSignal.RedRing && it.lane == record.touch.lane },
            comboDrops = inWindow.count { it is MissSignal.ComboDropped },
        )
    }
}

private const val NS_PER_MS = 1_000_000L
