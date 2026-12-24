package io.github.ireinamaid150700.skiptale.core.game

/**
 * Công cụ của mục Chẩn đoán đang dùng riêng phần chụp và phần chạm (issue #13). Không lưu: mở lại app thì luôn là
 * [NONE].
 *
 * Khác [NONE] thì AutoSkip phải tắt và không bật được. `tap()` của AutoSkip và cử chỉ làn dùng chung
 * `dispatchGesture` mà không có khóa, và một cử chỉ thường hủy cử chỉ làn đang chạy.
 */
enum class ExclusiveTool {
    NONE,

    /** Công cụ "Đo 千音雅集" trong mục Chẩn đoán. */
    MUSIC_MEASURE,

    /** Công cụ "Tự chơi thử" trong mục Chẩn đoán (PR C1): tự chơi với độ lệch lấy từ danh sách mức. */
    MUSIC_PLAY_TEST,
}

/**
 * AutoSkip chỉ được chạy khi người dùng đã bật nó, không có công cụ nào đang dùng riêng chụp và chạm, và chế độ đang
 * dùng là [AppMode.AUTO_SKIP].
 */
fun autoSkipAllowed(enabled: Boolean, tool: ExclusiveTool, mode: AppMode): Boolean =
    enabled && tool == ExclusiveTool.NONE && mode == AppMode.AUTO_SKIP
