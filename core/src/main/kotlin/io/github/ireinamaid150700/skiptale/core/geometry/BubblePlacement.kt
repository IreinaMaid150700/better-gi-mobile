package io.github.ireinamaid150700.skiptale.core.geometry

/**
 * Vị trí nút nổi trên màn ngang (đặc tả Designer mục 4.1). Mọi số tính theo pixel của màn ngang: [width] là cạnh dài,
 * [height] là cạnh ngắn, [density] là số pixel mỗi dp.
 */
class BubblePlacement(private val width: Int, private val height: Int, private val density: Float) {

    private fun dp(value: Int): Int = Math.round(value * density)

    /** Cạnh trái trên của nút [sizePx] ở vị trí mặc định: mép phải cách mép phải màn 24 dp, tâm ở 50% chiều cao. */
    fun defaultPosition(sizePx: Int): Pair<Int, Int> = (width - dp(EDGE_DP) - sizePx) to ((height - sizePx) / 2)

    /**
     * Vùng cấm của đặc tả dựng thành năm hình chữ nhật: 6 làn, nút tạm dừng của game, dải dưới, và hai dải mép trái và
     * phải. Chỉ nút nằm ngoài cả năm mới hợp lệ.
     */
    val forbiddenZones: List<ScreenBox> by lazy {
        val lanesLeft = (width * LANES_LEFT_PERMILLE + 999) / 1000
        val lanesRight = width * LANES_RIGHT_PERMILLE / 1000
        val pauseBottom = height * PAUSE_BOTTOM_PERCENT / 100
        val bottomStrip = (height * BOTTOM_STRIP_PERCENT + 99) / 100
        val edge = dp(EDGE_DP)
        listOf(
            ScreenBox(lanesLeft, 0, lanesRight, height),
            ScreenBox(lanesRight, 0, width, pauseBottom),
            ScreenBox(0, bottomStrip, width, height),
            ScreenBox(0, 0, edge, height),
            ScreenBox(width - edge, 0, width, height),
        )
    }

    /** Hình chữ nhật của nút giao một vùng cấm; chỉ chạm cạnh thì chưa tính. */
    fun intersectsForbidden(box: ScreenBox): Boolean = forbiddenZones.any { overlaps(box, it) }

    /** Nút [sizePx] có tọa độ ([x], [y]) có giao vùng cấm không. */
    fun intersectsForbidden(x: Int, y: Int, sizePx: Int): Boolean = intersectsForbidden(ScreenBox(x, y, x + sizePx, y + sizePx))

    private fun overlaps(a: ScreenBox, b: ScreenBox): Boolean =
        a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    private companion object {
        const val EDGE_DP = 24

        /** Rìa 6 làn: 16,4% và 83,6% bề ngang. */
        const val LANES_LEFT_PERMILLE = 164
        const val LANES_RIGHT_PERMILLE = 836

        /** Nút tạm dừng của game: 25% chiều cao trên cùng; dải dưới từ 85%. */
        const val PAUSE_BOTTOM_PERCENT = 25
        const val BOTTOM_STRIP_PERCENT = 85
    }
}
