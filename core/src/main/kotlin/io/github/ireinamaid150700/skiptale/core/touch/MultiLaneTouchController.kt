package io.github.ireinamaid150700.skiptale.core.touch

/**
 * Giữ trạng thái tối đa [MAX_LANES] làn và biến mỗi lô thay đổi thành đúng một cử chỉ Trợ năng, theo cách nối nét
 * đã chốt ở issue 8 (xem [planGesture]). Dùng chung cho màn Thử chạm và cho 千音雅集 ở giai đoạn 2.
 *
 * Hai quy tắc của Android (`MotionEventInjector`) quyết định cách gửi:
 * - Cử chỉ có nét nối tiếp được xếp sau cử chỉ trước, kể cả khi cử chỉ trước chưa tiêm xong.
 * - Cử chỉ thường (không nối) hủy mọi sự kiện còn chờ tiêm của cử chỉ trước. Vì vậy khi không còn làn nào giữ,
 *   cử chỉ thường kế tiếp chờ tới khi các cử chỉ đang bay (sau lần đặt lại gần nhất) có kết quả rồi mới gửi.
 *   Các lô đến trong lúc chờ được xếp hàng, mỗi lô vẫn là một cử chỉ, đúng thứ tự.
 *
 * Android chỉ có 10 mã ngón cho một lượt chạm liên tục (xem [MAX_NEW_PRESSES_PER_RUN]). Bộ điều khiển đếm số lần
 * nhấn mới của lượt hiện tại, đếm lại từ đầu khi không còn ngón nào giữ qua một cử chỉ hoặc khi đặt lại.
 *
 * Các luật né cử chỉ hệ thống của ColorOS (issue 15, tham số ở [TouchRules]). Mỗi lô biết làn nào là nốt ngắn
 * ([PressKind.SHORT]); nốt giữ không bao giờ bị nhả sớm.
 * - Ngắt lượt chủ động: lô chỉ nhả mà sau đó còn đúng một ngón, ngón đó là nốt giữ, và lượt đã có từ
 *   [TouchRules.proactiveBreakPresses] lần nhấn mới, thì cử chỉ của lô là cử chỉ ngắt lượt ([planRunBreak]) cho nốt giữ.
 * - Luật 300 ms: sau cử chỉ, không được có từ 3 ngón đang giữ mà đặt xuống chưa tới [TouchRules.thirdFingerWindowMs]
 *   (ngón nhấn lại khi ngắt lượt tính là vừa đặt xuống). Lô nhấn mới làm vi phạm thì cử chỉ của lô nhả sớm các nốt ngắn
 *   đã giữ ít nhất [TouchRules.minShortHoldMs], cũ nhất trước, tới khi hết vi phạm ([ControllerEvent.EarlyRelease]).
 *   Còn vi phạm thì vẫn nhấn đủ và báo [ControllerEvent.Unavoidable].
 * - Cửa sổ ghi nhận ([TouchRules.riskyWindowMs], Tech lead sau log Bài 3 thật): sau luật 300 ms, nếu vẫn có 3 ngón giữ mà
 *   ngón cũ nhất trong 3 ngón mới nhất đặt xuống chưa tới [TouchRules.riskyWindowMs], thì chỉ nhả sớm các nốt ngắn đã giữ
 *   đủ, cũ nhất trước; không đợi, không bỏ lần nhấn. Còn 3 ngón thì vẫn gửi và báo [ControllerEvent.Risky].
 * - Chạm trần: lô có lần nhấn mới làm lượt vượt trần mà sau lô vẫn còn từ 2 nốt giữ thì bỏ các lần nhấn vượt trần
 *   ([ControllerEvent.Dropped]), phần còn lại của lô gửi như thường. Có [TouchRules.capReleaseHoldWithinMs] thì trước đó
 *   nhả sớm các nốt giữ sắp hết theo lịch ([plannedRelease]); còn dưới 2 nốt giữ thì đi đường ngắt lượt bên dưới. Còn
 *   không thì cử chỉ của lô nhả mọi nốt ngắn đang giữ, ngắt lượt nốt giữ còn lại (nếu có) và nhấn các làn mới. Nốt ngắn nào chưa giữ đủ [TouchRules.minShortHoldMs]
 *   thì lô đợi tới khi đủ ([ControllerEvent.Delayed], qua [timer]); các lô đến sau xếp hàng sau nó.
 *
 * Lần nhả theo lịch của làn đã nhả sớm hoặc bị bỏ lần nhấn thì bỏ qua, như mọi lần nhả làn không giữ.
 *
 * Ngắt thử ([breakRun]): xếp hàng như một lô; tới lượt mà làn đó là ngón duy nhất đang giữ thì gửi một cử chỉ ngắt lượt
 * cho nó, không thì báo [ControllerEvent.BreakSkipped].
 *
 * Khi một cử chỉ bị hủy hoặc bị từ chối, coi như mọi làn đã nhả: đặt lại trạng thái và báo [ControllerEvent.Reset].
 * Các cử chỉ gửi trước lần đặt lại mà bị hủy sau đó không đặt lại lần nữa.
 *
 * Không an toàn khi gọi từ nhiều luồng: mọi hàm, kể cả [onGestureResult], gọi trên cùng một luồng.
 *
 * @param lanes điểm chạm của từng làn, từ 1 đến [MAX_LANES] làn.
 * @param clockNanos đồng hồ đơn điệu cho [ControllerEvent.atNanos] và cho các luật né.
 * @param timer hẹn giờ cho lần đợi nốt ngắn giữ đủ thời gian tối thiểu (xem [ControllerEvent.Delayed]).
 * @param rules tham số các luật né cử chỉ hệ thống.
 * @param listener nhận mọi sự kiện để ghi log; gọi đồng bộ.
 * @param plannedRelease lúc nhả theo lịch của làn đang giữ (đồng hồ [clockNanos]), `null` khi chưa biết. Chỉ dùng cho
 *   [TouchRules.capReleaseHoldWithinMs].
 */
