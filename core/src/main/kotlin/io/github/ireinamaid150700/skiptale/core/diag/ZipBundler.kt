package io.github.ireinamaid150700.skiptale.core.diag

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Đóng nhiều file thành một file zip (dùng cho nút "Xuất log"). */
object ZipBundler {

    /**
     * Ghi [entries] vào [out]: mỗi cặp là (file nguồn, tên trong zip). File không tồn tại thì bỏ qua.
     * Tạo thư mục cha của [out] nếu chưa có, ghi đè [out] nếu đã có. Trả số entry đã ghi.
     */
    fun bundle(entries: List<Pair<File, String>>, out: File): Int {
        val parent = out.absoluteFile.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) throw IOException("cannot create $parent")
        var written = 0
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            for ((file, name) in entries) {
                if (!file.isFile) continue
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                written++
            }
        }
        return written
    }
}
