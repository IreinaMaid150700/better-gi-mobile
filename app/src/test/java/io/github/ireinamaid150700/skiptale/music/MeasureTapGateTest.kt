package io.github.ireinamaid150700.skiptale.music

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.music.MeasureTapGate.Action
import io.github.ireinamaid150700.skiptale.music.MeasureTapGate.Run
import org.junit.Test

class MeasureTapGateTest {
    private val gate = MeasureTapGate(quietMs = 1_500)

    @Test fun `rapid taps right after a stop never start a new run`() {
        assertThat(gate.onTap(0, Run.NONE)).isEqualTo(Action.START)
        assertThat(gate.onTap(60_000, Run.RUNNING)).isEqualTo(Action.STOP)
        gate.onRunFinished(60_300)

        val taps = listOf(60_400L, 60_900L, 61_500L, 61_799L).map { gate.onTap(it, Run.NONE) }

        assertThat(taps).containsExactly(Action.IGNORE, Action.IGNORE, Action.IGNORE, Action.IGNORE)
        assertThat(gate.onTap(61_800, Run.NONE)).isEqualTo(Action.START)
    }

    @Test fun `taps right after a start do not stop the run`() {
        assertThat(gate.onTap(0, Run.NONE)).isEqualTo(Action.START)

        assertThat(gate.onTap(200, Run.RUNNING)).isEqualTo(Action.IGNORE)
        assertThat(gate.onTap(1_499, Run.RUNNING)).isEqualTo(Action.IGNORE)
        assertThat(gate.onTap(1_500, Run.RUNNING)).isEqualTo(Action.STOP)
    }

    @Test fun `taps while the run is stopping are ignored however late they come`() {
        assertThat(gate.onTap(0, Run.NONE)).isEqualTo(Action.START)
        assertThat(gate.onTap(30_000, Run.RUNNING)).isEqualTo(Action.STOP)

        assertThat(gate.onTap(45_000, Run.STOPPING)).isEqualTo(Action.IGNORE)
    }

    @Test fun `a run that stops by itself blocks taps for the quiet time after it ends`() {
        assertThat(gate.onTap(0, Run.NONE)).isEqualTo(Action.START)
        gate.onRunFinished(90_000)

        assertThat(gate.onTap(90_800, Run.NONE)).isEqualTo(Action.IGNORE)
        assertThat(gate.onTap(91_500, Run.NONE)).isEqualTo(Action.START)
    }
}
