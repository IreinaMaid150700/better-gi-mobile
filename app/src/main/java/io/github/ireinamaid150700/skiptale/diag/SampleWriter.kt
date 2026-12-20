package io.github.ireinamaid150700.skiptale.diag

import io.github.ireinamaid150700.skiptale.core.diag.SampleMeta
import io.github.ireinamaid150700.skiptale.core.diag.UidMask
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Lưu ảnh mẫu vào [dir] (thường là `File(filesDir, "samples")`): `<tên>.png` đã che UID
 * và `<tên>.meta.properties`. Tên là `yyyyMMdd-HHmmss-SSS` theo giờ máy lúc chụp.
 */
class SampleWriter(private val dir: File) {

    /** Ghi ảnh mẫu; không sửa [frameBgr], người gọi vẫn phải tự `release()` nó. Trả file `.png`. */
    fun write(frameBgr: Mat, meta: SampleMeta): File {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create $dir")
        val name = NAME_FORMAT.format(Instant.ofEpochMilli(meta.capturedAtMillis).atZone(ZoneId.systemDefault()))
        val png = File(dir, "$name.png")
        val metaFile = File(dir, "$name.meta.properties")
        val masked = frameBgr.clone()
        try {
            UidMask.apply(masked)
            if (!Imgcodecs.imwrite(png.absolutePath, masked)) throw IOException("imwrite failed: $png")
            metaFile.outputStream().use { meta.toProperties().store(it, null) }
        } finally {
            masked.release()
        }
        return png
    }

    /** Mọi file trong thư mục ảnh mẫu (`.png` và `.meta.properties`), sắp theo tên. */
    fun list(): List<File> = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()

    private companion object {
        val NAME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT)
    }
}
