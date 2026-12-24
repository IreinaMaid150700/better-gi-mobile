package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.ControllerTimer
import io.github.ireinamaid150700.skiptale.core.touch.GestureDispatcher
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.MultiLaneTouchController
import io.github.ireinamaid150700.skiptale.core.touch.TouchRules

/**
 * Phần chạm của một đoạn chơi, chạy trên luồng chạm. Một đoạn kéo dài từ lúc bắt đầu (hay chơi tiếp) tới lúc tạm dừng
 * hay kết thúc. Chơi tiếp sau tạm dừng thì tạo [TouchPlayer] mới, vì làn có thể đã dời, còn engine mới thì đếm mã nốt và
 * mã lệnh lại từ 1. Không an toàn đa luồng.
 *
 * - [onFrame] nhận kết quả một khung của [NoteEngine]: ghi nốt, hủy lệnh đã bỏ, rồi xếp lệnh mới vào hàng đợi
 *   ([TouchTimeline]).
 * - [runDue] giao các lô tới giờ cho bộ điều khiển chạm ([MultiLaneTouchController]). Bên gọi hẹn lần gọi kế tiếp theo
 *   giờ mà hàm trả về.
 * - Mọi sự kiện của bộ điều khiển được ghép vào log theo nốt ([NoteLog]). Dòng UNAVOIDABLE hay RISKY và lúc bắt đầu lượt
 *   chạm được đưa vào [misses], để gắn lần trượt với luật né.
 * - [stop] bỏ mọi lệnh chưa gửi và nhả mọi làn.
 *
 * @param misses bộ gắn lần trượt, dùng chung cho mọi đoạn của một lần chơi.
 * @param listener nhận mọi sự kiện của bộ điều khiển, sau khi đã ghi vào log theo nốt.
 */
class TouchPlayer(
    lanes: List<LanePoint>,
    dispatcher: GestureDispatcher,
    private val clockNanos: () -> Long,
    timer: ControllerTimer,
    private val misses: MissAttribution,
    rules: TouchRules = TouchRules(),
    private val listener: (ControllerEvent) -> Unit = {},
) {
    private val timeline = TouchTimeline()
    private val log = NoteLog()
    private val controller =
        MultiLaneTouchController(lanes, dispatcher, clockNanos, timer, rules, ::onControllerEvent, timeline::plannedRelease)

    /** Làn có điểm chạm nằm trong nút nổi: lệnh vào các làn này không gửi (xem [TouchTimeline.blockedLanes]). */
    var blockedLanes: Set<Int>
        get() = timeline.blockedLanes
        set(value) {
            timeline.blockedLanes = value
        }

    /** Số lần nhấn đã gửi trong đoạn này. */
    val pressesSent: Int get() = log.pressesSent

    /** Bộ điều khiển chạm, để chuyển kết quả cử chỉ ([MultiLaneTouchController.onGestureResult]) về. */
    val gestures: MultiLaneTouchController get() = controller

    /** Kết quả khung [frame] của engine. Khung trùng thì không có gì. */
    fun onFrame(frame: NoteFrame) {
        frame.notes.forEach(log::onNote)
        if (frame.cancel.isNotEmpty()) log.onCancelled(timeline.cancel(frame.cancel))
        if (frame.touches.isNotEmpty()) {
            log.onScheduled(frame.touches)
            timeline.add(frame.touches)
        }
    }

    /** Giao mọi lệnh đã tới giờ lúc [nowNanos]. Trả giờ của lệnh kế tiếp, hoặc `null` khi hàng đợi trống. */
    fun runDue(nowNanos: Long): Long? {
        for (due in timeline.takeDue(nowNanos)) {
            when (due) {
                is DueTouch.Batch -> {
                    log.onHanded(due.touches, clockNanos())
                    controller.apply(due.pressed, due.released, due.short, due.dueNanos)
                }
                is DueTouch.Break -> {
                    log.onHanded(listOf(due.touch), clockNanos())
                    controller.breakRun(due.touch.lane, due.dueNanos)
                }
                is DueTouch.Blocked -> log.onBlocked(due.touch)
            }
        }
        return timeline.nextDueNanos()
    }

    /**
     * Kết thúc đoạn: lệnh chưa gửi bị bỏ (ghi CANCELLED), rồi mọi làn đang giữ được nhả bằng một cử chỉ. Sau đó không gọi
     * [onFrame] hay [runDue] nữa.
     */
    fun stop() {
        log.onCancelled(timeline.clear())
        controller.stop()
    }

    /** Mỗi nốt một dòng, theo thứ tự chốt. */
    fun rows(): List<NoteRow> = log.rows()

    /** Lần ngắt thử đã giao cho bộ điều khiển. */
    fun breakRecords(): List<TouchRecord> = log.breakRecords()

    private fun onControllerEvent(e: ControllerEvent) {
        log.onControllerEvent(e)
        when (e) {
            is ControllerEvent.Unavoidable -> misses.onRule(e.atNanos, RiskKind.UNAVOIDABLE)
            is ControllerEvent.Risky -> misses.onRule(e.atNanos, RiskKind.RISKY)
            // Lượt chạm mới bắt đầu khi cử chỉ nhấn lúc không còn ngón nào, hoặc khi cử chỉ ngắt lượt.
            is ControllerEvent.Sent -> if (e.accepted && (e.plan.breaksRun || (e.heldBefore.isEmpty() && e.plan.changes().any { it.down }))) {
                misses.onRunStart(e.atNanos)
            }
            else -> Unit
        }
        listener(e)
    }
}
