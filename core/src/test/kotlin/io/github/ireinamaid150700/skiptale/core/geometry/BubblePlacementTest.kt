package io.github.ireinamaid150700.skiptale.core.geometry

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Màn của chủ: 2376×1080 px = 792×360 dp, mật độ 3,0; nút 56 dp = 168 px. */
class BubblePlacementTest {

    private val density = 3f
    private val size = 168
    private val placement = BubblePlacement(2376, 1080, density)

    private fun dp(px: Int) = px / density

    private fun hit(xDp: Int, yDp: Int) = placement.intersectsForbidden(xDp * 3, yDp * 3, size)

    @Test fun `default position is 24 dp from the right edge and centred in height`() {
        val (x, y) = placement.defaultPosition(size)
        assertThat(dp(x)).isEqualTo(712f)
        assertThat(dp(x + size)).isEqualTo(768f)
        assertThat(dp(y)).isEqualTo(152f)
        assertThat(dp(y + size)).isEqualTo(208f)
    }

    @Test fun `the default position is outside every forbidden zone`() {
        val (x, y) = placement.defaultPosition(size)
        assertThat(placement.intersectsForbidden(x, y, size)).isFalse()
    }

    @Test fun `forbidden zones match the numbers of the spec in dp`() {
        val zones = placement.forbiddenZones.map { listOf(dp(it.left), dp(it.top), dp(it.right), dp(it.bottom)) }
        assertThat(zones[0]).containsExactly(130f, 0f, 662f, 360f).inOrder()
        assertThat(zones[1]).containsExactly(662f, 0f, 792f, 90f).inOrder()
        assertThat(zones[2]).containsExactly(0f, 306f, 792f, 360f).inOrder()
        assertThat(zones[3]).containsExactly(0f, 0f, 24f, 360f).inOrder()
        assertThat(zones[4]).containsExactly(768f, 0f, 792f, 360f).inOrder()
    }

    @Test fun `the safe area on the right is x 662 to 768 and y 90 to 306`() {
        assertThat(hit(662, 90)).isFalse()
        assertThat(hit(662, 250)).isFalse() // 250 + 56 = 306
        assertThat(hit(712, 152)).isFalse()
        // Rộng 106 dp, nên nút 56 dp trượt được tới 712 mà không chạm mép phải.
        assertThat(hit(712, 90)).isFalse()
    }

    @Test fun `one dp past each border of the safe area is forbidden`() {
        assertThat(hit(661, 152)).isTrue() // vào 6 làn
        assertThat(hit(713, 152)).isTrue() // vào mép phải 24 dp
        assertThat(hit(700, 89)).isTrue() // vào nút tạm dừng của game
        assertThat(hit(700, 251)).isTrue() // vào dải dưới
    }

    @Test fun `lane block covers the full height and the left edge strip`() {
        assertThat(hit(300, 152)).isTrue()
        assertThat(hit(300, 0)).isTrue()
        assertThat(hit(10, 152)).isTrue() // mép trái 24 dp
        assertThat(hit(24, 152)).isFalse() // sát mép trái ngoài vùng 6 làn, vùng trống giữa 24 và 130 dp
    }

    @Test fun `touching a zone border without overlapping is allowed`() {
        assertThat(placement.intersectsForbidden(ScreenBox(1986, 270, 2154, 438))).isFalse()
    }

    @Test fun `a phone sized landscape screen scales the zones with the screen`() {
        val small = BubblePlacement(1600, 720, 2f)
        val size56 = 112
        val (x, y) = small.defaultPosition(size56)
        assertThat(x).isEqualTo(1600 - 48 - 112)
        assertThat(y).isEqualTo((720 - 112) / 2)
        assertThat(small.intersectsForbidden(x, y, size56)).isFalse()
    }
}
