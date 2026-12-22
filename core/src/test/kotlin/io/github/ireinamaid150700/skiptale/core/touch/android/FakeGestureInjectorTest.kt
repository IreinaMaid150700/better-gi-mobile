package io.github.ireinamaid150700.skiptale.core.touch.android

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.StrokePlan
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Kiểm bộ giả theo quy tắc của Android (nguồn dẫn trong [AndroidGestureSimulator]).
 * Mỗi test âm ghi rõ dòng nguồn quyết định kết quả. Số dòng theo android-14.0.0_r1.
 */
class FakeGestureInjectorTest {
    private val sim = AndroidGestureSimulator()
    private val fake = FakeGestureInjector(sim)
    private val screen get() = sim.screen

    private fun pt(lane: Int) = LanePoint(100f + lane * 50f, 200f + lane * 10f)

    private fun newStroke(lane: Int, start: Long, dur: Long, will: Boolean, at: LanePoint = pt(lane)) =
        StrokePlan(lane, at, start, dur, continuesPrevious = false, willContinue = will)

    private fun contStroke(lane: Int, start: Long, dur: Long, will: Boolean, at: LanePoint = pt(lane)) =
        StrokePlan(lane, at, start, dur, continuesPrevious = true, willContinue = will)

    private fun send(id: Long, vararg s: StrokePlan) = fake.dispatch(id, GesturePlan(s.toList()))

    private fun run(ms: Long) = sim.scheduler.runFor(ms)

    private fun outcomeOf(id: Long) = fake.outcomes.filter { it.id == id }.map { it.outcome }

