package io.github.ireinamaid150700.skiptale.core.game

/**
 * Nhớ gói của cửa sổ đang active. Gói null (không biết cửa sổ nào) được coi là không phải game.
 */
class ForegroundTracker {
    @Volatile
    var currentPackage: String? = null
        private set

    val isGameForeground: Boolean get() = GamePackages.isGame(currentPackage)

    /** Gán thẳng [activePackage] (kể cả null). Trả `true` khi [currentPackage] thay đổi. */
    @Synchronized
    fun update(activePackage: String?): Boolean {
        val previous = currentPackage
        currentPackage = activePackage
        return previous != activePackage
    }
}
