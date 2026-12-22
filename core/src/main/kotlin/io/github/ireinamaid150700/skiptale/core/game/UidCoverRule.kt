package io.github.ireinamaid150700.skiptale.core.game

/** Loại cửa sổ theo `AccessibilityWindowInfo`; loại khác gộp vào [OTHER]. */
enum class WindowKind { APPLICATION, INPUT_METHOD, SYSTEM, ACCESSIBILITY_OVERLAY, SPLIT_SCREEN_DIVIDER, OTHER }

/**
 * Một cửa sổ trong danh sách cửa sổ Android báo cho dịch vụ Trợ năng. Chỉ có tên gói, loại và vị trí trên màn hình
 * thật (cạnh phải, dưới là biên mở); không có nội dung. [packageName] null khi không đọc được, và với cửa sổ không phải cửa sổ ứng dụng (luật không cần).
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

/** Màn hình thật theo hướng xoay hiện tại, gồm cả tai thỏ. [rotation] là `Surface.ROTATION_*`. */
data class ScreenShape(val width: Int, val height: Int, val rotation: Int = 0)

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

    /**
     * Gói hệ thống trong danh sách giữ mà cửa sổ có thể báo khung toàn màn hình dù chỉ là bảng hay hộp thoại trong suốt
     * trên game (bảng chia sẻ, chọn ứng dụng, hộp thoại quyền): luôn giữ mảng che. Play Store và trợ lý game không ở đây:
     * màn toàn màn hình của chúng che hết game, nên ẩn.
     */
    val ALWAYS_KEEP_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.intentresolver",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
    )

    /** Cửa sổ phải phủ ít nhất phần này của mỗi chiều màn hình mới tính là toàn màn hình. */
    const val FULL_SCREEN_FRACTION = 0.9

    /**
     * Game là cửa sổ active nhưng không có trong danh sách cửa sổ: giữ mảng che tối đa chừng này mili giây, tính từ lần
     * kiểm đầu tiên thấy gói active là game mà game chưa có trong danh sách. Đủ cho lúc thả thanh thông báo hay cài đặt
     * nhanh (khoảng 160 ms trên máy ảo API 37), dù thanh đã mở bao lâu; không đủ để mảng che kẹt trên màn hình chính khi
     * focus chưa rời game.
     */
    const val GAME_ACTIVE_GRACE_MS = 1_000L

    /**
     * Chỉ gọi khi công tắc bật và dịch vụ Trợ năng đang kết nối; hai điều kiện đó do người gọi lo.
     *
     * @param locked máy đang khóa hoặc màn hình tắt.
     * @param windows danh sách cửa sổ; `null` hoặc rỗng là không đọc được.
     * @param activePackage gói của cửa sổ active; `null` là không đọc được.
     * @param showing mảng che đang hiện sau lần kiểm trước.
     * @param gameActiveUnlistedForMs gói active là game mà game không có trong danh sách đã bao lâu; `null` khi không như vậy.
     */
    fun shouldShow(
        locked: Boolean,
        screen: ScreenShape,
        windows: List<ScreenWindow>?,
        activePackage: String?,
        showing: Boolean,
        gameActiveUnlistedForMs: Long? = null,
    ): Boolean {
        if (locked) return false
        // Chỉ tính khi màn hình đang ngang; mở game từ màn dọc thì chờ xoay xong.
        if (screen.width <= screen.height) return false
        if (windows.isNullOrEmpty()) return showing
        val games = windows.filter { isGameWindow(it) }
        if (games.isNotEmpty()) return gameListed(games, windows, screen)
        if (activePackage == null || !showing) return showing
        // Game đã active lại nhưng chưa trở lại danh sách, như lúc thanh cài đặt nhanh đang thu lên: ẩn lúc này làm lộ số.
        if (GamePackages.isGame(activePackage)) {
            return gameActiveUnlistedForMs != null && gameActiveUnlistedForMs <= GAME_ACTIVE_GRACE_MS
        }
        if (activePackage in ALWAYS_KEEP_PACKAGES) return true
        if (activePackage !in KEEP_ACTIVE_PACKAGES) return false
        // Gói trong danh sách giữ mà mở một màn toàn màn hình (Play Store, trợ lý game) thì game không còn hiện: ẩn.
        val activeWindow = windows.firstOrNull { it.active } ?: return true
        return !(activeWindow.kind == WindowKind.APPLICATION && fillsScreen(activeWindow, screen))
    }

    /**
     * Game có trong danh sách. Một cửa sổ game toàn màn hình là đủ để hiện: game có thể mở thêm cửa sổ con nhỏ ở trên,
     * như ô nhập chữ nằm trên bàn phím. Không cửa sổ game nào toàn màn hình mà có app khác hoặc thanh chia đôi màn hình:
     * game ở nửa màn hình, cửa sổ nổi hoặc màn Đa nhiệm, nên ẩn. Chỉ còn cửa sổ con của game: cửa sổ chính bị cửa sổ con
     * chặn chạm nên Android bỏ khỏi danh sách, nhưng game vẫn hiện trên màn hình, nên hiện, kể cả ngay sau khi mở khóa,
     * kết nối lại Trợ năng hay bật công tắc.
     */
    private fun gameListed(games: List<ScreenWindow>, windows: List<ScreenWindow>, screen: ScreenShape): Boolean {
        if (games.any { fillsScreen(it, screen) }) return true
        return windows.none {
            it.kind == WindowKind.SPLIT_SCREEN_DIVIDER ||
                (it.kind == WindowKind.APPLICATION && it.packageName != null && !GamePackages.isGame(it.packageName))
        }
    }

    /** Cửa sổ ứng dụng của game, tính cả cửa sổ con. */
    fun isGameWindow(w: ScreenWindow): Boolean = w.kind == WindowKind.APPLICATION && GamePackages.isGame(w.packageName)

    private fun fillsScreen(w: ScreenWindow, screen: ScreenShape): Boolean =
        w.right - w.left >= screen.width * FULL_SCREEN_FRACTION && w.bottom - w.top >= screen.height * FULL_SCREEN_FRACTION
}
