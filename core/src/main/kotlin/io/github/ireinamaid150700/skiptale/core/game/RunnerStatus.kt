package io.github.ireinamaid150700.skiptale.core.game

/**
 * Trạng thái của runner, dùng cho đèn báo.
 *
 * - [OFF]: chưa chạy.
 * - [NEED_ACCESSIBILITY]: thiếu dịch vụ Trợ năng.
 * - [NEED_CAPTURE]: chưa cấp quyền chụp màn hình.
 * - [PAUSED_NOT_GAME]: app đang mở không phải game, tạm dừng chạm.
 * - [IDLE]: đang chạy, không thấy hội thoại.
 * - [IN_TALK]: đang hội thoại.
 * - [WAITING_USER_OPTION]: lựa chọn đang hiện và cài đặt là Không chọn; chờ người dùng tự chọn.
 */
enum class RunnerStatus { OFF, NEED_ACCESSIBILITY, NEED_CAPTURE, PAUSED_NOT_GAME, IDLE, IN_TALK, WAITING_USER_OPTION }
