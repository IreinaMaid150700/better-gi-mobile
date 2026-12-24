package io.github.ireinamaid150700.skiptale.core.music

import java.awt.image.BufferedImage
import java.io.InputStream
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/** Khung RGBA tổng hợp cho test phần đo 千音雅集: tô nền, vẽ chấm tròn, vạch ngang. */
class SyntheticFrame(val width: Int, val height: Int, padding: Int = 16) {
    val rowStride = width * 4 + padding
    val bytes = ByteArray(rowStride * height)

    fun set(x: Int, y: Int, r: Int, g: Int, b: Int) {
        if (x !in 0 until width || y !in 0 until height) return
        val i = y * rowStride + x * 4
        bytes[i] = r.toByte()
        bytes[i + 1] = g.toByte()
        bytes[i + 2] = b.toByte()
        bytes[i + 3] = 0xFF.toByte()
    }

    fun fill(r: Int, g: Int, b: Int) = apply {
        for (y in 0 until height) for (x in 0 until width) set(x, y, r, g, b)
    }

    fun disc(cx: Int, cy: Int, radius: Int, r: Int = 245, g: Int = 245, b: Int = 245) = apply {
        for (y in cy - radius..cy + radius) for (x in cx - radius..cx + radius) {
            val dx = x - cx
            val dy = y - cy
            if (dx * dx + dy * dy <= radius * radius) set(x, y, r, g, b)
        }
    }

    fun hline(y: Int, x0: Int, x1: Int, thickness: Int, r: Int, g: Int, b: Int) = apply {
        for (yy in y - thickness / 2..y + (thickness - 1) / 2) for (x in x0..x1) set(x, yy, r, g, b)
    }

    fun frame(timestampNanos: Long = 0L) = RgbaFrame(width, height, rowStride, ByteBuffer.wrap(bytes), timestampNanos)

    companion object {
        /** Đọc ảnh PNG (ví dụ phần cắt từ ảnh thật) thành khung RGBA. */
        fun fromPng(input: InputStream): SyntheticFrame {
            val image: BufferedImage = input.use { ImageIO.read(it) }
            val out = SyntheticFrame(image.width, image.height)
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val argb = image.getRGB(x, y)
                out.set(x, y, (argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)
            }
            return out
        }
    }
}

/** Tọa độ 6 làn đo trên ảnh màn chơi của chủ (2376x1080): x ≈ 564, 813, 1062, 1312, 1561, 1810; y ≈ 907. */
val OWNER_LANE_XS = listOf(564, 813, 1062, 1312, 1561, 1810)
const val OWNER_LINE_Y = 907

/**
 * Màn chơi lúc đếm ngược, dựng lại theo số đo trên ảnh của chủ: nền lửa cam, vạch trắng mờ dày 3 px nối các chấm,
 * 6 chấm trắng bán kính 20 px.
 */
fun countdownFrame(
    xs: List<Int> = OWNER_LANE_XS,
    ys: List<Int> = List(xs.size) { OWNER_LINE_Y },
    width: Int = 2376,
    height: Int = 1080,
    radius: Int = 20,
): SyntheticFrame {
    val f = SyntheticFrame(width, height).fill(207, 132, 103)
    if (xs.isNotEmpty()) f.hline(ys.average().roundToInt(), xs.first(), xs.last(), 3, 225, 200, 190)
    xs.forEachIndexed { i, x -> f.disc(x, ys[i], radius) }
    return f
}

/**
 * Dán phần cắt vùng combo thật `music/combo/<name>.png` (240x115, cắt từ khung 1080 của Lần A, xem `SOURCES.md` cùng thư mục)
 * vào đúng chỗ của [ComboReader.region], co theo cỡ khung (lấy điểm gần nhất). [name] = `null` thì tô vùng bằng màu nền, tức không có nhãn.
 */
fun SyntheticFrame.pasteCombo(name: String?): SyntheticFrame = apply {
    val box = ComboReader.region(width, height)
    if (name == null) {
        // Không nhãn: tô lại vùng combo bằng màu nền lửa của khung đếm ngược.
        for (y in box.y until box.bottom) for (x in box.x until box.right) set(x, y, 207, 132, 103)
        return@apply
    }
    val crop = SyntheticFrame.fromPng(SyntheticFrame::class.java.classLoader.getResourceAsStream("music/combo/$name.png")!!)
    val s = height / 1080.0
    for (y in box.y until box.bottom) for (x in box.x until box.right) {
        val sx = ((x - box.x) / s).toInt().coerceIn(0, crop.width - 1)
        val sy = ((y - box.y) / s).toInt().coerceIn(0, crop.height - 1)
        val i = sy * crop.rowStride + sx * 4
        set(x, y, crop.bytes[i].toInt() and 255, crop.bytes[i + 1].toInt() and 255, crop.bytes[i + 2].toInt() and 255)
    }
}
