package io.github.ireinamaid150700.skiptale.core.vision

import io.github.ireinamaid150700.skiptale.core.geometry.Box

/** Một bong bóng lựa chọn thường: [box] là chỗ khớp ảnh mẫu, [orange] khi chữ bên phải có màu cam. */
data class OptionBubble(val box: Box, val orange: Boolean)

/**
 * Kết quả nhận diện một khung hình.
 *
 * [talkIndicator] là chỗ khớp `talk_indicator` khi [talk]; [bubbles] sắp từ trên xuống;
 * [exclamation] là chỗ khớp chấm than; [blackRatio] là tỉ lệ điểm ảnh đen của [BlackScreen.ratio];
 * [pickups] là các dòng vật nhặt phát hiện được khi không hội thoại.
 */
data class Scene(
    val talk: Boolean,
    val talkIndicator: Box?,
    val bubbles: List<OptionBubble>,
    val exclamation: Box?,
    val blackRatio: Double,
    val pickups: List<Box> = emptyList(),
) {
    /** Có lựa chọn đang hiện: ít nhất một bong bóng hoặc một chấm than. */
    val hasOptions: Boolean get() = bubbles.isNotEmpty() || exclamation != null

    /** Màn đen chạm được để tua, theo [BlackScreen.isClickable]. */
    val isClickableBlack: Boolean get() = BlackScreen.isClickable(blackRatio)

    companion object {
        /** Khung không có gì: không hội thoại, không lựa chọn, không đen. */
        val EMPTY = Scene(false, null, emptyList(), null, 0.0)
    }
}
