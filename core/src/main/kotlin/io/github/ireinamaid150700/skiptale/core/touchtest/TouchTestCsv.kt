package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange
import java.util.Locale

/** Lúc lấy mẫu tần số màn hình. */
enum class RefreshPhase { START, MIDDLE, END }

/** Tần số màn hình [hz] lấy mẫu ở [phase], lúc [atNanos]. */
data class RefreshRateSample(val phase: RefreshPhase, val atNanos: Long, val hz: Float)

/**
 * Ghi log một lần chạy ra [out] dạng CSV, một dòng một bản ghi, cột đầu là loại dòng:
 *
 * - `header,khóa,giá trị` (theo thứ tự [header])
 * - `refresh,giai đoạn,nanos,hz`
 * - `gesture,bài,id,sentNanos,heldBefore,heldAfter,strokeCount,changes,outcome,resultNanos,runBreak,newPressesInRun,dueNanos`
 *   (`runBreak` là 0/1; `dueNanos` là lúc định gửi theo kịch bản, trống khi cử chỉ không hẹn giờ, xem
 *   [GestureRecord.dueNanos]);
 *   `changes` là các `làn:D|U@offsetMs` nối bằng `;`
 * - `touch,bài,eventNanos,handledNanos,action,pointerId,pointerCount,x,y,lane,distancePx,deviceId,toolType,flags,pressure`
 *   (cờ ghi thập phân)
 * - `interruption,lý do,nanos`
 * - `rule,bài,nanos,kind,lanes,laneMs,holds,fingersInWindow,delayMs,oldestAgeMs` (một dòng mỗi [RuleRecord]; `lanes` và
 *   `holds` là các số làn nối bằng `;`, `laneMs` là các `làn:ms` nối bằng `;`, ô không có giá trị để trống)
 * - `cancels_per_minute,phút,số lần hủy` (một dòng cho mỗi phút của bài 2, phút tính từ 1; không có dòng nào khi bài 2
 *   chưa chạy, hoặc khi thiếu giờ bắt đầu hay giờ dừng của bài 2; trung bình nằm ở dòng `criterion` của `RANDOM_CANCELS_PER_MINUTE`)
 * - `breaks_per_minute,phút,số lần ngắt lượt` (như `cancels_per_minute`; cử chỉ ngắt bị REJECTED
 *   không tính)
 * - `cancel_events_per_minute,phút,số sự kiện hủy` (như `cancels_per_minute`; mỗi sự kiện `ACTION_CANCEL` màn thử nhận
 *   tính một lần dù có nhiều con trỏ)
 * - `cancel_shadow,bài,cancelNanos,endNanos,số lần hủy,số lần nhấn mất` (một dòng mỗi bóng hủy của bài 2 và bài 3, theo
 *   bài rồi theo giờ, xem [CancelShadow]; `endNanos` trống khi bóng kéo tới hết bài)
 * - `latency,phạm vi,số mẫu,p50,p95,p99,max` (ms; phạm vi: `all` gộp, `press`, `release`, `hold_<ms>_press`,
 *   `hold_<ms>_release`, `send_to_inject`, `inject_to_handled`)
 * - `taps_level,mức giữ ms,số lần nhấn cần nhận,số lần nhận đủ DOWN và UP` (một dòng mỗi mức giữ của bài 1)
 * - `criterion,mã,bài,trạng thái,đo được,ngưỡng,đơn vị`
 * - `system_canceled_events,số sự kiện hủy có cờ FLAG_CANCELED` (mọi bài; lớn hơn 0 nghĩa là hệ thống đã giành chạm)
 * - `dodge,trạng thái,số sự kiện hủy bài 3,số không giải thích được` (luật né của Bài 3, chỉ khi Bài 3 được lên kế
 *   hoạch; trạng thái là `PASSED`, `FAILED` hoặc `NOT_RUN`)
 * - `unavoidable_cancels,nhóm,số lần không né được,số lần bị hủy sau đó` (hai dòng `THREE` rồi `FOUR_PLUS`, ngay sau dòng
 *   `dodge`, chỉ khi Bài 3 đã chạy; lần bị hủy là có sự kiện hủy của Bài 3 trong [UNAVOIDABLE_LOOKBACK_MS] kể từ lúc ghi
 *   dòng UNAVOIDABLE)
 * - `verdict,kết luận,lý do không hợp lệ,nanos`
 *
 * Ô có dấu phẩy, ngoặc kép hoặc xuống dòng được bọc ngoặc kép, ngoặc kép bên trong nhân đôi. Ô trống là `null`.
 * Dòng kết thúc bằng `\n`.
 */
