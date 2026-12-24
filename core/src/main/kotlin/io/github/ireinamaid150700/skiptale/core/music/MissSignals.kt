package io.github.ireinamaid150700.skiptale.core.music

/** Tín hiệu "có lần trượt" mà [MissSignals] đọc được từ một khung. [atNanos] là mốc của khung báo tín hiệu. */
sealed interface MissSignal {
    val atNanos: Long

    /**
     * Combo giảm. [to] = 0 khi combo ẩn ([ComboReading.Hidden]); khi chỉ biết số chữ số giảm mà chữ số chưa đọc được
     * thì [to] là cận trên (số lớn nhất có chừng đó chữ số). [from] = `null` khi trước đó chưa đọc được.
     */
    data class ComboDropped(override val atNanos: Long, val from: Int?, val to: Int) : MissSignal

    /** Vòng đỏ Thất Bại bắt đầu hiện ở làn [lane] (0 tới 5, từ trái sang phải). */
    data class RedRing(override val atNanos: Long, val lane: Int) : MissSignal
}

/**
 * Đọc tín hiệu trượt từ từng khung: combo giảm và vòng đỏ ở chấm của làn. Không gán lần trượt vào nốt (việc đó của engine
 * tự chơi, theo lúc nốt tới vạch); chỉ báo tín hiệu kèm mốc khung. Một phiên: tạo mới cho mỗi lần chơi; không an toàn khi
 * gọi từ nhiều luồng.
 *
 * ## Combo giảm
 * So với lần đọc khác [ComboReading.NoLabel] trước đó ([ComboReading.NoLabel] không tính gì và không xóa giá trị trước;
 * hợp âm trượt một làn vẫn có thể còn combo 1, nên giá trị mới không nhất thiết là 0):
 * - `Value` mới nhỏ hơn `Value` trước;
 * - có chữ số (`Value` khác 0, hay `Unreadable`) rồi sang [ComboReading.Hidden] (`Value(0)` sang `Hidden` không tính: cả hai
 *   là 0);
 * - số chữ số giảm, kể cả khi một bên là `Unreadable` (khi đó `from` hoặc `to` không chính xác, xem [MissSignal.ComboDropped]).
 * Hai lần đọc `Unreadable` hay `Value` cùng số chữ số, một bên không đọc được, không đủ để kết luận nên không báo.
 *
 * ## Vòng đỏ
 * Số đo từ `frames.csv` Lần A (bài Fitness Lesson, OPPO PKJ110, 5044 khung, 6 làn): trung bình R, G, B trên vành ngoài
 * (bán kính 60) và vành trong (bán kính 35). Nền lửa cam làm vành ở trạng thái nghỉ đã ngả đỏ (R 170–200, G 105–130,
 * B 75–95), nên không dùng B < 220 hay R − G; còn hoa hồng của nốt giữ đi qua vành cho số đo gần như trùng vòng đỏ
 * (hoa hồng ở khung 2620 làn 1: ngoài 216,112,76; vòng đỏ ở khung 2724 làn 4: ngoài 215,106,74). Chỉ vành trong tách được
 * hai trường hợp: hoa hồng phủ vành trong làm G trong ≥ 119 (khung 2620: 242,140,116), vòng đỏ ở làn 4 có G trong 104.
 * Vòng đỏ là một trong hai dạng:
 * - **Đậm** (`STRONG_*`): vành ngoài R − G ≥ 110, G ≤ 112, B ≤ 72. Thấy ở khung 2253 (làn 0: 233,105,64), 4202 (làn 1 và 3
 *   cùng lúc), 4423 (làn 0 và 5 cùng lúc); vành trong của dạng này sáng (G 145–161) nên không dùng vành trong.
 * - **Vừa** (`MEDIUM_*`): vành ngoài R ≥ 195, R − G ≥ 85, G ≤ 118, B ≤ 92 **và** G vành trong ≤ 112. Thấy ở khung 2724
 *   (làn 4; hoa đỏ và chữ "Tlại" đỏ đã hiện ở ảnh cột khung 2722 nhưng vành ngoài chỉ mới 187,105,74, nên luật báo trễ khoảng 2 khung, 20 ms).
 *
 * Chạy luật trên cả 5044 khung cho 10 lần vòng đỏ (khung 953, 2253, 2724, 2932, 3783, 3839, 4202 ×2 làn, 4423 ×2 làn),
 * không lần nào ở khung đã biết là hoa hồng. Giới hạn: chỉ có hai khung có ảnh cột đối chiếu (2616 hoa hồng, 2722 vòng
 * đỏ); các lần còn lại chỉ kiểm bằng số đo. Combo ẩn lúc 20 s của Lần A không có vòng đỏ nào ở 14–20 s đi kèm, nên
 * có thể có vòng đỏ dạng khác chưa nhận. Ngưỡng cần kiểm lại trên Lần B.
 *
 * Mỗi vòng đỏ chỉ báo một lần: báo khi tiêu chí chuyển từ sai sang đúng ở một làn, và không báo lại cùng làn trong
 * [REFRACTORY_NANOS] (300 ms) sau lần báo trước (hiệu ứng kéo dài vài chục tới 200 ms và khung game lặp khung).
 *
 * ## Số Thất Bại tự đếm ([failures])
 * Chỉ để chẩn đoán. Mỗi vòng đỏ là 1, mỗi lần combo giảm là 1, trừ khi vòng đỏ và combo giảm đi cùng nhau (cách nhau
 * không quá [MATCH_NANOS] = 1 s, trước hay sau) thì chung 1. Mỗi tín hiệu chỉ ghép được với một tín hiệu khác loại, nên
 * hợp âm trượt hai làn (hai vòng đỏ, combo giảm một lần) tính 2.
 */