    /** Giữ hai ngón ở làn 0 và 1 bằng một cử chỉ thường rồi chờ xong. */
    private fun holdLanes01() {
        assertThat(send(1, newStroke(0, 0, 1, true), newStroke(1, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.touching.keys).containsExactly(0, 1)
    }

    // ------------------------------------------------------------------ dương

    @Test
    fun `chạm đơn được nhận, nhấn rồi nhả đúng lúc`() {
        assertThat(send(1, newStroke(0, 0, 50, false))).isTrue()
        // Chưa có kết quả nào trong lúc gọi (Android báo qua Handler).
        assertThat(fake.outcomes).isEmpty()
        run(100)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        // MEI dòng 217-219: sự kiện xếp theo giờ tiêm (1 ms sau lúc gửi) cộng giờ của bước.
        assertThat(screen.transitions.map { Triple(it.timeMs, it.pointerId, it.down) })
            .containsExactly(Triple(1L, 0, true), Triple(51L, 0, false)).inOrder()
        assertThat(screen.touching).isEmpty()
        assertThat(screen.anomalies).isEmpty()
        assertThat(screen.dropped).isEmpty()
    }

    @Test
    fun `giữ rồi nối từng bước rồi nhả đều được nhận`() {
        assertThat(send(1, newStroke(0, 0, 1, true))).isTrue()
        run(20)
        assertThat(screen.touchedPoints).containsExactly(100 to 200)

        // Làn 0 nối, làn 1 là nét mới bắt đầu ở 1 ms.
        assertThat(send(2, contStroke(0, 0, 1, true), newStroke(1, 1, 1, true))).isTrue()
        run(20)
        assertThat(screen.touchedPoints).containsExactly(100 to 200, 150 to 210).inOrder()

        // Nhả làn 0, làn 1 nối tiếp.
        assertThat(send(3, contStroke(0, 0, 1, false), contStroke(1, 0, 1, true))).isTrue()
        run(20)
        assertThat(screen.touchedPoints).containsExactly(150 to 210)

        // Nhả nốt.
        assertThat(send(4, contStroke(1, 0, 1, false))).isTrue()
        run(20)
        assertThat(screen.touching).isEmpty()

        assertThat(fake.outcomes.map { it.outcome }).containsExactly(
            GestureOutcome.COMPLETED, GestureOutcome.COMPLETED, GestureOutcome.COMPLETED, GestureOutcome.COMPLETED,
        )
        assertThat(screen.anomalies).isEmpty()
        assertThat(screen.dropped).isEmpty()
        // Pointer id của làn 1 không đổi từ lúc nhấn tới lúc nhả (MEI dòng 268-275).
        val l1 = screen.transitions.filter { it.x == 150f }
        assertThat(l1.map { it.pointerId }.distinct()).hasSize(1)
    }

    @Test
    fun `hợp âm ba ngón cùng lúc ra DOWN rồi POINTER_DOWN`() {
        assertThat(send(1, newStroke(0, 0, 40, false), newStroke(1, 0, 40, false), newStroke(2, 0, 40, false))).isTrue()
        run(100)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        val downs = screen.received.map { it.second }
        // MEI dòng 443-461 (appendDownEvents) và 415-441 (appendUpEvents).
        assertThat(downs.map { it.action }).containsExactly(
            SimAction.DOWN, SimAction.POINTER_DOWN, SimAction.POINTER_DOWN,
            SimAction.POINTER_UP, SimAction.POINTER_UP, SimAction.UP,
        ).inOrder()
        assertThat(screen.transitions.filter { it.down }.map { it.pointerId }).containsExactly(0, 1, 2).inOrder()
        assertThat(screen.touching).isEmpty()
        assertThat(screen.anomalies).isEmpty()
    }

    @Test
    fun `tọa độ làm tròn như Math round`() {
        // GD dòng 157-158. 10.5 làm tròn lên 11, 20.4 xuống 20.
        send(1, newStroke(0, 0, 1, true, LanePoint(10.5f, 20.4f)))
        run(20)
        assertThat(screen.touchedPoints).containsExactly(11 to 20)
        // Nối nét với tọa độ lệch dưới nửa pixel nhưng cùng điểm sau khi làm tròn thì được nhận (MEI dòng 285-286
        // so sánh tọa độ đã làm tròn).
        send(2, contStroke(0, 0, 1, false, LanePoint(10.6f, 20.3f)))
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `mười ngón cùng lúc được nhận đủ, ngón thứ mười một mang id 10 vẫn được nhận`() {
        // 10 ngón: id 0..9 (MEI dòng 506-516).
        send(1, *Array(10) { newStroke(it, 0, 30, false) })
        run(100)
        assertThat(screen.transitions.filter { it.down }.map { it.pointerId }).containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9).inOrder()
        assertThat(screen.dropped).isEmpty()
        assertThat(screen.touching).isEmpty()
        // Ngón thứ 11: id 10 hợp lệ (IDP dòng 215: id ≤ 31), nên Android không từ chối.
        send(2, *Array(11) { newStroke(it, 0, 30, false) })
        run(100)
        assertThat(screen.transitions.last { it.down }.pointerId).isEqualTo(10)
        assertThat(screen.dropped).isEmpty()
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
    }

    // ------------------------------------------------------------------ âm: bộ giả phải từ chối hoặc hủy

    @Test
    fun `thiếu nét của một ngón đang giữ thì cử chỉ nối bị hủy và mọi ngón nhả`() {
        holdLanes01()
        // Chỉ nối làn 0, bỏ làn 1. MEI dòng 298-303: số nét nối (1) trừ số chạm đang giữ (2) khác 0 -> false;
        // dòng 205-207: hủy hết và báo thất bại.
        assertThat(send(2, contStroke(0, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
        assertThat(screen.received.map { it.second.action }.last()).isEqualTo(SimAction.CANCEL)
        assertThat(sim.injectorHeldCount).isEqualTo(0)
    }

    @Test
    fun `nối nét sai tọa độ thì bị hủy và mọi ngón nhả`() {
        holdLanes01()
        // MEI dòng 284-290: tọa độ (đã làm tròn) khác điểm cuối của nét trước -> false.
        assertThat(
            send(2, contStroke(0, 0, 1, true, LanePoint(101f, 200f)), contStroke(1, 0, 1, true)),
        ).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `nét mới ở 0 ms trong cử chỉ nối tiếp bị hủy khi các nét giữ đều có mặt`() {
        holdLanes01()
        // MEI dòng 295: `numContinuedStrokes++` đếm cả nét mới ở bước đầu, nên 3 khác 2 chạm đang giữ -> false.
        assertThat(
            send(2, contStroke(0, 0, 1, true), contStroke(1, 0, 1, true), newStroke(2, 0, 1, true)),
        ).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `nét mới ở 0 ms thay cho nét giữ bị thiếu lại KHÔNG bị từ chối nhưng chỉ số con trỏ sai`() {
        holdLanes01()
        // Android không từ chối: MEI dòng 295 đếm nét mới như nét nối, nên 2 nét (làn 0 nối + làn 2 mới) khớp
        // 2 chạm đang giữ dù làn 1 bị bỏ. Cử chỉ được báo hoàn thành.
        assertThat(send(2, contStroke(0, 0, 1, true), newStroke(2, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        // Hậu quả: POINTER_DOWN mang chỉ số 1 (vị trí trong bước, MEI dòng 456) trỏ vào con trỏ của làn 1 vừa giữ.
        assertThat(screen.anomalies).isNotEmpty()
        assertThat(screen.anomalies.joinToString()).contains("POINTER_DOWN")
    }

    @Test
    fun `nét mới đứng trước nét nối làm chỉ số POINTER_DOWN sai`() {
        holdLanes01()
        // Nét mới ở 1 ms (đúng quy tắc) nhưng xếp đầu danh sách: chỉ số hành động lấy theo vị trí trong bước
        // (MEI dòng 456) là 0, còn con trỏ mới nằm ở vị trí 2 trong mảng điểm cuối.
        assertThat(
            send(2, newStroke(2, 1, 1, true), contStroke(0, 0, 1, true), contStroke(1, 0, 1, true)),
        ).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.anomalies.joinToString()).contains("POINTER_DOWN")
    }

    @Test
    fun `nét mới đứng sau mọi nét nối thì chỉ số POINTER_DOWN đúng`() {
        holdLanes01()
        assertThat(
            send(2, contStroke(0, 0, 1, true), contStroke(1, 0, 1, true), newStroke(2, 1, 1, true)),
        ).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.anomalies).isEmpty()
        assertThat(screen.touching.keys).containsExactly(0, 1, 2)
    }

    @Test
    fun `quá 20 nét thì Builder ném lỗi và không gửi gì`() {
        // GD dòng 195-201: nét thứ 21 ném IllegalStateException.
        val strokes = Array(21) { newStroke(it, 0, 30, false) }
        assertThat(send(1, *strokes)).isFalse()
        val rec = fake.dispatches.single()
        assertThat(rec.accepted).isFalse()
        assertThat(rec.buildError).contains("too many strokes")
        run(100)
        assertThat(screen.received).isEmpty()
        assertThat(fake.outcomes).isEmpty()
    }

    @Test
    fun `quá 10 ngón chạm cùng lúc thì ngón từ thứ 12 bị InputDispatcher bỏ vì trùng id`() {
        // 12 nét hợp lệ với Builder (≤ 20). MEI dòng 506-516: ngón 11 và 12 đều nhận id 10.
        // IDP dòng 219-221: sự kiện có hai id trùng nhau bị từ chối khi tiêm.
        send(1, *Array(12) { newStroke(it, 0, 30, false) })
        run(100)
        // Android báo hoàn thành vì Java không biết sự kiện bị bỏ (MEI không đọc kết quả tiêm).
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.dropped).isNotEmpty()
        assertThat(screen.dropped.map { it.reason }.toSet()).contains("Motion event has duplicate pointer id 10")
        assertThat(screen.transitions.count { it.down }).isLessThan(12)
    }

    @Test
    fun `cử chỉ thường đến khi cử chỉ trước còn sự kiện chờ thì cử chỉ trước bị hủy`() {
        // A: một chạm 500 ms, nhả ở 501 ms. B thường đến lúc 100 ms.
        send(1, newStroke(0, 0, 500, false))
        run(100)
        assertThat(screen.touching.keys).containsExactly(0)
        assertThat(sim.pendingEventCount).isEqualTo(1)
        assertThat(send(2, newStroke(3, 0, 20, false))).isTrue()
        run(30)
        // MEI dòng 210-214, 332-340: bỏ sự kiện chờ, gửi CANCEL, báo hủy cho A.
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.received.map { it.second.action }).contains(SimAction.CANCEL)
        // B vẫn chạy bình thường sau đó.
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.touching).isEmpty()
        // Không còn sự kiện nhả muộn của A (làn 0, x = 100): A không bao giờ nhả bằng UP, chỉ bị CANCEL.
        run(1000)
        assertThat(screen.transitions.filter { !it.down && it.x == 100f }).isEmpty()
    }

    @Test
    fun `cử chỉ thường đến khi đang giữ ngón thì các ngón bị hủy lặng lẽ`() {
        holdLanes01()
        // MEI dòng 341-344: không còn sự kiện chờ nhưng còn chạm đang giữ: gửi CANCEL, không báo ai
        // (cử chỉ giữ đã báo hoàn thành từ trước).
        assertThat(send(2, newStroke(4, 0, 20, false))).isTrue()
        run(50)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.received.map { it.second.action }).contains(SimAction.CANCEL)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `chạm tay giữa lúc tiêm hủy cử chỉ đang chờ`() {
        send(1, newStroke(0, 0, 500, false))
        run(100)
        sim.realTouch() // MEI dòng 134
        run(10)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `chạm tay khi đang giữ ngón không báo ai, cử chỉ nối kế tiếp mới bị hủy`() {
        holdLanes01()
        sim.realTouch() // MEI dòng 341-344
        run(10)
        assertThat(screen.touching).isEmpty()
        assertThat(fake.outcomes.map { it.id }).containsExactly(1L) // không có báo hủy nào mới
        // Cử chỉ nối kế tiếp: MEI dòng 259 (mNumLastTouchPoints == 0) -> false.
        assertThat(send(2, contStroke(0, 0, 1, true), contStroke(1, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
    }

    @Test
    fun `nối giữ nguyên mọi ngón không đổi gì thì báo hủy dù ngón vẫn giữ trên màn`() {
        send(1, newStroke(0, 0, 1, true))
        run(20)
        // Không có MOVE, UP, DOWN nào -> danh sách sự kiện rỗng -> MEI dòng 220-223 báo thất bại,
        // nhưng prepareToContinue đã giữ nguyên trạng thái nên ngón vẫn chạm.
        assertThat(send(2, contStroke(0, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching.keys).containsExactly(0)
    }

    @Test
    fun `id con trỏ cạn khi luôn có một ngón giữ, hai ngón mới chồng nhau sau đó bị bỏ`() {
        // Làn 0 giữ suốt. MEI dòng 436-438 và 346: bảng nét -> id chỉ xóa khi mọi ngón nhả, nên id của ngón
        // đã nhả không được dùng lại; sau 10 id thì mọi ngón mới nhận id 10 (dòng 506-516).
        send(1, newStroke(0, 0, 1, true))
        run(20)
        var id = 2L
        for (lane in 1..12) {
            assertThat(send(id++, contStroke(0, 0, 1, true), newStroke(lane, 1, 1, true))).isTrue()
            run(20)
            assertThat(send(id++, contStroke(0, 0, 1, true), contStroke(lane, 0, 1, false))).isTrue()
            run(20)
        }
        assertThat(fake.outcomes.all { it.outcome == GestureOutcome.COMPLETED }).isTrue()
        assertThat(screen.transitions.filter { it.down }.map { it.pointerId })
            .containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 10, 10).inOrder()
        assertThat(screen.dropped).isEmpty()
        // Hai ngón mới cùng lúc: cả hai id 10 -> sự kiện trùng id bị bỏ, ngón thứ hai không bao giờ chạm.
        assertThat(send(id++, contStroke(0, 0, 1, true), newStroke(20, 1, 1, true), newStroke(21, 1, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(id - 1)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.dropped.map { it.reason }).contains("Motion event has duplicate pointer id 10")
        assertThat(screen.touching.keys).containsExactly(0, 10)
    }

    @Test
    fun `dịch vụ chưa kết nối thì dispatch trả false`() {
        sim.connected = false // AS dòng 1225-1228
        assertThat(send(1, newStroke(0, 0, 10, false))).isFalse()
        run(50)
        assertThat(screen.received).isEmpty()
    }

    @Test
    fun `nối nét không dựa trên nét trước còn willContinue thì lỗi dựng`() {
        send(1, newStroke(0, 0, 10, false))
        run(50)
        // GD dòng 370-373: chỉ nét willContinue mới nối được.
        assertThat(send(2, contStroke(0, 0, 1, false))).isFalse()
        assertThat(fake.dispatches.last().buildError).contains("willContinue")
    }

    // ------------------------------------------------------------------ ràng buộc của StrokeDescription / Builder

    @Test
    fun `ràng buộc của StrokeDescription và Builder`() {
        // GD dòng 284-291.
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(1f, 1f, 0, 0) } // duration > 0
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(1f, 1f, -1, 5) } // start >= 0
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(-1f, 1f, 0, 5) } // tọa độ không âm
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(1f, -1f, 0, 5) }
        // GD dòng 370-373.
        assertThrows(IllegalStateException::class.java) { sim.stroke(1f, 1f, 0, 5).continueStroke(1f, 1f, 0, 5, false) }
        // GD dòng 226-228.
        assertThrows(IllegalStateException::class.java) { GestureDescription.Builder().build() }
        // GD dòng 205-209: tổng thời lượng tính tới mốc kết thúc muộn nhất, tối đa 60 s.
        sim.gesture(sim.stroke(1f, 1f, 0, 60_000))
        assertThrows(IllegalStateException::class.java) { sim.gesture(sim.stroke(1f, 1f, 1, 60_000)) }
        assertThrows(IllegalStateException::class.java) { sim.gesture(sim.stroke(1f, 1f, 59_000, 2_000)) }
    }

    @Test
    fun `các bước theo mốc nét và nhịp lấy mẫu`() {
        // GD dòng 568-591: chạm dài 50 ms với nhịp 16 ms ra các bước 0, 16, 32, 48, 50.
        val g = sim.gesture(sim.stroke(5f, 5f, 0, 50))
        assertThat(g.toSteps(16).map { it.timeSinceGestureStart }).containsExactly(0L, 16L, 32L, 48L, 50L).inOrder()
        // Nét nối một ms: bước ở 0 và 1.
        val h = sim.gesture(sim.stroke(5f, 5f, 0, 1, true))
        assertThat(h.toSteps(16).map { it.timeSinceGestureStart }).containsExactly(0L, 1L).inOrder()
        // Điểm bắt đầu và kết thúc đúng cờ (GD dòng 151-155).
        val first = h.toSteps(16)
        assertThat(first[0].touchPoints.single().isStartOfPath).isTrue()
        assertThat(first[1].touchPoints.single().isEndOfPath).isFalse() // willContinue
    }
}
