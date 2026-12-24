package io.github.ireinamaid150700.skiptale.core.music

/**
 * Kiểu chạm một bài đòi hỏi, tính từ danh sách [notes].
 *
 * Luật tính:
 * - Hai nốt cùng làn và cùng mốc bắt đầu là một lần nhấn, dài bằng nốt dài hơn. `notes` vẫn là số nốt ban đầu.
 * - Mỗi nốt là một lần nhấn ở `startMs` và một lần nhả ở `max(endMs, startMs + tapHoldMs)`.
 * - Sự kiện sắp theo thời gian. Cùng mốc thì nhả trước nhấn, giống Android.
 * - Nốt mới trên một làn còn đang giữ thì làn đó nhả ngay tại mốc của nốt mới, rồi mới nhấn lại.
 * - **Lượt chạm** bắt đầu khi số ngón giữ từ 0 lên 1, kết thúc khi về 0. `maxNewPressesInRun` là số lần nhấn
 *   lớn nhất trong một lượt.
 * - `threeDownsWithinWindow`: xét mọi lần nhấn theo thứ tự thời gian, tính cả mọi làn. Lần nhấn thứ i (i ≥ 3)
 *   được đếm khi `start[i] - start[i-2] < windowMs`.
 * - `threeHeldWithinWindow`: như trên, thêm điều kiện ngay sau lần nhấn đó có từ 3 ngón giữ.
 * - `threeLaneChords`: gom các lần nhấn thành nhóm, mỗi nhóm gồm các lần nhấn cách lần nhấn đầu nhóm không quá
 *   [chordWindowMs]. Đếm các nhóm có từ 3 làn khác nhau trở lên.
 * - Nốt giữ là nốt có [NoteSpan.isHold]. `holdMinMs`, `holdP50Ms`, `holdMaxMs` tính trên `endMs - startMs`,
 *   phân vị rank gần nhất giống `TouchTestScorer.percentile`; không có nốt giữ thì là `null`.
 */
fun touchPattern(
    notes: List<NoteSpan>,
    tapHoldMs: Long = 50,
    windowMs: Long = 300,
    chordWindowMs: Long = 20,
): TouchPattern {
    val spans = notes.groupBy { it.lane to it.startMs }
        .map { (key, same) -> NoteSpan(key.first, key.second, same.maxOf { it.endMs }) }
    // Mốc nhả của từng nốt; nốt mới trên cùng làn cắt mốc nhả của nốt trước về mốc của nó.
    val release = LongArray(spans.size) { maxOf(spans[it].endMs, spans[it].startMs + tapHoldMs) }
    spans.indices.groupBy { spans[it].lane }.values.forEach { idx ->
        val byStart = idx.sortedBy { spans[it].startMs }
        for (k in 0 until byStart.size - 1) {
            val cur = byStart[k]
            val next = spans[byStart[k + 1]].startMs
            if (release[cur] > next) release[cur] = next
        }
    }

    // Thứ tự khai báo của Kind là thứ tự sắp: cùng mốc thì nhả trước nhấn.
    class Event(val timeMs: Long, val kind: Kind, val note: Int)
    val events = buildList {
        spans.indices.forEach { add(Event(spans[it].startMs, Kind.PRESS, it)); add(Event(release[it], Kind.RELEASE, it)) }
    }.sortedWith(compareBy<Event> { it.timeMs }.thenBy { it.kind }.thenBy { spans[it.note].lane })

    var held = 0
    var runPresses = 0
    var maxRun = 0
    val pressTimes = ArrayList<Long>()
    val heldAfter = ArrayList<Int>()
    val pressLanes = ArrayList<Int>()
    for (e in events) {
        if (e.kind == Kind.RELEASE) {
            held--
        } else {
            if (held == 0) runPresses = 0
            held++
            runPresses++
            if (runPresses > maxRun) maxRun = runPresses
            pressTimes += e.timeMs
            heldAfter += held
            pressLanes += spans[e.note].lane
        }
    }

    var threeDowns = 0
    var threeHeld = 0
    for (i in 2 until pressTimes.size) {
        if (pressTimes[i] - pressTimes[i - 2] < windowMs) {
            threeDowns++
            if (heldAfter[i] >= 3) threeHeld++
        }
    }

    var chords = 0
    var i = 0
    while (i < pressTimes.size) {
        var j = i
        val lanes = HashSet<Int>()
        while (j < pressTimes.size && pressTimes[j] - pressTimes[i] <= chordWindowMs) lanes += pressLanes[j++]
        if (lanes.size >= 3) chords++
        i = j
    }

    val holds = spans.filter { it.isHold }.map { it.endMs - it.startMs }.sorted()
    return TouchPattern(
        notes = notes.size,
        maxNewPressesInRun = maxRun,
        threeDownsWithinWindow = threeDowns,
        threeHeldWithinWindow = threeHeld,
        threeLaneChords = chords,
        holdNotes = holds.size,
        holdMinMs = holds.firstOrNull(),
        holdP50Ms = nearestRank(holds, 50),
        holdMaxMs = holds.lastOrNull(),
    )
}

/** Loại sự kiện chạm; thứ tự khai báo quyết định thứ tự khi cùng mốc. */
private enum class Kind { RELEASE, PRESS }
