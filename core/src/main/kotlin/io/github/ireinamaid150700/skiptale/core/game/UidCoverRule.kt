package io.github.ireinamaid150700.skiptale.core.game

/** Loại cửa sổ theo `AccessibilityWindowInfo`; loại khác gộp vào [OTHER]. */
enum class WindowKind { APPLICATION, INPUT_METHOD, SYSTEM, ACCESSIBILITY_OVERLAY, SPLIT_SCREEN_DIVIDER, OTHER }

/**
 * Một cửa sổ trong danh sách cửa sổ Android báo cho dịch vụ Trợ năng. Chỉ có tên gói, loại và vị trí trên màn hình
 * thật (cạnh phải, dưới là biên mở); không có nội dung. [packageName] null khi không đọc được.
 */
data class ScreenWindow(
    val packageName: String?,
    val kind: WindowKind,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val active: Boolean = false,
)

/** Mảng che UID có được hiện ở lần kiểm này không. */
object UidCoverRule {

    /**
     * Cửa sổ active thuộc các gói này thì giữ mảng che dù game đã rời danh sách cửa sổ: các lớp phủ chiếm hết vùng chạm
     * (thanh thông báo, hộp thoại quyền, bảng chia sẻ...) làm Android bỏ game khỏi danh sách trong khi UID vẫn thấy được.
     * Tên gói của OPPO/ColorOS là dữ liệu tự đặt, chưa thấy trong log máy thật; log `uid cover windows` dùng để bổ sung.
     */
    val KEEP_ACTIVE_PACKAGES: Set<String> = setOf(
        // Giao diện hệ thống: thanh thông báo, bảng điều khiển nhanh, âm lượng, nút nguồn.
        "com.android.systemui",
        // Hộp thoại quyền.
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        // Bảng chia sẻ: gói `android` tới Android 13, `com.android.intentresolver` từ Android 14.
        "android",
        "com.android.intentresolver",
        // Thanh toán qua Google Play.
        "com.android.vending",
        // OPPO/ColorOS (tự đặt): trợ lý game, chụp màn hình, quay màn hình.
        "com.oplus.games",
        "com.coloros.gamespaceui",
        "com.oplus.screenshot",
        "com.coloros.screenshot",
        "com.oplus.screenrecorder",
        "com.coloros.screenrecorder",
    )

    /** Cửa sổ game phải phủ ít nhất phần này của mỗi chiều màn hình; nhỏ hơn là nửa màn hình hoặc cửa sổ nổi. */
    const val FULL_SCREEN_FRACTION = 0.9

    /**
     * @param screenWidth chiều rộng màn hình thật theo hướng xoay hiện tại.
     * @param windows danh sách cửa sổ; `null` hoặc rỗng là không đọc được.
     * @param activePackage gói của cửa sổ active; `null` là không đọc được.
     * @param showing mảng che đang hiện sau lần kiểm trước.
     */
    fun shouldShow(
        enabled: Boolean,
        accessibilityConnected: Boolean,
        locked: Boolean,
        screenWidth: Int,
        screenHeight: Int,
        windows: List<ScreenWindow>?,
        activePackage: String?,
        showing: Boolean,
    ): Boolean {
        if (!enabled || !accessibilityConnected || locked) return false
        // Chỉ tính khi màn hình đang ngang; mở game từ màn dọc thì chờ xoay xong.
        if (screenWidth <= screenHeight) return false
        if (windows.isNullOrEmpty()) return showing
        val game = windows.firstOrNull { it.kind == WindowKind.APPLICATION && GamePackages.isGame(it.packageName) }
        if (game != null) return fillsScreen(game, screenWidth, screenHeight)
        if (activePackage == null) return showing
        // Game đã active lại nhưng chưa trở lại danh sách, như lúc thanh cài đặt nhanh đang thu lên (log máy ảo API 37):
        // ẩn lúc này làm lộ số một nhịp.
        return showing && (activePackage in KEEP_ACTIVE_PACKAGES || GamePackages.isGame(activePackage))
    }

    private fun fillsScreen(w: ScreenWindow, screenWidth: Int, screenHeight: Int): Boolean =
        w.right - w.left >= screenWidth * FULL_SCREEN_FRACTION && w.bottom - w.top >= screenHeight * FULL_SCREEN_FRACTION
}
