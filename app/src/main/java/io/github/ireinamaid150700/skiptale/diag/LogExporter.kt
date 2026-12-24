package io.github.ireinamaid150700.skiptale.diag

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.BuildConfig
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.diag.UidMask
import io.github.ireinamaid150700.skiptale.core.diag.ZipBundler
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.music.MeasureFiles
import io.github.ireinamaid150700.skiptale.music.PlayFiles
import io.github.ireinamaid150700.skiptale.touchtest.TouchTestLog
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Properties

/**
 * Đóng log, ảnh mẫu, log của lần Thử chạm gần nhất, mọi file của các lần Tự chơi thử 千音雅集 còn giữ (`music-play/`,
 * kèm mục lục `music-play/index.properties`), file của các lần Đo còn giữ (`music-measure/`, chọn theo
 * [MeasureFiles.exportPlan], kèm mục lục `music-measure/index.properties`), khung hình (đã che UID) và thông tin máy thành
 * `cacheDir/export/skiptale-<yyyyMMdd-HHmmss>.zip`, rồi chia sẻ qua FileProvider. Gói luôn dưới 150 MB: file được chọn
 * theo [ExportPlanner], những gì bị bỏ ghi trong `export.properties` của gói.
 */
object LogExporter {

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    /**
     * Tạo file zip và trả về nó. Chạy trên luồng nền (đọc ghi file).
     * [frames] là khung BGR; mỗi khung được clone rồi che UID trước khi ghi, khung gốc không bị sửa
     * hay `release()`. Ném [IOException] khi không ghi được file.
     */
    @Synchronized
    fun export(context: Context, frames: List<Mat> = emptyList()): File {
        val exportDir = File(context.cacheDir, "export")
        val tmpDir = File(exportDir, "tmp")
        tmpDir.deleteRecursively()
        if (!tmpDir.mkdirs()) throw IOException("cannot create $tmpDir")
        try {
            val device = File(tmpDir, "device.properties")
            device.outputStream().use { deviceProperties().store(it, null) }
            // Thứ tự ưu tiên khi vượt trần, cao tới thấp: log của app (file hiện tại trước), log Thử chạm, khung hình, ảnh mẫu.
            val optional = mutableListOf<Pair<File, String>>()
            AppLog.files().asReversed().forEach { optional += it to "logs/${it.name}" }
            TouchTestLog.files(context).forEach { optional += it to "touch-test/${it.name}" }
            frames.forEachIndexed { i, frame ->
                val png = File(tmpDir, "frame-$i.png")
                writeMasked(frame, png)
                optional += png to "frames/${png.name}"
            }
            SampleWriter(File(context.filesDir, "samples")).list()
                .filter { it.name.endsWith(".png") || it.name.endsWith(".meta.properties") }
                .forEach { optional += it to "samples/${it.name}" }
            val plan = ExportPlanner.plan(
                listOf(device to "device.properties"), optional, MeasureFiles.root(context), PlayFiles.root(context), tmpDir,
            )
            if (plan.dropped.isNotEmpty()) {
                AppLog.w("log export over limit, dropped ${plan.dropped.size}: ${plan.dropped.joinToString { it.first }}")
            }

            val zip = File(exportDir, "skiptale-${STAMP.format(LocalDateTime.now())}.zip")
            val count = ZipBundler.bundle(plan.entries, zip)
            AppLog.i("log exported ${zip.name} entries=$count")
            return zip
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    /** Intent mở menu chia sẻ cho [zip] (file phải nằm trong `cacheDir/export`). */
    fun shareIntent(context: Context, zip: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", zip)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, context.getString(R.string.export_logs))
    }

    /** Ghi [frameBgr] ra [png] sau khi che UID trên bản clone; không sửa [frameBgr]. */
    private fun writeMasked(frameBgr: Mat, png: File) {
        val masked = frameBgr.clone()
        try {
            UidMask.apply(masked)
            if (!Imgcodecs.imwrite(png.absolutePath, masked)) throw IOException("imwrite failed: $png")
        } finally {
            masked.release()
        }
    }

    private fun deviceProperties() = Properties().apply {
        setProperty("device.manufacturer", Build.MANUFACTURER)
        setProperty("device.model", Build.MODEL)
        setProperty("android.sdk", Build.VERSION.SDK_INT.toString())
        setProperty("android.release", Build.VERSION.RELEASE)
        setProperty("app.versionName", BuildConfig.VERSION_NAME)
        setProperty("app.versionCode", BuildConfig.VERSION_CODE.toString())
        setProperty("foreground.package", AppState.foregroundPackage.value.orEmpty())
    }
}
