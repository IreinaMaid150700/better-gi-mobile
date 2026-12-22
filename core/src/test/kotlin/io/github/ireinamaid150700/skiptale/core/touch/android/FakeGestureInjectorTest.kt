package io.github.ireinamaid150700.skiptale.core.touch.android

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.StrokePlan
import io.github.ireinamaid150700.skiptale.core.touch.planRunBreak
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Kiểm bộ giả theo quy tắc của Android (nguồn dẫn trong [AndroidGestureSimulator]).
 * Mỗi test âm ghi rõ dòng nguồn quyết định kết quả. Dẫn chiếu `<tên>14:<dòng>` như ở AndroidGestureSimulator.kt (tag android-14.0.0_r1).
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
    fun `single tap is accepted and presses then releases on time`() {
        assertThat(send(1, newStroke(0, 0, 50, false))).isTrue()
        // Chưa có kết quả nào trong lúc gọi (Android báo qua Handler).
        assertThat(fake.outcomes).isEmpty()
        run(100)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        // MEI14:217-219: sự kiện xếp theo giờ tiêm (1 ms sau lúc gửi) cộng giờ của bước.
        assertThat(screen.transitions.map { Triple(it.timeMs, it.pointerId, it.down) })
            .containsExactly(Triple(1L, 0, true), Triple(51L, 0, false)).inOrder()
        assertThat(screen.touching).isEmpty()
        assertThat(screen.anomalies).isEmpty()
        assertThat(screen.dropped).isEmpty()
    }

    @Test
    fun `hold then continue step by step then release are all accepted`() {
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
        // Pointer id của làn 1 không đổi từ lúc nhấn tới lúc nhả (MEI14:268-275).
        val l1 = screen.transitions.filter { it.x == 150f }
        assertThat(l1.map { it.pointerId }.distinct()).hasSize(1)
    }

    @Test
    fun `three finger chord gives DOWN then POINTER_DOWN`() {
        assertThat(send(1, newStroke(0, 0, 40, false), newStroke(1, 0, 40, false), newStroke(2, 0, 40, false))).isTrue()
        run(100)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        val downs = screen.received.map { it.second }
        // MEI14:443-461 (appendDownEvents) và 415-441 (appendUpEvents).
        assertThat(downs.map { it.action }).containsExactly(
            SimAction.DOWN, SimAction.POINTER_DOWN, SimAction.POINTER_DOWN,
            SimAction.POINTER_UP, SimAction.POINTER_UP, SimAction.UP,
        ).inOrder()
        assertThat(screen.transitions.filter { it.down }.map { it.pointerId }).containsExactly(0, 1, 2).inOrder()
        assertThat(screen.touching).isEmpty()
        assertThat(screen.anomalies).isEmpty()
    }

    @Test
    fun `coordinates are rounded like Math round`() {
        // GD14:157-158. 10.5 làm tròn lên 11, 20.4 xuống 20.
        send(1, newStroke(0, 0, 1, true, LanePoint(10.5f, 20.4f)))
        run(20)
        assertThat(screen.touchedPoints).containsExactly(11 to 20)
        // Nối nét với tọa độ lệch dưới nửa pixel nhưng cùng điểm sau khi làm tròn thì được nhận (MEI14:285-286
        // so sánh tọa độ đã làm tròn).
        send(2, contStroke(0, 0, 1, false, LanePoint(10.6f, 20.3f)))
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `ten fingers at once are accepted and the eleventh with id 10 is still accepted`() {
        // 10 ngón: id 0..9 (MEI14:506-516).
        send(1, *Array(10) { newStroke(it, 0, 30, false) })
        run(100)
        assertThat(screen.transitions.filter { it.down }.map { it.pointerId }).containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9).inOrder()
        assertThat(screen.dropped).isEmpty()
        assertThat(screen.touching).isEmpty()
        // Ngón thứ 11: id 10 hợp lệ (IDP14:215: id ≤ 31), nên Android không từ chối.
        send(2, *Array(11) { newStroke(it, 0, 30, false) })
        run(100)
        assertThat(screen.transitions.last { it.down }.pointerId).isEqualTo(10)
        assertThat(screen.dropped).isEmpty()
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
    }

    // ------------------------------------------------------------------ âm: bộ giả phải từ chối hoặc hủy

    @Test
    fun `missing stroke of a held finger cancels the continuing gesture and releases everything`() {
        holdLanes01()
        // Chỉ nối làn 0, bỏ làn 1. MEI14:298-303: số nét nối (1) trừ số chạm đang giữ (2) khác 0 -> false;
        // MEI14:205-207: hủy hết và báo thất bại.
        assertThat(send(2, contStroke(0, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
        assertThat(screen.received.map { it.second.action }.last()).isEqualTo(SimAction.CANCEL)
        assertThat(sim.injectorHeldCount).isEqualTo(0)
    }

    @Test
    fun `continuation with wrong coordinates is cancelled and releases everything`() {
        holdLanes01()
        // MEI14:284-290: tọa độ (đã làm tròn) khác điểm cuối của nét trước -> false.
        assertThat(
            send(2, contStroke(0, 0, 1, true, LanePoint(101f, 200f)), contStroke(1, 0, 1, true)),
        ).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `new stroke at 0 ms in a continuing gesture is cancelled when all held strokes are present`() {
        holdLanes01()
        // MEI14:295: `numContinuedStrokes++` đếm cả nét mới ở bước đầu, nên 3 khác 2 chạm đang giữ -> false.
        assertThat(
            send(2, contStroke(0, 0, 1, true), contStroke(1, 0, 1, true), newStroke(2, 0, 1, true)),
        ).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `new stroke at 0 ms replacing a missing held stroke is NOT rejected but the pointer index is wrong`() {
        holdLanes01()
        // Android không từ chối: MEI14:295 đếm nét mới như nét nối, nên 2 nét (làn 0 nối + làn 2 mới) khớp
        // 2 chạm đang giữ dù làn 1 bị bỏ. Cử chỉ được báo hoàn thành.
        assertThat(send(2, contStroke(0, 0, 1, true), newStroke(2, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        // Hậu quả: POINTER_DOWN mang chỉ số 1 (vị trí trong bước, MEI14:456) trỏ vào con trỏ của làn 1 vừa giữ.
        assertThat(screen.anomalies).isNotEmpty()
        assertThat(screen.anomalies.filterIsInstance<ScreenAnomaly.PointerDownOnTouching>()).isNotEmpty()
    }

    @Test
    fun `new stroke before continued strokes gives a wrong POINTER_DOWN index`() {
        holdLanes01()
        // Nét mới ở 1 ms (đúng quy tắc) nhưng xếp đầu danh sách: chỉ số hành động lấy theo vị trí trong bước
        // (MEI14:456) là 0, còn con trỏ mới nằm ở vị trí 2 trong mảng điểm cuối.
        assertThat(
            send(2, newStroke(2, 1, 1, true), contStroke(0, 0, 1, true), contStroke(1, 0, 1, true)),
        ).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.anomalies.filterIsInstance<ScreenAnomaly.PointerDownOnTouching>()).isNotEmpty()
    }

    @Test
    fun `new stroke after all continued strokes gives a correct POINTER_DOWN index`() {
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
    fun `more than 20 strokes makes the Builder throw and nothing is sent`() {
        // GD14:195-201: nét thứ 21 ném IllegalStateException.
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
    fun `two held fingers with the same pointer id 10 make InputDispatcher drop events`() {
        // 12 nét hợp lệ với Builder (≤ 20). MEI14:506-516: ngón 11 và 12 đều nhận id 10.
        // IDP14:219-221: sự kiện có hai id trùng nhau bị từ chối khi tiêm.
        send(1, *Array(12) { newStroke(it, 0, 30, false) })
        run(100)
        // Android báo hoàn thành vì Java không biết sự kiện bị bỏ (MEI không đọc kết quả tiêm).
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        // Ngón 12 trùng id 10 với ngón 11: DOWN của nó bị bỏ, và từ đó mọi sự kiện còn mang cả hai con trỏ id 10
        // đều bị bỏ, kể cả POINTER_UP của các ngón khác (IDP14:219-221). Chỉ UP cuối cùng (một con trỏ) qua được.
        assertThat(screen.dropped.map { it.reason }.toSet()).containsExactly("Motion event has duplicate pointer id 10")
        assertThat(screen.dropped.map { it.event.action })
            .containsExactlyElementsIn(listOf(SimAction.POINTER_DOWN) + List(11) { SimAction.POINTER_UP })
        assertThat(screen.dropped.all { d -> d.event.pointers.count { it.id == 10 } == 2 }).isTrue()
        assertThat(screen.transitions.count { it.down }).isEqualTo(11)
        assertThat(screen.received.map { it.second.action }).doesNotContain(SimAction.POINTER_UP)
    }

    @Test
    fun `plain gesture arriving while the previous one has pending events cancels the previous`() {
        // A: một chạm 500 ms, nhả ở 501 ms. B thường đến lúc 100 ms.
        send(1, newStroke(0, 0, 500, false))
        run(100)
        assertThat(screen.touching.keys).containsExactly(0)
        assertThat(sim.pendingEventCount).isEqualTo(1)
        assertThat(send(2, newStroke(3, 0, 20, false))).isTrue()
        run(30)
        // MEI14:210-214, 332-340: bỏ sự kiện chờ, gửi CANCEL, báo hủy cho A.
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
    fun `plain gesture arriving while fingers are held cancels them silently`() {
        holdLanes01()
        // MEI14:341-344: không còn sự kiện chờ nhưng còn chạm đang giữ: gửi CANCEL, không báo ai
        // (cử chỉ giữ đã báo hoàn thành từ trước).
        assertThat(send(2, newStroke(4, 0, 20, false))).isTrue()
        run(50)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.received.map { it.second.action }).contains(SimAction.CANCEL)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `real touch during injection cancels the pending gesture`() {
        send(1, newStroke(0, 0, 500, false))
        run(100)
        sim.realTouch() // MEI14:134
        run(10)
        assertThat(outcomeOf(1)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching).isEmpty()
    }

    @Test
    fun `real touch while holding reports nothing and the next continuing gesture is cancelled`() {
        holdLanes01()
        sim.realTouch() // MEI14:341-344
        run(10)
        assertThat(screen.touching).isEmpty()
        assertThat(fake.outcomes.map { it.id }).containsExactly(1L) // không có báo hủy nào mới
        // Cử chỉ nối kế tiếp: MEI14:259 (mNumLastTouchPoints == 0) -> false.
        assertThat(send(2, contStroke(0, 0, 1, true), contStroke(1, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
    }

    @Test
    fun `continuing with no change reports cancelled although fingers stay on screen`() {
        send(1, newStroke(0, 0, 1, true))
        run(20)
        // Không có MOVE, UP, DOWN nào -> danh sách sự kiện rỗng -> MEI14:220-223 báo thất bại,
        // nhưng prepareToContinue đã giữ nguyên trạng thái nên ngón vẫn chạm.
        assertThat(send(2, contStroke(0, 0, 1, true))).isTrue()
        run(20)
        assertThat(outcomeOf(2)).containsExactly(GestureOutcome.CANCELLED)
        assertThat(screen.touching.keys).containsExactly(0)
    }

    @Test
    fun `pointer ids run out while a finger is always held and two overlapping new fingers are then dropped`() {
        // Làn 0 giữ suốt. MEI14:436-438 và 346: bảng nét -> id chỉ xóa khi mọi ngón nhả, nên id của ngón
        // đã nhả không được dùng lại; sau 10 id thì mọi ngón mới nhận id 10 (MEI14:506-516).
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
    fun `dispatch returns false when the service is not connected`() {
        sim.connected = false // AS14:1221-1222
        assertThat(send(1, newStroke(0, 0, 10, false))).isFalse()
        run(50)
        assertThat(screen.received).isEmpty()
    }

    @Test
    fun `continuing a lane whose last stroke did not continue is a build error`() {
        send(1, newStroke(0, 0, 10, false))
        run(50)
        // Nét nhả bị gỡ khỏi `last` (như bộ chuyển của app), nên không còn gì để nối. Bản thân quy tắc
        // "chỉ nét willContinue mới nối được" (GD14:370-373) được kiểm ở test ràng buộc bên dưới.
        assertThat(send(2, contStroke(0, 0, 1, false))).isFalse()
        assertThat(fake.dispatches.last().buildError).contains("chưa có nét trước")
    }

    @Test
    fun `run break gesture releases then re-presses held lanes at the same event time and ids restart from 0`() {
        val lanePoints = List(6) { pt(it) }
        // Lượt đã dùng mã 0..9: làn 0 giữ suốt, làn 1 nhấn nhả 9 lần (mã 1..9), rồi làn 2 nhấn (mã 10, hợp lệ vì đơn lẻ).
        var id = 1L
        assertThat(send(id++, newStroke(0, 0, 1, true))).isTrue()
        run(20)
        repeat(9) {
            assertThat(send(id++, contStroke(0, 0, 1, true), newStroke(1, 1, 1, true))).isTrue()
            run(20)
            assertThat(send(id++, contStroke(0, 0, 1, true), contStroke(1, 0, 1, false))).isTrue()
            run(20)
        }
        assertThat(send(id++, contStroke(0, 0, 1, true), newStroke(2, 1, 1, true))).isTrue()
        run(20)
        assertThat(screen.transitions.filter { it.down }.map { it.pointerId }).containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10).inOrder()
        assertThat(screen.touching.keys).containsExactly(0, 10)

        // Cử chỉ ngắt lượt: giữ {0, 2}, đích {0, 2, 3}.
        val breakId = id++
        val receivedBefore = screen.received.size
        assertThat(fake.dispatch(breakId, planRunBreak(lanePoints, held = setOf(0, 2), target = setOf(0, 2, 3)))).isTrue()
        run(20)
        assertThat(outcomeOf(breakId)).containsExactly(GestureOutcome.COMPLETED)
        val events = screen.received.drop(receivedBefore).map { it.second }
        // MEI14:415-461: ở mốc 1 ms tạo mọi UP trước, rồi mọi DOWN; ngón cuối nhả thì bảng id xóa (MEI14:436-438).
        assertThat(events.map { it.action }).containsExactly(
            SimAction.POINTER_UP, SimAction.UP, SimAction.DOWN, SimAction.POINTER_DOWN, SimAction.POINTER_DOWN,
        ).inOrder()
        assertThat(events.map { it.eventTime }.distinct()).hasSize(1)
        // Làn 0 và 2: UP rồi DOWN cùng thời điểm (gián đoạn 0 ms); các ngón nhấn lại nhận mã 0, 1, 2.
        val t = events.first().eventTime
        val tail = screen.transitions.filter { it.timeMs == t }
        assertThat(tail.map { it.down }).containsExactly(false, false, true, true, true).inOrder()
        assertThat(tail.filter { it.down }.map { it.pointerId }).containsExactly(0, 1, 2).inOrder()
        assertThat(tail.filter { it.down }.map { it.x }).containsExactly(pt(0).x, pt(2).x, pt(3).x).inOrder()
        assertThat(screen.anomalies).isEmpty()
        assertThat(screen.dropped).isEmpty()
        assertThat(screen.touchedPoints).containsExactly(
            Math.round(pt(0).x) to Math.round(pt(0).y),
            Math.round(pt(2).x) to Math.round(pt(2).y),
            Math.round(pt(3).x) to Math.round(pt(3).y),
        )

        // Làn 0 và 2 có hai nét trong cử chỉ ngắt lượt; nét nhả không được nhớ, nên nối tiếp sau đó vẫn được nhận.
        assertThat(send(id++, contStroke(0, 0, 1, false), contStroke(2, 0, 1, false), contStroke(3, 0, 1, false))).isTrue()
        run(20)
        assertThat(fake.dispatches.last().buildError).isNull()
        assertThat(fake.outcomes.map { it.outcome }.toSet()).containsExactly(GestureOutcome.COMPLETED)
        assertThat(screen.touching).isEmpty()
    }

    // ------------------------------------------------------------------ ràng buộc của StrokeDescription / Builder

    @Test
    fun `StrokeDescription and Builder constraints`() {
        // GD14:284-291.
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(1f, 1f, 0, 0) } // duration > 0
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(1f, 1f, -1, 5) } // start >= 0
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(-1f, 1f, 0, 5) } // tọa độ không âm
        assertThrows(IllegalArgumentException::class.java) { sim.stroke(1f, -1f, 0, 5) }
        // GD14:370-373.
        assertThrows(IllegalStateException::class.java) { sim.stroke(1f, 1f, 0, 5).continueStroke(1f, 1f, 0, 5, false) }
        // GD14:226-228.
        assertThrows(IllegalStateException::class.java) { GestureDescription.Builder().build() }
        // GD14:205-209: tổng thời lượng tính tới mốc kết thúc muộn nhất, tối đa 60 s.
        sim.gesture(sim.stroke(1f, 1f, 0, 60_000))
        assertThrows(IllegalStateException::class.java) { sim.gesture(sim.stroke(1f, 1f, 1, 60_000)) }
        assertThrows(IllegalStateException::class.java) { sim.gesture(sim.stroke(1f, 1f, 59_000, 2_000)) }
    }

    @Test
    fun `steps follow stroke key points and the sample interval`() {
        // GD14:568-591: chạm dài 50 ms với nhịp 16 ms ra các bước 0, 16, 32, 48, 50.
        val g = sim.gesture(sim.stroke(5f, 5f, 0, 50))
        assertThat(g.toSteps(16).map { it.timeSinceGestureStart }).containsExactly(0L, 16L, 32L, 48L, 50L).inOrder()
        // Nét nối một ms: bước ở 0 và 1.
        val h = sim.gesture(sim.stroke(5f, 5f, 0, 1, true))
        assertThat(h.toSteps(16).map { it.timeSinceGestureStart }).containsExactly(0L, 1L).inOrder()
        // Điểm bắt đầu và kết thúc đúng cờ (GD14:151-155).
        val first = h.toSteps(16)
        assertThat(first[0].touchPoints.single().isStartOfPath).isTrue()
        assertThat(first[1].touchPoints.single().isEndOfPath).isFalse() // willContinue
    }
}