class MissSignals {
    private val redOn = BooleanArray(LANES)
    private val lastRed = LongArray(LANES)
    private val everRed = BooleanArray(LANES)

    /** Chữ số của lần đọc có chữ số gần nhất: số chữ số (0 khi ẩn) và giá trị (`null` khi không đọc được). */
    private var digits = 0
    private var value: Int? = 0
    private var known = false

    /** Mốc của các tín hiệu đã tính vào [failures] mà chưa ghép được với tín hiệu khác loại. */
    private val unmatchedReds = ArrayDeque<Long>()
    private val unmatchedDrops = ArrayDeque<Long>()

    /** Số Thất Bại tự đếm đến nay. */
    var failures: Int = 0
        private set

    /** Số lần combo giảm đã báo. */
    var comboDrops: Int = 0
        private set

    /** Số vòng đỏ đã báo. */
    var redRings: Int = 0
        private set

    /**
     * Nhận một khung. [ringOuter] và [ringInner] có dạng như `FrameSample.ringOuter/ringInner`: phần tử `làn * 3 + kênh`
     * (R, G, B), 6 làn. Trả các tín hiệu của khung này (danh sách rỗng dùng chung khi không có).
     */
    fun onFrame(timestampNanos: Long, combo: ComboReading, ringOuter: IntArray, ringInner: IntArray): List<MissSignal> {
        var out: MutableList<MissSignal>? = null
        comboSignal(timestampNanos, combo)?.let {
            out = (out ?: ArrayList(2)).also { l -> l.add(it) }
            comboDrops++
            countDrop(timestampNanos)
        }
        for (lane in 0 until LANES) {
            val red = isRed(lane, ringOuter, ringInner)
            val rising = red && !redOn[lane]
            redOn[lane] = red
            if (!rising) continue
            if (everRed[lane] && timestampNanos - lastRed[lane] < REFRACTORY_NANOS) continue
            everRed[lane] = true
            lastRed[lane] = timestampNanos
            out = (out ?: ArrayList(2)).also { l -> l.add(MissSignal.RedRing(timestampNanos, lane)) }
            redRings++
            countRed(timestampNanos)
        }
        return out ?: emptyList()
    }

    private fun comboSignal(at: Long, combo: ComboReading): MissSignal? {
        val signal: MissSignal?
        when (combo) {
            ComboReading.NoLabel -> return null
            ComboReading.Hidden -> {
                signal = if (known && digits > 0 && value != 0) MissSignal.ComboDropped(at, value, 0) else null
                digits = 0
                value = 0
            }
            is ComboReading.Value -> {
                val d = digitsOf(combo.value)
                val prev = value
                signal = when {
                    !known -> null
                    prev != null && digits > 0 && combo.value < prev -> MissSignal.ComboDropped(at, prev, combo.value)
                    prev == null && d < digits -> MissSignal.ComboDropped(at, null, combo.value)
                    else -> null
                }
                digits = d
                value = combo.value
            }
            is ComboReading.Unreadable -> {
                signal = if (known && combo.digits < digits) {
                    MissSignal.ComboDropped(at, value, pow10(combo.digits) - 1)
                } else {
                    null
                }
                digits = combo.digits
                value = null
            }
        }
        known = true
        return signal
    }

    private fun isRed(lane: Int, outer: IntArray, inner: IntArray): Boolean {
        val i = lane * 3
        val r = outer[i]
        val g = outer[i + 1]
        val b = outer[i + 2]
        if (r - g >= STRONG_RG && g <= STRONG_G_MAX && b <= STRONG_B_MAX) return true
        return r >= MEDIUM_R_MIN && r - g >= MEDIUM_RG && g <= MEDIUM_G_MAX && b <= MEDIUM_B_MAX &&
            inner[i + 1] <= MEDIUM_INNER_G_MAX
    }

    private fun countRed(at: Long) {
        if (takeMatch(unmatchedDrops, at)) return
        failures++
        unmatchedReds.addLast(at)
    }

    private fun countDrop(at: Long) {
        if (takeMatch(unmatchedReds, at)) return
        failures++
        unmatchedDrops.addLast(at)
    }

    /** Bỏ các mốc quá cũ (hơn [MATCH_NANOS] so với [at]) khỏi [queue], rồi lấy mốc gần nhất còn lại và bỏ nó khi có (ghép), `true` khi ghép được. */
    private fun takeMatch(queue: ArrayDeque<Long>, at: Long): Boolean {
        while (queue.isNotEmpty() && at - queue.first() > MATCH_NANOS) queue.removeFirst()
        return queue.removeLastOrNull() != null
    }

    private fun digitsOf(v: Int): Int = if (v < 10) 1 else digitsOf(v / 10) + 1

    private fun pow10(n: Int): Int {
        var p = 1
        repeat(n) { p *= 10 }
        return p
    }

    companion object {
        const val LANES = 6

        /** Khoảng không báo lại vòng đỏ cùng làn. */
        const val REFRACTORY_NANOS = 300_000_000L

        /** Vòng đỏ và combo giảm cách nhau không quá khoảng này thì chung một Thất Bại. */
        const val MATCH_NANOS = 1_000_000_000L

        const val STRONG_RG = 110
        const val STRONG_G_MAX = 112
        const val STRONG_B_MAX = 72
        const val MEDIUM_R_MIN = 195
        const val MEDIUM_RG = 85
        const val MEDIUM_G_MAX = 118
        const val MEDIUM_B_MAX = 92
        const val MEDIUM_INNER_G_MAX = 112
    }
}
