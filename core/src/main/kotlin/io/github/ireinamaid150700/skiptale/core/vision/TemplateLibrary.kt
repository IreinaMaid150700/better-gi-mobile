package io.github.ireinamaid150700.skiptale.core.vision

import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.imgcodecs.Imgcodecs

/**
 * Nạp ảnh mẫu thành Mat xám một kênh, mỗi tên chỉ giải mã một lần.
 * Mat trả về dùng chung qua cache: người gọi không được sửa hay giải phóng nó.
 */
class TemplateLibrary(private val loader: (String) -> ByteArray = ::loadClasspathResource) {
    private val cache = HashMap<String, Mat>()

    /** Ảnh mẫu [name]; ném [IllegalStateException] khi thiếu hoặc không giải mã được. */
    @Synchronized
    fun gray(name: String): Mat = cache.getOrPut(name) { decode(name, loader(name)) }

    /** Như [gray], nhưng trả `null` khi loader báo thiếu ảnh mẫu. */
    @Synchronized
    fun grayOrNull(name: String): Mat? {
        cache[name]?.let { return it }
        val bytes = try {
            loader(name)
        } catch (e: IllegalStateException) {
            return null
        }
        return decode(name, bytes).also { cache[name] = it }
    }

    private fun decode(name: String, bytes: ByteArray): Mat {
        check(bytes.isNotEmpty()) { "Template not decodable: $name" }
        val buf = MatOfByte(*bytes)
        try {
            val m = Imgcodecs.imdecode(buf, Imgcodecs.IMREAD_GRAYSCALE)
            check(!m.empty()) { "Template not decodable: $name" }
            return m
        } finally {
            buf.release()
        }
    }

    companion object {
        /** Đọc [path] từ classpath (resources của core); ném [IllegalStateException] khi không có. */
        fun loadClasspathResource(path: String): ByteArray =
            TemplateLibrary::class.java.classLoader.getResourceAsStream(path)?.use { it.readBytes() }
                ?: throw IllegalStateException("Template not found: $path")
    }
}

/** Tên ảnh mẫu trong resources của core. */
object Templates {
    const val TALK_INDICATOR = "templates/talk_indicator.png"
    const val OPTION_BUBBLE = "templates/option_bubble.png"
    const val OPTION_EXCLAMATION = "templates/option_exclamation.png"
    const val OPTION_GEAR = "templates/option_gear.png"
}
