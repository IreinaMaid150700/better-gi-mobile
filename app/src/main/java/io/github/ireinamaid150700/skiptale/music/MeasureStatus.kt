package io.github.ireinamaid150700.skiptale.music

import io.github.ireinamaid150700.skiptale.core.music.MeasureSummary

/** Trạng thái của công cụ Đo 千音雅集, đọc qua [io.github.ireinamaid150700.skiptale.AppState.measureStatus]. */
sealed interface MeasureStatus {
    /** Chưa đo lần nào kể từ khi mở app, hoặc công cụ đang tắt. */
    data object Idle : MeasureStatus

    /** Đang đo, bắt đầu lúc [startedAtMillis] (giờ hệ thống). */
    data class Running(val startedAtMillis: Long, val phase: MeasurePhase) : MeasureStatus

    /** Lần đo gần nhất đã dừng; [summary] có lý do dừng và các số đo. */
    data class Finished(val summary: MeasureSummary) : MeasureStatus
}

/** Giai đoạn của một lần đo. */
enum class MeasurePhase {
    /** Đang tìm 6 làn và vạch. */
    FINDING_LANES,

    /** Đang chạm thử 30/50 ms lúc đếm ngược. */
    PROBING,

    /** Đang ghi, không chạm gì. */
    RECORDING,
}
