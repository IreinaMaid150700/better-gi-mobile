package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class OffsetLevelsTest {

    @Test
    fun `level text shows zero without a sign and other levels with one`() {
        assertThat(levelText(0)).isEqualTo("0")
        assertThat(levelText(30)).isEqualTo("+30")
        assertThat(levelText(-30)).isEqualTo("-30")
    }

    @Test
    fun `the list runs from minus 60 to plus 60 in steps of 15 and starts at 0`() {
        assertThat(TEST_LEVELS_MS).containsExactly(-60, -45, -30, -15, 0, 15, 30, 45, 60).inOrder()
        assertThat(OffsetLevels().current).isEqualTo(0)
        assertThat(OffsetLevels().lastPlayed).isNull()
    }

    @Test
    fun `plays that reach the end walk the default order 0 then minus 30 plus 30 minus 60 plus 60`() {
        var levels = OffsetLevels()
        val seen = mutableListOf(levels.current)
        repeat(4) {
            levels = levels.afterPlay(complete = true)
            seen += levels.current
        }
        assertThat(seen).containsExactly(0, -30, 30, -60, 60).inOrder()
    }

    @Test
    fun `the last level of the default order stays after a complete play`() {
        val levels = OffsetLevels(current = 60).afterPlay(complete = true)
        assertThat(levels.current).isEqualTo(60)
        assertThat(levels.lastPlayed).isEqualTo(60)
    }

    @Test
    fun `a play stopped early keeps the level and remembers it as last played`() {
        val levels = OffsetLevels(current = -30).afterPlay(complete = false)
        assertThat(levels.current).isEqualTo(-30)
        assertThat(levels.lastPlayed).isEqualTo(-30)
    }

    @Test
    fun `a level picked outside the default order stays after a complete play`() {
        val levels = OffsetLevels().pick(15).afterPlay(complete = true)
        assertThat(levels.current).isEqualTo(15)
        assertThat(levels.lastPlayed).isEqualTo(15)
    }

    @Test
    fun `replay goes back to the level just played`() {
        val after = OffsetLevels().afterPlay(complete = true)
        assertThat(after.current).isEqualTo(-30)
        val replay = after.replayLast()
        assertThat(replay.current).isEqualTo(0)
        assertThat(replay.lastPlayed).isEqualTo(0)
        assertThat(OffsetLevels().replayLast()).isEqualTo(OffsetLevels())
    }

    @Test
    fun `pick takes any level of the list and refuses others`() {
        assertThat(OffsetLevels().pick(-45).current).isEqualTo(-45)
        assertThrows(IllegalArgumentException::class.java) { OffsetLevels().pick(10) }
        assertThrows(IllegalArgumentException::class.java) { OffsetLevels(current = 75) }
    }

    @Test
    fun `saved values outside the list fall back to level 0 and no last level`() {
        assertThat(OffsetLevels.restore(current = 30, lastPlayed = -30)).isEqualTo(OffsetLevels(30, -30))
        assertThat(OffsetLevels.restore(current = 7, lastPlayed = 99)).isEqualTo(OffsetLevels())
        assertThat(OffsetLevels.restore(current = null, lastPlayed = null)).isEqualTo(OffsetLevels())
    }

    @Test
    fun `level labels are signed and used in folder and file names`() {
        assertThat(levelLabel(0)).isEqualTo("+0")
        assertThat(levelLabel(-30)).isEqualTo("-30")
        assertThat(levelLabel(45)).isEqualTo("+45")
    }
}
