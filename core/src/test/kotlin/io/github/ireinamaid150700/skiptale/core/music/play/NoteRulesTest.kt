package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.music.play.BlockColor.BAR
import io.github.ireinamaid150700.skiptale.core.music.play.BlockColor.NONE
import io.github.ireinamaid150700.skiptale.core.music.play.BlockColor.PINK
import io.github.ireinamaid150700.skiptale.core.music.play.BlockColor.YELLOW
import org.junit.Test

class NoteRulesTest {

    /** Dải màu theo chuỗi: Y vàng, P hồng, H thanh nốt giữ, . khác. */
    private fun zone(text: String): Array<BlockColor> = Array(text.length) {
        when (text[it]) {
            'Y' -> YELLOW
            'P' -> PINK
            'H' -> BAR
            else -> NONE
        }
    }

    @Test fun `block colours follow the Tech lead thresholds`() {
        // Số đo của Tech lead trên ảnh Lần A: hoa vàng, hoa hồng, thanh nốt giữ.
        assertThat(classifyBlock(250, 200, 110)).isEqualTo(YELLOW)
        assertThat(classifyBlock(239, 150, 120)).isEqualTo(PINK)
        assertThat(classifyBlock(200, 90, 40)).isEqualTo(BAR)
        // Biên của từng luật.
        assertThat(classifyBlock(235, 160, 100)).isEqualTo(YELLOW)
        assertThat(classifyBlock(234, 200, 100)).isEqualTo(NONE)
        assertThat(classifyBlock(240, 150, 101)).isEqualTo(PINK)
        assertThat(classifyBlock(240, 160, 101)).isEqualTo(NONE)
        assertThat(classifyBlock(240, 100, 90)).isEqualTo(PINK)
        assertThat(classifyBlock(240, 211, 170)).isEqualTo(NONE)
        assertThat(classifyBlock(140, 77, 80)).isEqualTo(BAR)
        assertThat(classifyBlock(140, 78, 80)).isEqualTo(NONE)
    }

    @Test fun `the red miss ring the orange fire the cream connector and the white dot are not note colours`() {
        // Số đo trong #13: vòng đỏ khoảng 235/100/80, lửa cam 207/132/103, đường nối B khoảng 203, chấm trắng.
        assertThat(classifyBlock(235, 100, 80)).isNotEqualTo(PINK)
        assertThat(classifyBlock(235, 100, 80)).isNotEqualTo(YELLOW)
        assertThat(classifyBlock(207, 132, 103)).isEqualTo(NONE)
        assertThat(classifyBlock(240, 235, 203)).isEqualTo(NONE)
        assertThat(classifyBlock(249, 241, 237)).isEqualTo(NONE)
    }

    @Test fun `a flower is a run of at least 7 note blocks with gaps of at most 2 inside the zone`() {
        val flowers = findFlowers(zone("....YYYYYYYYYYYY..................."))
        assertThat(flowers).containsExactly(Flower(top = 4, bottom = 15, pink = false, barAbove = false))
        assertThat(findFlowers(zone("....YY..YYY.YY....................."))).containsExactly(
            Flower(top = 4, bottom = 13, pink = false, barAbove = false),
        )
        assertThat(findFlowers(zone("....YYY...YYYY....................."))).isEmpty()
    }

    @Test fun `runs shorter than 7 blocks like the Hoan My text and the two block connector are not flowers`() {
        assertThat(findFlowers(zone("..........YYYY....................."))).isEmpty()
        assertThat(findFlowers(zone("..........YYYYYY..................."))).isEmpty()
        assertThat(findFlowers(zone("..........PP......................."))).isEmpty()
    }

    @Test fun `a flower touching the top or bottom edge of the read zone is not counted yet`() {
        assertThat(findFlowers(zone("YYYYYYYYYY........................."))).isEmpty()
        assertThat(findFlowers(zone(".........................YYYYYYYYYY"))).isEmpty()
        assertThat(findFlowers(zone("........................YYYYYYYYYY."))).hasSize(1)
    }

    @Test fun `a pink flower with bar blocks right above it has a bar`() {
        assertThat(findFlowers(zone("HHHHPPPPPPPPPPPP...................")).single().barAbove).isTrue()
        assertThat(findFlowers(zone("H.HPPPPPPPPPPPP....................")).single().barAbove).isTrue()
        assertThat(findFlowers(zone("..HPPPPPPPPPPPP....................")).single().barAbove).isFalse()
        val tail = findFlowers(zone("....PPPPPPPPPPPPHHHHHHHH..........."))
        assertThat(tail.single()).isEqualTo(Flower(top = 4, bottom = 15, pink = true, barAbove = false))
    }

    @Test fun `two flowers in one lane are found separately`() {
        val flowers = findFlowers(zone("..YYYYYYYYYYYY.....PPPPPPPPPPPP...."))
        assertThat(flowers.map { it.top to it.pink }).containsExactly(2 to false, 19 to true).inOrder()
    }
}
