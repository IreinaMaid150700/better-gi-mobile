package io.github.ireinamaid150700.skiptale.core.log

import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Ghi log ra [file], mỗi dòng `yyyy-MM-dd HH:mm:ss.SSS <level>/<tag>: <message>`.
 * Khi dòng mới làm file vượt [maxBytes], file hiện tại thành `<file>.1` (chỉ giữ một bản cũ).
 */
class RotatingFileLog(
    private val file: File,
    private val maxBytes: Long,
    private val clock: () -> Long = System::currentTimeMillis,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    private val backup = File(file.path + ".1")
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(zone)

    @Synchronized
    fun write(level: Char, tag: String, message: String) {
        val time = formatter.format(Instant.ofEpochMilli(clock()))
        val bytes = "$time $level/$tag: $message\n".toByteArray(Charsets.UTF_8)
        file.parentFile?.mkdirs()
        val length = file.length()
        if (length > 0 && length + bytes.size > maxBytes) {
            backup.delete()
            file.renameTo(backup)
        }
        FileOutputStream(file, true).use { it.write(bytes) }
    }

    /** File cũ trước, file hiện tại sau; chỉ gồm file đang tồn tại. */
    fun files(): List<File> = listOf(backup, file).filter { it.exists() }
}
