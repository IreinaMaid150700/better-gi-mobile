package io.github.ireinamaid150700.skiptale.runtime

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Đọc chữ trên dòng vật nhặt bằng ML Kit OCR offline để kiểm tra danh sách loại trừ.
 */
object PickupTextRecognizer {
    private const val OCR_TIMEOUT_MS = 80L

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /** Đọc chữ trong vùng tên vật phẩm của [box] trên [frameBgr]; trả chuỗi rỗng nếu lỗi hoặc quá giờ. */
    fun read(frameBgr: Mat, box: Box): String {
        val w = frameBgr.cols()
        val h = frameBgr.rows()
        if (w <= 0 || h <= 0) return ""
        val x0 = (w * 0.615).roundToInt().coerceIn(0, w - 1)
        val x1 = (w * 0.80).roundToInt().coerceIn(x0 + 1, w)
        val y0 = box.y.coerceIn(0, h - 1)
        val y1 = (box.y + box.h).coerceIn(y0 + 1, h)
        if (x1 - x0 < 16 || y1 - y0 < 12) return ""

        val sub = frameBgr.submat(y0, y1, x0, x1)
        val rgba = Mat()
        var bmp: Bitmap? = null
        return try {
            Imgproc.cvtColor(sub, rgba, Imgproc.COLOR_BGR2RGBA)
            bmp = Bitmap.createBitmap(rgba.cols(), rgba.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(rgba, bmp)
            val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), OCR_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            result.text.trim()
        } catch (_: Throwable) {
            ""
        } finally {
            bmp?.recycle()
            rgba.release()
            sub.release()
        }
    }
}
