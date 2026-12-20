package io.github.ireinamaid150700.skiptale.core.game

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ForegroundTrackerTest {
    private val t = ForegroundTracker()

    @Test fun `starts with no game`() { assertThat(t.isGameForeground).isFalse() }

    @Test fun `global and china packages are games`() {
        t.update(GamePackages.GLOBAL); assertThat(t.isGameForeground).isTrue()
        t.update(GamePackages.CHINA); assertThat(t.isGameForeground).isTrue()
    }

    @Test fun `update reports changes only`() {
        assertThat(t.update(GamePackages.GLOBAL)).isTrue(); assertThat(t.update(GamePackages.GLOBAL)).isFalse()
    }

    @Test fun `system ui pauses the game`() {
        t.update(GamePackages.GLOBAL); t.update("com.android.systemui"); assertThat(t.isGameForeground).isFalse()
    }

    @Test fun `own app is not the game`() {
        t.update(GamePackages.GLOBAL); t.update("io.github.ireinamaid150700.skiptale"); assertThat(t.isGameForeground).isFalse()
    }

    @Test fun `unknown active window pauses`() {
        t.update(GamePackages.GLOBAL); t.update(null)
        assertThat(t.isGameForeground).isFalse(); assertThat(t.currentPackage).isNull()
    }
}
