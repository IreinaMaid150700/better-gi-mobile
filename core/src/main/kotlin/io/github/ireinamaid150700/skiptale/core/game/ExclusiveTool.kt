package io.github.ireinamaid150700.skiptale.core.game

/**
 * Công cụ đang dùng riêng phần chụp và phần chạm (issue #13). Không lưu: mở lại app thì luôn là [NONE].
 *
 * Khác [NONE] thì AutoSkip phải tắt và không bật được. `tap()` của AutoSkip và cử chỉ làn dùng chung
 * `dispatchGesture` mà không có khóa, và một cử chỉ thường hủy cử chỉ làn đang chạy.
 */
enum class ExclusiveTool {
    NONE,

    /** Công cụ "Đo 千音雅集" trong mục Chẩn đoán. */
    MUSIC_MEASURE,
}

/** AutoSkip chỉ được chạy khi người dùng đã bật nó và không có công cụ nào đang dùng riêng chụp và chạm. */
fun autoSkipAllowed(enabled: Boolean, tool: ExclusiveTool): Boolean = enabled && tool == ExclusiveTool.NONE