class MultiLaneTouchController(
    lanes: List<LanePoint>,
    private val dispatcher: GestureDispatcher,
    private val clockNanos: () -> Long,
    private val timer: ControllerTimer,
    private val rules: TouchRules = TouchRules(),
    private val listener: (ControllerEvent) -> Unit = {},
    private val plannedRelease: (Int) -> Long? = { null },
) {
    private val lanes: List<LanePoint> = lanes.toList()

    init {
        require(this.lanes.size in 1..MAX_LANES) { "lane count ${this.lanes.size} not in 1..$MAX_LANES" }
    }

    /** Làn đang giữ theo cử chỉ cuối cùng đã gửi. */
    private var sent: Set<Int> = emptySet()

    /** Các lô chưa gửi, theo thứ tự đến. */
    private val queue = ArrayDeque<Batch>()

    /** Cử chỉ đã gửi, chưa có kết quả: mã → lượt (số lần đặt lại lúc gửi). */
    private val inFlight = HashMap<Long, Int>()

    /** Số lần nhấn mới của lượt chạm hiện tại, tính tới cử chỉ cuối cùng đã gửi (xem [MAX_NEW_PRESSES_PER_RUN]). */
    private var pressesInRun = 0

    /** Lúc ngón của mỗi làn đang giữ đặt xuống, kể cả lần nhấn lại khi ngắt lượt (đồng hồ [clockNanos]). */
    private val downAt = LongArray(this.lanes.size)

    /** Kiểu nốt của mỗi làn đang giữ. */
    private val kinds = Array(this.lanes.size) { PressKind.HOLD }

    /** Lô đầu hàng đang đợi nốt ngắn giữ đủ thời gian tối thiểu (xem [ControllerEvent.Delayed]). */
    private var waiting = false

    /** Tăng mỗi lần bắt đầu hoặc bỏ một lần đợi; hẹn giờ của lần đợi cũ thấy số khác thì không làm gì. */
    private var waitGeneration = 0

    private var epoch = 0
    private var nextId = 1L

    /** Đang ở trong [GestureDispatcher.dispatch]: kết quả báo về lúc này được xử lý sau. */
    private var dispatching = false
    private val earlyResults = ArrayDeque<Pair<Long, GestureOutcome>>()

    /** Làn đang giữ theo cử chỉ cuối cùng đã gửi (chưa tính các lô đang chờ). */
    val held: Set<Int> get() = sent

    fun press(lane: Int, kind: PressKind = PressKind.HOLD) =
        apply(pressed = setOf(lane), released = emptySet(), short = if (kind == PressKind.SHORT) setOf(lane) else emptySet())

    fun release(lane: Int) = apply(pressed = emptySet(), released = setOf(lane))

    /** Nhả mọi làn đang giữ, kể cả làn sẽ được giữ sau các lô đang chờ: các lô đang chờ vẫn gửi trước, theo thứ tự. */
    fun releaseAll() = apply(pressed = emptySet(), released = lanes.indices.toSet())

    /**
     * Dừng: bỏ mọi lô chưa gửi, kể cả lô đang đợi nốt ngắn (lần đợi đó hết tác dụng), rồi nhả ngay mọi làn đang giữ bằng
     * một cử chỉ nối nét. Không có làn nào giữ thì không gửi gì. Sau đó bộ điều khiển dùng tiếp được như thường.
     */
    fun stop() {
        queue.clear()
        waiting = false
        waitGeneration++
        if (sent.isNotEmpty()) sendReleases(emptySet(), dueNanos = null)
    }

    /**
     * Ngắt thử: khi tới lượt (sau các lô đang chờ), nếu [lane] là ngón duy nhất đang giữ thì gửi một cử chỉ ngắt lượt
     * ([planRunBreak]) cho nó: nhả rồi nhấn lại cùng mốc, nốt giữ bị gián đoạn 0 ms. Không thì báo
     * [ControllerEvent.BreakSkipped]. [dueNanos] như ở [apply].
     */
    fun breakRun(lane: Int, dueNanos: Long? = null) {
        require(lane in lanes.indices) { "lane $lane not in ${lanes.indices}" }
        queue.addLast(Batch(emptySet(), emptySet(), emptySet(), dueNanos, breakLane = lane))
        pump()
    }

    /** Áp lô [batch], định gửi lúc [dueNanos] (xem [apply]). */
    fun apply(batch: ChangeBatch, dueNanos: Long? = null) = apply(batch.pressed, batch.released, batch.short, dueNanos)

    /**
     * Áp một lô: nhấn các làn [pressed], nhả các làn [released], gửi đúng một cử chỉ (hoặc không gửi gì nếu
     * không có gì đổi). Nhấn làn đang giữ hay nhả làn không giữ thì bỏ qua. Một làn không được vừa nhấn vừa nhả
     * trong cùng một lô; cặp nhả rồi nhấn lại phải đi hai lô (xem [batchChanges]). [short] là các làn của [pressed]
     * là nốt ngắn; còn lại là nốt giữ. [dueNanos] là lúc định gửi lô theo kịch bản, chỉ để ghi vào
     * [ControllerEvent.Sent.dueNanos]; không ảnh hưởng lúc gửi.
     */
    fun apply(pressed: Set<Int>, released: Set<Int>, short: Set<Int> = emptySet(), dueNanos: Long? = null) {
        (pressed + released).forEach { require(it in lanes.indices) { "lane $it not in ${lanes.indices}" } }
        require(pressed.intersect(released).isEmpty()) { "lanes ${pressed.intersect(released)} pressed and released in one batch" }
        require(pressed.containsAll(short)) { "short lanes ${short - pressed} not pressed" }
        queue.addLast(Batch(pressed.toSet(), released.toSet(), short.toSet(), dueNanos))
        pump()
    }

    /**
     * Kết quả của cử chỉ [id], do phần Android báo về. Mã không biết (đã có kết quả, hoặc không phải của bộ này)
     * thì bỏ qua.
     */
    fun onGestureResult(id: Long, outcome: GestureOutcome) {
        if (dispatching) {
            earlyResults.addLast(id to outcome)
            return
        }
        handleResult(id, outcome)
        pump()
    }

    private fun handleResult(id: Long, outcome: GestureOutcome) {
        val gestureEpoch = inFlight.remove(id) ?: return
        listener(ControllerEvent.Result(clockNanos(), id, outcome))
        if (outcome != GestureOutcome.COMPLETED && gestureEpoch == epoch) reset(id)
    }

    private fun reset(causeId: Long) {
        val lost = sent
        sent = emptySet()
        // Cử chỉ bị hủy thì Android xóa bảng mã ngón; cử chỉ bị từ chối chưa tới Android, nhưng cử chỉ kế tiếp là cử
        // chỉ thường nên bảng cũng được xóa.
        pressesInRun = 0
        epoch++
        listener(ControllerEvent.Reset(clockNanos(), causeId, lost))
    }

    /**
     * Gửi các lô đang chờ theo thứ tự. Dừng khi lô đầu hàng đang đợi nốt ngắn, hoặc khi lô kế tiếp là cử chỉ thường mà
     * còn cử chỉ của lượt này đang bay.
     */
    private fun pump() {
        while (queue.isNotEmpty() && !waiting) {
            val batch = queue.first()
            val breakLane = batch.breakLane
            if (breakLane != null) {
                queue.removeFirst()
                if (sent == setOf(breakLane)) {
                    send(planRunBreak(lanes, sent, sent), 1, fresh = sent, short = emptySet(), dueNanos = batch.dueNanos)
                } else {
                    listener(ControllerEvent.BreakSkipped(clockNanos(), breakLane, sent))
                }
                continue
            }
            if ((sent - batch.released) + batch.pressed == sent) {
                queue.removeFirst()
                continue
            }
            if (sent.isEmpty() && inFlight.values.any { it == epoch }) return
            if (!process(batch)) return
            queue.removeFirst()
        }
    }

    /**
     * Áp các luật lên lô đầu hàng [batch] (có đổi gì đó) rồi gửi cử chỉ của nó, hoặc không gửi gì nếu mọi lần nhấn bị bỏ
     * mà không còn gì đổi. Trả `false` khi lô phải đợi; khi đó [waiting] đã bật và [timer] sẽ gọi lại [pump].
     */
    private fun process(batch: Batch): Boolean {
        val now = clockNanos()
        var target = (sent - batch.released) + batch.pressed
        var pressed = target - sent
        if (pressed.isEmpty()) {
            sendReleases(target, batch.dueNanos)
            return true
        }
        val kept = sent.intersect(target)
        if (kept.isNotEmpty() && pressesInRun + pressed.size > MAX_NEW_PRESSES_PER_RUN) {
            val holds = kept.filterTo(sortedSetOf()) { kinds[it] == PressKind.HOLD }
            if (holds.size >= 2) {
                val nearEnd = nearEndHolds(holds, now)
                if (nearEnd.isNotEmpty() && holds.size - nearEnd.size < 2) {
                    return breakAtCap(batch, kept - nearEnd.keys, holds - nearEnd.keys, pressed, now, nearEnd)
                }
            }
            if (holds.size < 2) return breakAtCap(batch, kept, holds, pressed, now)
            val allowed = pressed.sorted().take(MAX_NEW_PRESSES_PER_RUN - pressesInRun).toSet()
            listener(ControllerEvent.Dropped(now, pressed - allowed, holds))
            pressed = allowed
            target = kept + pressed
            if (target == sent) return true
            if (pressed.isEmpty()) {
                sendReleases(target, batch.dueNanos)
                return true
            }
        }
        target = avoidThirdFinger(target, fresh = pressed, now)
        // Không còn ngón nào giữ qua cử chỉ này: Android xóa bảng mã ngón khi ngón cuối nhả, trước các lần nhấn mới
        // cùng mốc, nên chỉ các lần nhấn mới của cử chỉ này được tính.
        val presses = if (sent.intersect(target).isEmpty()) pressed.size else pressesInRun + pressed.size
        send(planGesture(lanes, sent, target), presses, fresh = pressed, short = batch.short, dueNanos = batch.dueNanos)
        return true
    }

    /**
     * Lô chỉ nhả, đưa các làn sang [target]: ngắt lượt chủ động khi chỉ còn một nốt giữ, nếu không thì cử chỉ thường.
     * [dueNanos] như ở [ControllerEvent.Sent.dueNanos].
     */
    private fun sendReleases(target: Set<Int>, dueNanos: Long?) {
        val last = target.singleOrNull()
        if (last != null && kinds[last] == PressKind.HOLD && pressesInRun >= rules.proactiveBreakPresses) {
            send(planRunBreak(lanes, sent, target), target.size, fresh = target, short = emptySet(), dueNanos = dueNanos)
        } else {
            val presses = if (target.isEmpty()) 0 else pressesInRun
            send(planGesture(lanes, sent, target), presses, fresh = emptySet(), short = emptySet(), dueNanos = dueNanos)
        }
    }

    /**
     * Lô [batch] nhấn [pressed] làm lượt vượt trần, sau lô còn [kept] trong đó [holds] (tối đa 1) là nốt giữ: một cử chỉ
     * nhả mọi nốt ngắn của [kept], ngắt lượt nốt giữ (nếu có) và nhấn [pressed]. Nốt ngắn chưa giữ đủ thì đợi và trả
     * `false`; giờ định gửi của lô vẫn là giờ theo kịch bản (lúc hết đợi suy ra được từ [ControllerEvent.Delayed]).
     */
    private fun breakAtCap(
        batch: Batch,
        kept: Set<Int>,
        holds: Set<Int>,
        pressed: Set<Int>,
        now: Long,
        nearEnd: Map<Int, Long> = emptyMap(),
    ): Boolean {
        val short = batch.short
        val shorts = kept - holds
        val minNanos = rules.minShortHoldMs * NANOS_PER_MS
        val lacking = shorts.associateWith { minNanos - (now - downAt[it]) }.filterValues { it > 0 }
        if (lacking.isNotEmpty()) {
            val wait = lacking.values.max()
            listener(ControllerEvent.Delayed(now, ceilMs(wait), lacking.mapValues { ceilMs(it.value) }))
            waiting = true
            val generation = ++waitGeneration
            timer.schedule(wait) {
                if (generation == waitGeneration) {
                    waiting = false
                    pump()
                }
            }
            return false
        }
        if (nearEnd.isNotEmpty()) listener(ControllerEvent.NearEndRelease(now, nearEnd))
        if (shorts.isNotEmpty()) listener(ControllerEvent.EarlyRelease(now, shorts.associateWith { (now - downAt[it]) / NANOS_PER_MS }))
        val target = holds + pressed
        if (holds.isEmpty()) {
            avoidThirdFinger(target, fresh = pressed, now)
            send(planGesture(lanes, sent, target), pressed.size, fresh = pressed, short = short, dueNanos = batch.dueNanos)
        } else {
            avoidThirdFinger(target, fresh = target, now)
            send(planRunBreak(lanes, sent, target), target.size, fresh = target, short = short, dueNanos = batch.dueNanos)
        }
        return true
    }

    /**
     * Luật 300 ms cho cử chỉ đưa các làn sang [target], trong đó [fresh] đặt xuống ở chính cử chỉ này. Nhả sớm các nốt
     * ngắn đã giữ đủ, cũ nhất trước, tới khi hết vi phạm; còn vi phạm thì báo [ControllerEvent.Unavoidable]. Trả
     * [target] trừ các làn nhả sớm.
     */
    private fun avoidThirdFinger(target: Set<Int>, fresh: Set<Int>, now: Long): Set<Int> {
        val windowNanos = rules.thirdFingerWindowMs * NANOS_PER_MS
        val minNanos = rules.minShortHoldMs * NANOS_PER_MS
        fun age(lane: Int) = if (lane in fresh) 0L else now - downAt[lane]
        val inWindow = target.filterTo(HashSet()) { age(it) < windowNanos }
        val early = LinkedHashMap<Int, Long>()
        if (inWindow.size >= THIRD_FINGER) {
            val oldestFirst = (inWindow - fresh).filter { kinds[it] == PressKind.SHORT }.sortedByDescending { age(it) }
            for (lane in oldestFirst) {
                if (inWindow.size < THIRD_FINGER || age(lane) < minNanos) break
                early[lane] = age(lane) / NANOS_PER_MS
                inWindow -= lane
            }
        }
        if (inWindow.size >= THIRD_FINGER) {
            if (early.isNotEmpty()) listener(ControllerEvent.EarlyRelease(now, early))
            val lacking = (inWindow - fresh).filter { kinds[it] == PressKind.SHORT && age(it) < minNanos }
                .associateWith { ceilMs(minNanos - age(it)) }
            listener(ControllerEvent.Unavoidable(now, fresh, inWindow.size, lacking))
            return target - early.keys
        }
        // Cửa sổ ghi nhận: chỉ nhả sớm nốt ngắn đã giữ đủ, không đợi, không bỏ lần nhấn.
        val riskyNanos = rules.riskyWindowMs * NANOS_PER_MS
        val inRisky = (target - early.keys).filterTo(HashSet()) { age(it) < riskyNanos }
        if (inRisky.size >= THIRD_FINGER) {
            val olderFirst = (inRisky - fresh).filter { kinds[it] == PressKind.SHORT }.sortedByDescending { age(it) }
            for (lane in olderFirst) {
                if (inRisky.size < THIRD_FINGER || age(lane) < minNanos) break
                early[lane] = age(lane) / NANOS_PER_MS
                inRisky -= lane
            }
        }
        if (early.isNotEmpty()) listener(ControllerEvent.EarlyRelease(now, early))
        if (inRisky.size >= THIRD_FINGER) {
            val oldest = inRisky.map { age(it) }.sorted()[THIRD_FINGER - 1]
            val lacking = (inRisky - fresh).filter { kinds[it] == PressKind.SHORT && age(it) < minNanos }
                .associateWith { ceilMs(minNanos - age(it)) }
            listener(ControllerEvent.Risky(now, fresh, oldest / NANOS_PER_MS, lacking))
        }
        return target - early.keys
    }

    /** Nốt giữ trong [holds] sắp hết theo lịch ([TouchRules.capReleaseHoldWithinMs]): làn → số ms còn tới lúc nhả. */
    private fun nearEndHolds(holds: Set<Int>, now: Long): Map<Int, Long> {
        val within = rules.capReleaseHoldWithinMs ?: return emptyMap()
        return holds.mapNotNull { lane ->
            val end = plannedRelease(lane) ?: return@mapNotNull null
            val left = (end - now).coerceAtLeast(0)
            if (left <= within * NANOS_PER_MS) lane to left / NANOS_PER_MS else null
        }.toMap()
    }

    /**
     * Gửi [plan]. [fresh] là các làn đặt xuống ở cử chỉ này (kể cả làn nhấn lại khi ngắt lượt); làn nào trong đó chưa giữ
     * trước cử chỉ thì là nốt ngắn khi thuộc [short], còn lại là nốt giữ. [dueNanos] như ở [ControllerEvent.Sent.dueNanos].
     */
    private fun send(plan: GesturePlan, pressesAfter: Int, fresh: Set<Int>, short: Set<Int>, dueNanos: Long?) {
        val id = nextId++
        val before = sent
        val at = clockNanos()
        dispatching = true
        val accepted = try {
            dispatcher.dispatch(id, plan)
        } finally {
            dispatching = false
        }
        listener(ControllerEvent.Sent(at, id, plan, before, accepted, pressesAfter, dueNanos))
        if (accepted) {
            for (lane in fresh) {
                if (lane !in before) kinds[lane] = if (lane in short) PressKind.SHORT else PressKind.HOLD
                downAt[lane] = at
            }
            sent = plan.heldAfter
            pressesInRun = pressesAfter
            inFlight[id] = epoch
        } else {
            listener(ControllerEvent.Result(clockNanos(), id, GestureOutcome.REJECTED))
            reset(id)
        }
        while (earlyResults.isNotEmpty()) {
            val (resultId, outcome) = earlyResults.removeFirst()
            handleResult(resultId, outcome)
        }
    }

    /**
     * Một lô chờ gửi. [dueNanos] là lúc định gửi theo kịch bản, giữ nguyên cả khi lô phải đợi nốt ngắn. [breakLane] khác
     * `null` thì lô là một lần ngắt thử ([breakRun]) cho làn đó.
     */
    private class Batch(
        val pressed: Set<Int>,
        val released: Set<Int>,
        val short: Set<Int>,
        val dueNanos: Long?,
        val breakLane: Int? = null,
    )

    private companion object {
        const val NANOS_PER_MS = 1_000_000L

        /** Số ngón đặt xuống trong cửa sổ của luật 300 ms thì tính là vi phạm. */
        const val THIRD_FINGER = 3

        fun ceilMs(nanos: Long) = (nanos + NANOS_PER_MS - 1) / NANOS_PER_MS
    }
}

