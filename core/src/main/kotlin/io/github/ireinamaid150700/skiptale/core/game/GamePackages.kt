package io.github.ireinamaid150700.skiptale.core.game

/** Các gói được coi là Genshin Impact. Chỉ hai gói này, không gói nào khác. */
object GamePackages {
    const val GLOBAL = "com.miHoYo.GenshinImpact"
    const val CHINA = "com.miHoYo.Yuanshen"

    val ALL: Set<String> = setOf(GLOBAL, CHINA)

    fun isGame(pkg: String?): Boolean = pkg != null && pkg in ALL
}
