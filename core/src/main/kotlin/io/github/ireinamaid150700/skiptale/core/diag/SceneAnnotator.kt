package io.github.ireinamaid150700.skiptale.core.diag

import io.github.ireinamaid150700.skiptale.core.engine.Tap
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.vision.Scene
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/**
 * Vẽ kết quả nhận diện lên bản sao của khung hình, để đóng vào file chẩn đoán.
 * Ảnh vẽ xong chưa che UID: phải qua [UidMask] trước khi rời khỏi điện thoại.
 */
object SceneAnnotator {
    private val TALK_BGR = Scalar(0.0, 255.0, 0.0)
    private val BUBBLE_BGR = Scalar(255.0, 0.0, 0.0)
    private val ORANGE_BGR = Scalar(0.0, 165.0, 255.0)
    private val EXCLAMATION_BGR = Scalar(0.0, 0.0, 255.0)
    private val PICKUP_BGR = Scalar(0.0, 255.0, 255.0)
    private val TAP_BGR = Scalar(255.0, 0.0, 255.0)
    private const val TAP_RADIUS = 12
    private const val THICKNESS = 3

    /**
     * Trả về Mat mới: bản sao [frameBgr] có khung talk, bong bóng, chấm than và điểm [tap] (vẽ sau cùng).
     * Không thay đổi hay giải phóng [frameBgr]; người gọi giải phóng Mat trả về.
     */
    fun annotate(frameBgr: Mat, scene: Scene, tap: Tap?): Mat {
        val out = frameBgr.clone()
        scene.talkIndicator?.let { outline(out, it, TALK_BGR) }
        scene.bubbles.forEach { outline(out, it.box, if (it.orange) ORANGE_BGR else BUBBLE_BGR) }
        scene.exclamation?.let { outline(out, it, EXCLAMATION_BGR) }
        scene.pickups.forEach { outline(out, it, PICKUP_BGR) }
        tap?.let { Imgproc.circle(out, Point(it.point.x.toDouble(), it.point.y.toDouble()), TAP_RADIUS, TAP_BGR, -1) }
        return out
    }

    private fun outline(img: Mat, box: Box, color: Scalar) {
        Imgproc.rectangle(img, Rect(box.x, box.y, box.w, box.h), color, THICKNESS)
    }
}
