package io.github.ireinamaid150700.skiptale.core.music

import java.nio.ByteBuffer

/**
 * Một khung RGBA_8888 đọc thẳng từ `ImageReader`, không chép và không đổi sang định dạng của OpenCV.
 * Mỗi điểm ảnh 4 byte R, G, B, A; hàng `y` bắt đầu ở byte `y * rowStride` của [pixels] (tính từ vị trí 0, đọc tuyệt đối,
 * không đổi `position`). [rowStride] có thể lớn hơn `width * 4` vì có đệm cuối hàng.
 *
 * Chỉ dùng trong lúc ảnh gốc còn mở: phần Android đóng ảnh ngay sau khi xử lý xong khung.
 *
 * @property timestampNanos mốc thời gian của khung (đồng hồ đơn điệu của hệ thống, ns).
 */
class RgbaFrame(
    val width: Int,
    val height: Int,
    val rowStride: Int,
    val pixels: ByteBuffer,
    val timestampNanos: Long,
) {
    init {
        require(width > 0 && height > 0) { "frame ${width}x$height" }
        require(rowStride >= width * 4) { "rowStride $rowStride < ${width * 4}" }
        require(pixels.capacity() >= (height - 1) * rowStride + width * 4) { "buffer too small for ${width}x$height" }
    }

    fun r(x: Int, y: Int): Int = pixels.get(y * rowStride + x * 4).toInt() and 0xFF

    fun g(x: Int, y: Int): Int = pixels.get(y * rowStride + x * 4 + 1).toInt() and 0xFF

    fun b(x: Int, y: Int): Int = pixels.get(y * rowStride + x * 4 + 2).toInt() and 0xFF
}
