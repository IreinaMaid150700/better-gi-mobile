package io.github.ireinamaid150700.skiptale.core.game

/**
 * Chế độ đang dùng (issue #13): mỗi lúc chỉ một chế độ. Lưu trong SharedPreferences `settings`, khóa `mode`; trạng thái
 * chạy thì không lưu, nên mở lại app thì AutoSkip tắt và 千音雅集 ở Sẵn sàng.
 */
enum class AppMode {
    /** Tự tua hội thoại, chế độ mặc định lần đầu. */
    AUTO_SKIP,

    /** Tự chơi 千音雅集. */
    MUSIC,
}

/** Giá trị đã lưu của khóa `mode`; thiếu hoặc lạ thì là [AppMode.AUTO_SKIP]. */
fun decodeAppMode(name: String?): AppMode = AppMode.entries.firstOrNull { it.name == name } ?: AppMode.AUTO_SKIP

/** Phần nhận cú chạm nút nổi và quyết định hình của nút. */
enum class BubbleOwner {
    /** Bật, tắt tự tua như trước. */
    AUTO_SKIP,

    /** Công cụ "Đo 千音雅集" (PR A). */
    MUSIC_MEASURE,

    /** Phiên tự chơi: chế độ 千音雅集, hoặc công cụ "Tự chơi thử" trong Chẩn đoán. */
    MUSIC_PLAY,
}

/** Công cụ của mục Chẩn đoán xét trước chế độ: đang bật công cụ nào thì nút nổi thuộc công cụ đó. */
fun bubbleOwner(mode: AppMode, tool: ExclusiveTool): BubbleOwner = when (tool) {
    ExclusiveTool.MUSIC_MEASURE -> BubbleOwner.MUSIC_MEASURE
    ExclusiveTool.MUSIC_PLAY_TEST -> BubbleOwner.MUSIC_PLAY
    ExclusiveTool.NONE -> if (mode == AppMode.MUSIC) BubbleOwner.MUSIC_PLAY else BubbleOwner.AUTO_SKIP
}