/** Thời lượng mỗi nét, ms. */
const val STROKE_DURATION_MS = 1L

/** Lúc bắt đầu của nét mới trong cử chỉ nối tiếp, ms. Không đặt ở 0 ms. */
const val NEW_STROKE_START_IN_CONTINUATION_MS = 1L

/**
 * Cử chỉ ngắt lượt chạm, đưa các làn từ [held] (không rỗng) sang [target]. Dùng khi chạm trần
 * [MAX_NEW_PRESSES_PER_RUN] với một nốt giữ, và khi ngắt lượt chủ động (xem [MultiLaneTouchController]; issue 8, issue 15):
 * - mọi làn đang giữ: nối nét, bắt đầu 0 ms, dài 1 ms, không tiếp nữa, tức nhả ở mốc 1 ms;
 * - mọi làn của [target], kể cả làn giữ tiếp: nét mới, bắt đầu 1 ms, dài 1 ms, còn tiếp, tức nhấn ở mốc 1 ms.
 *
 * Ở mốc 1 ms, Android tạo mọi sự kiện nhả trước rồi mới tới sự kiện nhấn (`MotionEventInjector`, `appendUpEvents`
 * rồi `appendDownEvents`). Khi ngón cuối nhả, bảng mã ngón được xóa, nên các ngón nhấn lại nhận mã từ 0 và lượt mới
 * bắt đầu với `target.size` lần nhấn. Làn giữ tiếp bị gián đoạn 0 ms.
 *
 * Thứ tự nét: nét mới (theo số làn) rồi nét nhả (theo số làn), cùng lý do như [planGesture].
 */
