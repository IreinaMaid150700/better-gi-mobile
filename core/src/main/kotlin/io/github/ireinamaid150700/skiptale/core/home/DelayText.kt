package io.github.ireinamaid150700.skiptale.core.home

/** Đổi [ms] ra số giây kiểu Việt Nam, tới một phần mười: 100 thành "0,1", 1500 thành "1,5", 5000 thành "5". */
fun delaySecondsText(ms: Long): String {
    val tenths = ms / 100
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10},${tenths % 10}"
}
