package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange
import java.util.zip.GZIPInputStream

/**
 * Bộ đọc log CSV của màn Thử chạm, chỉ dùng trong test: dựng lại [TouchTestInput] từ file ghi bởi [writeTouchTestCsv].
 * Kịch bản dựng lại từ seed trong header (`seed.taps`, `seed.random`).
 */
class CsvLog(val rows: List<List<String>>) {
    fun kind(k: String): List<List<String>> = rows.filter { it[0] == k }

    val header: Map<String, String> get() = kind("header").associate { it[1] to it[2] }

    /** Đọc lại đầu vào bộ chấm. */
    fun toInput(): TouchTestInput {
        val h = header
        val lanes = h.getValue("lanes").split(' ').map { p -> p.split(',').let { LanePoint(it[0].toFloat(), it[1].toFloat()) } }
        val starts = TouchTestPart.entries.mapNotNull { part -> h["part.start.nanos.$part"]?.let { part to it.toLong() } }.toMap()
        val ends = TouchTestPart.entries.mapNotNull { part -> h["part.end.nanos.$part"]?.let { part to it.toLong() } }.toMap()
        // Bài nào có `seed.<bài>` trong header là bài đã lên kế hoạch.
        val scenarios = TouchTestPart.entries.mapNotNull { part ->
            h["seed.${part.name.lowercase()}"]?.let { part to generateScenario(part, it.toLong()) }
        }.toMap()
        return TouchTestInput(
            lanePoints = lanes,
            scenarios = scenarios,
            gestures = kind("gesture").map(::gesture),
            touches = kind("touch").map(::touch),
            interruptions = kind("interruption").map { Interruption(InvalidReason.valueOf(it[1]), it[2].toLong()) },
            partStartNanos = starts,
            partEndNanos = ends,
            accessibilityFlagSupported = h.getValue("accessibility.flag.supported").toBoolean(),
            rules = kind("rule").map(::rule),
        )
    }

    private fun rule(c: List<String>) = RuleRecord(
        part = TouchTestPart.valueOf(c[1]), atNanos = c[2].toLong(), kind = RuleKind.valueOf(c[3]),
        lanes = c[4].toIntSet(), laneMs = c[5].toLaneMs(), holds = c[6].toIntSet(),
        fingersInWindow = c[7].toIntOrNull(), delayMs = c[8].toLongOrNull(), oldestAgeMs = c.getOrNull(9)?.toLongOrNull(),
    )

    private fun String.toIntSet(): Set<Int> = if (isEmpty()) emptySet() else split(';').map { it.toInt() }.toSet()

    private fun String.toLaneMs(): Map<Int, Long> =
        if (isEmpty()) emptyMap() else split(';').associate { it.substringBefore(':').toInt() to it.substringAfter(':').toLong() }

    /** Một dòng `gesture`; log ghi trước khi có cột `dueNanos` thì `dueNanos` là `null`. */
    fun gesture(c: List<String>) = GestureRecord(
        part = TouchTestPart.valueOf(c[1]), id = c[2].toLong(), sentNanos = c[3].toLong(),
        heldBefore = c[4].toInt(), heldAfter = c[5].toInt(), strokeCount = c[6].toInt(),
        changes = if (c[7].isEmpty()) emptyList() else c[7].split(';').map { t ->
            val (lane, rest) = t.split(':')
            val (dir, offset) = rest.split('@')
            PlannedChange(lane.toInt(), dir == "D", offset.toLong())
        },
        outcome = c[8].takeIf { it.isNotEmpty() }?.let { GestureOutcome.valueOf(it) },
        resultNanos = c[9].toLongOrNull(), runBreak = c[10] == "1", newPressesInRun = c[11].toInt(),
        dueNanos = c.getOrNull(12)?.toLongOrNull(),
    )

    private fun touch(c: List<String>) = TouchRecord(
        part = c[1].takeIf { it.isNotEmpty() }?.let { TouchTestPart.valueOf(it) },
        eventNanos = c[2].toLong(), handledNanos = c[3].toLong(), action = TouchAction.valueOf(c[4]),
        pointerId = c[5].toInt(), pointerCount = c[6].toInt(), x = c[7].toFloat(), y = c[8].toFloat(),
        lane = c[9].toIntOrNull(), distancePx = c[10].toFloat(), deviceId = c[11].toInt(), toolType = c[12].toInt(),
        flags = c[13].toInt(), pressure = c[14].toFloat(),
    )

    companion object {
        /** Đọc file `.csv.gz` trong resources của test, ví dụ `touchtest/x.csv.gz`. */
        fun fromResource(path: String): CsvLog {
            val stream = checkNotNull(CsvLog::class.java.classLoader.getResourceAsStream(path)) { "missing resource $path" }
            val text = GZIPInputStream(stream).use { it.readBytes().toString(Charsets.UTF_8) }
            return CsvLog(parseCsv(text))
        }

        /** Tách CSV theo quy tắc của [writeTouchTestCsv]: ô có ngoặc kép, ngoặc kép bên trong nhân đôi. */
        fun parseCsv(text: String): List<List<String>> {
            val rows = ArrayList<List<String>>()
            var row = ArrayList<String>()
            val cell = StringBuilder()
            var quoted = false
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                when {
                    quoted && ch == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                    quoted && ch == '"' -> quoted = false
                    quoted -> cell.append(ch)
                    ch == '"' -> quoted = true
                    ch == ',' -> { row.add(cell.toString()); cell.clear() }
                    ch == '\n' -> {
                        row.add(cell.toString()); cell.clear()
                        rows.add(row); row = ArrayList()
                    }
                    ch == '\r' -> Unit
                    else -> cell.append(ch)
                }
                i++
            }
            if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
            return rows
        }
    }
}
