package io.github.ireinamaid150700.skiptale.core.music.play

/**
 * Màu của một khối trong vùng đọc (khối 8 hàng × dải giữa 40 px ở khung cao 1080, trung bình R, G, B), theo luật nhận
 * nốt Tech lead chốt sau Lần A (#16). Ba luật không chồng lên nhau.
 */
enum class BlockColor {
    /** Hoa vàng: R ≥ 235, G ≥ 160, B ≤ 150, G − B ≥ 60. */
    YELLOW,

    /** Hoa hồng: R ≥ 235, G 100–210, B 90–170, G − B < 55. */
    PINK,

    /** Thanh nốt giữ: R ≥ 140, G ≤ 0,55 × R, B ≤ 80. */
    BAR,

    NONE,
}

/** Màu của khối có trung bình [r], [g], [b] (0..255). */
fun classifyBlock(r: Int, g: Int, b: Int): BlockColor = when {
    r >= 235 && g >= 160 && b <= 150 && g - b >= 60 -> BlockColor.YELLOW
    r >= 235 && g in 100..210 && b in 90..170 && g - b < 55 -> BlockColor.PINK
    r >= 140 && g * 100 <= r * 55 && b <= 80 -> BlockColor.BAR
    else -> BlockColor.NONE
}

/** Trong một hoa được hở tối đa chừng này khối liền nhau không phải màu hoa. */
const val FLOWER_MAX_GAP_BLOCKS = 2

/** Hoa dài ít nhất chừng này khối (hoa thật dài 11–12 khối, khoảng 100 px). Chữ "Hoàn Mỹ" cao nhiều nhất khoảng 4 khối. */
const val FLOWER_MIN_BLOCKS = 7

/** Số khối ngay trên hoa được xét để tìm thanh nốt giữ; cần ít nhất [BAR_MIN_BLOCKS] khối thanh. */
const val BAR_LOOK_BLOCKS = 3
const val BAR_MIN_BLOCKS = 2

/**
 * Một hoa trong vùng đọc của một làn, chỉ số khối tính từ đỉnh vùng đọc.
 *
 * @property top khối đầu (trên cùng) của hoa.
 * @property bottom khối cuối (dưới cùng) của hoa, tính cả khối đó; mép dưới của hoa là mép dưới khối này.
 * @property pink hoa hồng (số khối hồng nhiều hơn số khối vàng); không thì là hoa vàng.
 * @property barAbove có thanh nốt giữ ngay phía trên: ít nhất [BAR_MIN_BLOCKS] trong [BAR_LOOK_BLOCKS] khối ngay trên [top].
 */
data class Flower(val top: Int, val bottom: Int, val pink: Boolean, val barAbove: Boolean)

/**
 * Các hoa trong [zone] (màu từng khối của vùng đọc một làn, từ trên xuống), từ trên xuống. Hoa là một dãy khối vàng
 * hoặc hồng, hở tối đa [FLOWER_MAX_GAP_BLOCKS] khối, dài ít nhất [FLOWER_MIN_BLOCKS] khối, không chạm khối đầu hay khối
 * cuối của vùng. Đường nối ngang giữa hai làn (2 khối, màu kem) và chữ phán định không đủ dài nên bị loại.
 */
fun findFlowers(zone: Array<BlockColor>): List<Flower> {
    val out = ArrayList<Flower>(2)
    var b = 0
    while (b < zone.size) {
        if (!zone[b].isFlower()) {
            b++
            continue
        }
        val start = b
        var last = b
        var gap = 0
        var pinks = 0
        var yellows = 0
        while (b < zone.size) {
            val c = zone[b]
            if (c.isFlower()) {
                last = b
                gap = 0
                if (c == BlockColor.PINK) pinks++ else yellows++
            } else if (++gap > FLOWER_MAX_GAP_BLOCKS) {
                break
            }
            b++
        }
        if (last - start + 1 >= FLOWER_MIN_BLOCKS && start > 0 && last < zone.size - 1) {
            val bars = (maxOf(0, start - BAR_LOOK_BLOCKS) until start).count { zone[it] == BlockColor.BAR }
            out += Flower(start, last, pink = pinks > yellows, barAbove = bars >= BAR_MIN_BLOCKS)
        }
        b = last + 1
    }
    return out
}

private fun BlockColor.isFlower() = this == BlockColor.YELLOW || this == BlockColor.PINK