fun writeTouchTestCsv(
    out: Appendable,
    header: List<Pair<String, String>>,
    refreshRates: List<RefreshRateSample>,
    gestures: List<GestureRecord>,
    touches: List<TouchRecord>,
    interruptions: List<Interruption>,
    report: TouchTestReport,
    rules: List<RuleRecord> = emptyList(),
) {
    fun row(vararg cells: Any?) {
        cells.joinTo(out, ",") { csvCell(it) }
        out.append('\n')
    }
    header.forEach { (k, v) -> row("header", k, v) }
    refreshRates.forEach { row("refresh", it.phase, it.atNanos, it.hz) }
    gestures.forEach {
        row(
            "gesture", it.part, it.id, it.sentNanos, it.heldBefore, it.heldAfter, it.strokeCount,
            it.changes.joinToString(";") { c -> changeText(c) }, it.outcome, it.resultNanos,
            if (it.runBreak) 1 else 0, it.newPressesInRun, it.dueNanos,
        )
    }
    touches.forEach {
        row(
            "touch", it.part, it.eventNanos, it.handledNanos, it.action, it.pointerId, it.pointerCount,
            it.x, it.y, it.lane, it.distancePx, it.deviceId, it.toolType, it.flags, it.pressure,
        )
    }
    interruptions.forEach { row("interruption", it.reason, it.atNanos) }
    rules.forEach {
        row(
            "rule", it.part, it.atNanos, it.kind, it.lanes.sorted().joinToString(";"),
            it.laneMs.entries.sortedBy { e -> e.key }.joinToString(";") { e -> "${e.key}:${e.value}" },
            it.holds.sorted().joinToString(";"), it.fingersInWindow, it.delayMs, it.oldestAgeMs,
        )
    }
    report.cancelsByMinute.forEach { row("cancels_per_minute", it.minute, it.count) }
    report.runBreaksByMinute.forEach { row("breaks_per_minute", it.minute, it.count) }
    report.cancelEventsByMinute.forEach { row("cancel_events_per_minute", it.minute, it.count) }
    report.cancelShadows.forEach {
        row("cancel_shadow", it.part, it.cancelNanos, it.endNanos.takeIf { e -> e != Long.MAX_VALUE }, it.cancels, it.lostPresses)
    }
    fun latency(scope: String, s: LatencyStats?) {
        if (s != null) row("latency", scope, s.count, s.p50Ms?.let(::num), s.p95Ms?.let(::num), s.p99Ms?.let(::num), s.maxMs?.let(::num))
    }
    latency("all", report.tapLatency)
    latency("press", report.tapPress)
    latency("release", report.tapRelease)
    report.tapLevels.forEach {
        latency("hold_${it.holdMs}_press", it.press)
        latency("hold_${it.holdMs}_release", it.release)
    }
    latency("send_to_inject", report.sendToInject)
    latency("inject_to_handled", report.injectToHandled)
    report.tapLevels.forEach { row("taps_level", it.holdMs, it.expected, it.received) }
    report.criteria.forEach {
        row("criterion", it.code, it.part, it.status, it.measured?.let(::num), it.threshold?.let(::num), it.unit)
    }
    row("system_canceled_events", report.systemCanceledEvents)
    report.dodge?.let { d ->
        row("dodge", d.status, d.cancelEvents, d.unexplainedCancels)
        d.unavoidableCancels.forEach { row("unavoidable_cancels", it.fingers, it.cases, it.cancelled) }
    }
    row("verdict", report.verdict, report.invalidReason, report.invalidAtNanos)
}

private fun changeText(c: PlannedChange) = "${c.lane}:${if (c.down) 'D' else 'U'}@${c.offsetMs}"

private fun num(v: Double): String =
    if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString() else String.format(Locale.ROOT, "%.3f", v)

private fun csvCell(v: Any?): String {
    val s = when (v) {
        null -> ""
        is Double -> num(v)
        else -> v.toString()
    }
    return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}
