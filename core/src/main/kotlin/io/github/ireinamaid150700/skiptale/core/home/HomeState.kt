package io.github.ireinamaid150700.skiptale.core.home

/** Android 13: từ đây app cài từ file APK bị hạn chế bật Trợ năng, và thông báo phải xin quyền. */
private const val SDK_TIRAMISU = 33

/**
 * Phiên chia sẻ màn hình.
 *
 * - [REQUESTING]: hộp thoại của Android đang mở.
 * - [STARTING]: người dùng đã đồng ý, đang chờ dịch vụ chụp.
 * - [REFUSED], [START_FAILED], [STOPPED_BY_SYSTEM]: kết quả lần gần nhất, giữ đến lần bắt đầu sau.
 */
enum class CaptureState { IDLE, REQUESTING, STARTING, RUNNING, REFUSED, START_FAILED, STOPPED_BY_SYSTEM }

/** Dịch vụ chụp vừa bị hủy: phiên đang mở hay đang chạy thì kết thúc, còn lý do đã ghi thì giữ. */
fun CaptureState.afterServiceDestroyed(): CaptureState = when (this) {
    CaptureState.STARTING, CaptureState.RUNNING -> CaptureState.IDLE
    else -> this
}

/** [CONNECTING]: cài đặt của máy đang bật nhưng dịch vụ chưa kết nối, còn trong thời gian chờ. */
enum class AccessibilityState { OFF, CONNECTING, CONNECTED, NOT_RESPONDING }

fun accessibilityState(enabledInSettings: Boolean, connected: Boolean, graceElapsed: Boolean): AccessibilityState = when {
    connected -> AccessibilityState.CONNECTED
    !enabledInSettings -> AccessibilityState.OFF
    graceElapsed -> AccessibilityState.NOT_RESPONDING
    else -> AccessibilityState.CONNECTING
}

/**
 * [enabledServices] là giá trị `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`: các tên `gói/lớp` cách nhau
 * bằng dấu `:`. Lớp có thể viết rút gọn, bắt đầu bằng dấu chấm.
 */
fun isServiceListed(enabledServices: String?, packageName: String, className: String): Boolean =
    enabledServices.orEmpty().split(':').any { entry ->
        val pkg = entry.substringBefore('/')
        val cls = entry.substringAfter('/', "")
        pkg == packageName && (if (cls.startsWith('.')) pkg + cls else cls) == className
    }

/** Khối chính của màn Thiết lập; S1 đến S10 là mã trong đặc tả giao diện (S2 là bảng hướng dẫn). */
enum class HomeState {
    /** S1 */
    NEED_ACCESSIBILITY,

    /** S3 */
    ACCESSIBILITY_NOT_RESPONDING,

    /** S4 */
    READY,

    /** S5 */
    STARTING,

    /** S6: đang chia sẻ màn hình, chế độ hiện tại chưa chạy (AutoSkip tắt, hoặc 千音雅集 sẵn sàng hay tạm dừng). */
    AUTO_SKIP_OFF,

    /** S7: đang chia sẻ màn hình, chế độ hiện tại đang chạy (AutoSkip bật, hoặc 千音雅集 đang tự chơi). */
    AUTO_SKIP_ON,

    /** S8 */
    CAPTURE_REFUSED,

    /** S9 */
    START_FAILED,

    /** S10 */
    STOPPED_BY_SYSTEM,
}

/**
 * Trợ năng xét trước; trong lúc chờ kết nối ([AccessibilityState.CONNECTING]) thì hiện theo phiên chia sẻ.
 * [modeRunning] là cờ "đang chạy" của chế độ hiện tại (xem [io.github.ireinamaid150700.skiptale.core.game.modeRunning]).
 */
fun homeState(accessibility: AccessibilityState, capture: CaptureState, modeRunning: Boolean): HomeState = when {
    accessibility == AccessibilityState.OFF -> HomeState.NEED_ACCESSIBILITY
    accessibility == AccessibilityState.NOT_RESPONDING -> HomeState.ACCESSIBILITY_NOT_RESPONDING
    else -> when (capture) {
        CaptureState.IDLE -> HomeState.READY
        CaptureState.REQUESTING, CaptureState.STARTING -> HomeState.STARTING
        CaptureState.RUNNING -> if (modeRunning) HomeState.AUTO_SKIP_ON else HomeState.AUTO_SKIP_OFF
        CaptureState.REFUSED -> HomeState.CAPTURE_REFUSED
        CaptureState.START_FAILED -> HomeState.START_FAILED
        CaptureState.STOPPED_BY_SYSTEM -> HomeState.STOPPED_BY_SYSTEM
    }
}

/** [CAN_ASK]: còn mở được hộp xin quyền của Android; [BLOCKED]: chỉ bật được trong cài đặt của máy. */
enum class NotificationState { GRANTED, CAN_ASK, BLOCKED }

/**
 * @param rationale `shouldShowRequestPermissionRationale`.
 * @param asked app đã từng hỏi mà không được cấp. Máy mới cài cũng đọc ra `enabled = false`, nên phải có cờ này.
 */
fun notificationState(sdkInt: Int, enabled: Boolean, rationale: Boolean, asked: Boolean): NotificationState = when {
    enabled -> NotificationState.GRANTED
    sdkInt < SDK_TIRAMISU -> NotificationState.BLOCKED
    rationale -> NotificationState.CAN_ASK
    asked -> NotificationState.BLOCKED
    else -> NotificationState.CAN_ASK
}

/** Dòng phụ dưới khối chính. */
enum class SecondaryRow { ASK_NOTIFICATIONS, NOTIFICATIONS_BLOCKED, ALL_GRANTED }

fun secondaryRow(notifications: NotificationState, accessibility: AccessibilityState): SecondaryRow? = when (notifications) {
    NotificationState.CAN_ASK -> SecondaryRow.ASK_NOTIFICATIONS
    NotificationState.BLOCKED -> SecondaryRow.NOTIFICATIONS_BLOCKED
    NotificationState.GRANTED -> SecondaryRow.ALL_GRANTED.takeIf { accessibility == AccessibilityState.CONNECTED }
}

/** Tự mở bảng hướng dẫn một lần: người dùng đã vào cài đặt Trợ năng mà quay lại vẫn tắt. */
fun shouldAutoOpenHelp(sdkInt: Int, openedSettings: Boolean, enabledInSettings: Boolean, alreadyShown: Boolean): Boolean =
    sdkInt >= SDK_TIRAMISU && openedSettings && !enabledInSettings && !alreadyShown
