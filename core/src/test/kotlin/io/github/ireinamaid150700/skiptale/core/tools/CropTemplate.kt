package io.github.ireinamaid150700.skiptale.core.tools

import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.diag.UidMask
import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/** Thư mục ảnh mẫu, tính từ gốc repo (task Gradle đặt workingDir là gốc repo). */
private const val TEMPLATE_DIR = "core/src/main/resources/templates"

/**
 * Cắt một ảnh mẫu xám từ ảnh corpus.
 *
 * `args[0]`: đường dẫn ảnh corpus; `args[1]`: `x,y,w,h`; `args[2]`: tên file đầu ra.
 * Ghi `core/src/main/resources/templates/<out>` dạng PNG xám và thêm dòng `<out> ← <sample> @ x,y,w,h`
 * vào `SOURCES.md` cùng thư mục. Ảnh được che UID trước khi cắt; vùng cắt chạm vùng UID thì từ chối.
 */
fun main(args: Array<String>) {
    require(args.size == 3) { "usage: <sample.png> <x,y,w,h> <out.png>" }
    val (sample, rectText, out) = args
    val parts = rectText.split(',').map { it.trim().toInt() }
    require(parts.size == 4) { "rect must be x,y,w,h, was $rectText" }
    val rect = Box(parts[0], parts[1], parts[2], parts[3])

    OpenCvTestSupport.ensureLoaded()
    val bgr = Imgcodecs.imread(File(sample).absolutePath, Imgcodecs.IMREAD_COLOR)
    check(!bgr.empty()) { "cannot read $sample" }
    val gray = Mat()
    try {
        val w = bgr.cols()
        val h = bgr.rows()
        require(!rect.isEmpty && rect.clipTo(w, h) == rect) { "rect $rect outside ${w}x$h" }
        val uid = UidMask.region(w, h)
        require(!overlaps(rect, uid)) { "rect $rect touches UID region $uid" }

        UidMask.apply(bgr)
        Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
        val crop = gray.submat(Rect(rect.x, rect.y, rect.w, rect.h))
        val dir = File(TEMPLATE_DIR).apply { mkdirs() }
        val target = File(dir, out)
        try {
            check(Imgcodecs.imwrite(target.path, crop)) { "cannot write $target" }
        } finally {
            crop.release()
        }
        File(dir, "SOURCES.md").appendText("$out ← $sample @ ${rect.x},${rect.y},${rect.w},${rect.h}\n")
        println("wrote $target (${rect.w}x${rect.h}) from $sample, UID region $uid")
    } finally {
        gray.release()
        bgr.release()
    }
}

private fun overlaps(a: Box, b: Box): Boolean = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom
