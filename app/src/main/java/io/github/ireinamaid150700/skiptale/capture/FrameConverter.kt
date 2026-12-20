package io.github.ireinamaid150700.skiptale.capture

import android.media.Image
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/** Chuyển ảnh RGBA_8888 của `ImageReader` sang `Mat` BGR của OpenCV. */
object FrameConverter {

    /**
     * Plane 0 có `pixelStride = 4`, nhưng `rowStride` có thể lớn hơn `width * 4` (có đệm cuối dòng).
     * Mat trả về có đúng kích thước `width × height`, người gọi phải `release()`.
     */
    fun toBgr(image: Image): Mat {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride

        // Dòng cuối có thể không có phần đệm, nên buffer có thể ngắn hơn height * rowStride.
        val bytes = ByteArray(height * rowStride)
        buffer.get(bytes, 0, minOf(buffer.remaining(), bytes.size))

        val padded = Mat(height, rowStride / 4, CvType.CV_8UC4)
        try {
            padded.put(0, 0, bytes)
            val roi = padded.submat(0, height, 0, width)
            try {
                val bgr = Mat()
                Imgproc.cvtColor(roi, bgr, Imgproc.COLOR_RGBA2BGR)
                return bgr
            } finally {
                roi.release()
            }
        } finally {
            padded.release()
        }
    }
}
