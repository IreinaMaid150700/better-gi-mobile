package io.github.ireinamaid150700.skiptale.core.music.play

/**
 * Tham số của engine tự chơi (#16, luật Tech lead chốt sau Lần A và thay đổi kế hoạch trên #13). Số đo pixel tính ở
 * khung cao 1080; engine tự đổi theo cỡ khung.
 *
 * @property defaultSpeed tốc độ rơi, px/ms ở khung 1080. Lúc tới vạch luôn tính bằng số này; tốc độ ước chỉ để cảnh báo.
 * @property minSpeed tốc độ nhỏ nhất được nhận từ bộ ước, px/ms; ước ra ngoài khoảng thì bỏ.
 * @property maxSpeed tốc độ lớn nhất được nhận từ bộ ước, px/ms.
 * @property speedWarnRatio lệch quá tỷ lệ này so với [defaultSpeed] thì ghi cảnh báo.
 * @property speedWindowMs cửa sổ trượt của bộ ước tốc độ: chỉ dùng nốt chốt trong chừng này ms gần nhất.
 * @property speedMaxNotes bộ ước dùng nhiều nhất chừng này nốt gần nhất.
 * @property speedMinNotes cửa sổ có ít nốt dùng được hơn số này thì không ước (giữ giá trị gần nhất hoặc mặc định): độ dốc
 *   một nốt lệch tới khoảng 5% vì khối 8 px.
 * @property speedMinSightings nốt cần ít nhất chừng này lần nhìn mới cho độ dốc.
 * @property speedRecomputeMs bộ ước tính lại nhiều nhất mỗi chừng này ms.
 * @property flowerHalfPx nửa chiều cao hoa: tâm hoa ở mép dưới trừ số này.
 * @property groupMs các lần ước lúc tới vạch cùng làn cách trung vị của nốt tối đa chừng này ms thì gộp vào nốt đó.
 * @property minSightings bỏ nốt có ít lần nhìn hơn.
 * @property touchLatencyMs độ trễ một vòng của chạm (Lần A trung bình 55 ms): gửi sớm hơn lúc tới vạch chừng này.
 * @property shortHoldMs nốt nhấn giữ chừng này ms.
 * @property tailReleaseExtraMs nhả nốt giữ trễ thêm chừng này ms sau lúc đuôi tới vạch (đã trừ độ trễ).
 * @property maxHoldMs đầu nốt giữ chưa thấy đuôi thì nhả sau chừng này ms, để không giữ làn mãi khi sót đuôi.
 * @property breakMinHoldMs ngắt thử chỉ áp cho nốt giữ dài từ chừng này ms (đầu tới đuôi, theo lúc tới vạch ước được).
 *   Kế hoạch ghi "từ 0,4 giây"; số mặc định trừ 20 ms sai số đo, vì ở Lần A nốt giữ ngắn nhất (0,4 s) đo ra 395–412 ms.
 * @property breakMinGapMs lần ngắt thử cách lúc nhấn và lúc nhả ít nhất chừng này ms.
 * @property breakMinLeadMs lần ngắt thử phải được đặt trước giờ ngắt ít nhất chừng này ms (tính từ mốc khung).
 */
data class PlayConfig(
    val defaultSpeed: Double = 0.64,
    val minSpeed: Double = 0.3,
    val maxSpeed: Double = 2.0,
    val speedWarnRatio: Double = 0.10,
    val speedWindowMs: Long = 10_000,
    val speedMaxNotes: Int = 20,
    val speedMinNotes: Int = 5,
    val speedMinSightings: Int = 8,
    val speedRecomputeMs: Long = 250,
    val flowerHalfPx: Double = 50.0,
    val groupMs: Double = 80.0,
    val minSightings: Int = 4,
    val touchLatencyMs: Long = 50,
    val shortHoldMs: Long = 30,
    val tailReleaseExtraMs: Long = 20,
    val maxHoldMs: Long = 4_000,
    val breakMinHoldMs: Long = 380,
    val breakMinGapMs: Long = 150,
    val breakMinLeadMs: Long = 40,
) {
    init {
        require(defaultSpeed in minSpeed..maxSpeed) { "defaultSpeed $defaultSpeed outside $minSpeed..$maxSpeed" }
        require(minSpeed > 0) { "minSpeed $minSpeed" }
        require(minSightings >= 1 && speedMinSightings >= 2) { "sightings" }
        require(groupMs > 0 && speedWindowMs > 0 && speedRecomputeMs >= 0) { "windows" }
        require(speedMinNotes in 1..speedMaxNotes) { "speedMinNotes $speedMinNotes not in 1..$speedMaxNotes" }
    }
}