fun planRunBreak(lanes: List<LanePoint>, held: Set<Int>, target: Set<Int>): GesturePlan {
    require(held.isNotEmpty()) { "nothing held, no run to break" }
    val pressed = target.sorted().map { lane ->
        StrokePlan(lane, lanes[lane], NEW_STROKE_START_IN_CONTINUATION_MS, STROKE_DURATION_MS, continuesPrevious = false, willContinue = true)
    }
    val released = held.sorted().map { lane ->
        StrokePlan(lane, lanes[lane], 0, STROKE_DURATION_MS, continuesPrevious = true, willContinue = false)
    }
    return GesturePlan(pressed + released, breaksRun = true)
}

/**
 * Cử chỉ đưa các làn từ [held] sang [target] (khác nhau), theo cách nối nét của Tech lead (issue 8):
 * - làn giữ tiếp: nối nét, bắt đầu 0 ms, dài 1 ms, còn tiếp;
 * - làn nhả: nối nét, bắt đầu 0 ms, dài 1 ms, không tiếp nữa;
 * - làn mới nhấn: nét mới, bắt đầu 1 ms, dài 1 ms, còn tiếp;
 * - không có làn nào đang giữ ([held] rỗng): cử chỉ thường, nét mới bắt đầu ở 0 ms.
 *
 * Thứ tự nét là: làn giữ tiếp, rồi làn mới nhấn, rồi làn nhả (trong mỗi nhóm theo số làn). Android
 * (`MotionEventInjector.appendDownEvents`, Android 12–16) lấy chỉ số con trỏ của `POINTER_DOWN` bằng vị trí của nét
 * trong bước, không phải vị trí của con trỏ mới trong sự kiện; vị trí hai bên chỉ trùng khi nét mới đứng ngay sau
 * mọi nét còn giữ sau bước đó. Nét nhả bị gỡ trước khi thêm nét mới, nên phải đứng sau cùng.
 */
fun planGesture(lanes: List<LanePoint>, held: Set<Int>, target: Set<Int>): GesturePlan {
    require(held != target) { "no change" }
    val newStart = if (held.isEmpty()) 0L else NEW_STROKE_START_IN_CONTINUATION_MS
    val kept = held.intersect(target).sorted().map { lane ->
        StrokePlan(lane, lanes[lane], 0, STROKE_DURATION_MS, continuesPrevious = true, willContinue = true)
    }
    val pressed = (target - held).sorted().map { lane ->
        StrokePlan(lane, lanes[lane], newStart, STROKE_DURATION_MS, continuesPrevious = false, willContinue = true)
    }
    val released = (held - target).sorted().map { lane ->
        StrokePlan(lane, lanes[lane], 0, STROKE_DURATION_MS, continuesPrevious = true, willContinue = false)
    }
    return GesturePlan(kept + pressed + released)
}
