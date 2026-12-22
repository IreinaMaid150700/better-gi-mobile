package io.github.ireinamaid150700.skiptale.core.touch

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class ChangeBatcherTest {

    private fun down(at: Long, lane: Int) = LaneChange(at, lane, down = true)
    private fun up(at: Long, lane: Int) = LaneChange(at, lane, down = false)

    @Test fun `changes less than 4 ms after the first one share a batch`() {
        val batches = batchChanges(listOf(down(100, 0), down(101, 1), up(103, 2)))
        assertThat(batches).containsExactly(ChangeBatch(100, setOf(0, 1), setOf(2)))
    }

    @Test fun `a change 4 ms after the first one starts a new batch`() {
        val batches = batchChanges(listOf(down(100, 0), down(104, 1)))
        assertThat(batches).containsExactly(ChangeBatch(100, setOf(0), emptySet()), ChangeBatch(104, setOf(1), emptySet()))
            .inOrder()
    }

    @Test fun `the window counts from the first change, so a steady stream does not chain into one batch`() {
        val batches = batchChanges(listOf(down(0, 0), down(3, 1), down(6, 2), down(9, 3)))
        assertThat(batches.map { it.atMs }).containsExactly(0L, 6L).inOrder()
    }

    @Test fun `release then press of the same lane never share a batch`() {
        val batches = batchChanges(listOf(up(200, 3), down(201, 3)))
        assertThat(batches).containsExactly(ChangeBatch(200, emptySet(), setOf(3)), ChangeBatch(201, setOf(3), emptySet()))
            .inOrder()
    }

    @Test fun `press then release of the same lane never share a batch`() {
        val batches = batchChanges(listOf(down(0, 1), up(0, 1)))
        assertThat(batches).hasSize(2)
    }

    @Test fun `other lanes after the split go with the second batch`() {
        val batches = batchChanges(listOf(up(10, 0), down(11, 0), down(12, 4)))
        assertThat(batches).containsExactly(ChangeBatch(10, emptySet(), setOf(0)), ChangeBatch(11, setOf(0, 4), emptySet()))
            .inOrder()
    }

    @Test fun `chord at one instant is one batch`() {
        assertThat(batchChanges(listOf(down(50, 0), down(50, 2), down(50, 5)))).containsExactly(ChangeBatch(50, setOf(0, 2, 5), emptySet()))
    }

    @Test fun `empty input gives no batch`() {
        assertThat(batchChanges(emptyList())).isEmpty()
    }

    @Test fun `unsorted input is refused`() {
        assertThrows(IllegalArgumentException::class.java) { batchChanges(listOf(down(10, 0), up(5, 0))) }
    }
}
