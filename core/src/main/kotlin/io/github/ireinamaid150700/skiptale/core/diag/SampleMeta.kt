package io.github.ireinamaid150700.skiptale.core.diag

import java.util.Properties

/**
 * Thông tin đi kèm mỗi ảnh mẫu, lưu thành `<tên>.meta.properties` cạnh `<tên>.png`.
 * Tên khóa là định dạng của corpus: không đổi tên khóa đã phát hành.
 */
data class SampleMeta(
    val appVersion: String,
    val deviceModel: String,
    val sdkInt: Int,
    val screenWidth: Int,
    val screenHeight: Int,
    val densityDpi: Int,
    val frameWidth: Int,
    val frameHeight: Int,
    val cutoutLeft: Int,
    val cutoutTop: Int,
    val cutoutRight: Int,
    val cutoutBottom: Int,
    val foregroundPackage: String,
    val capturedAtMillis: Long,
) {
    fun toProperties(): Properties = Properties().apply {
        setProperty(APP_VERSION, appVersion)
        setProperty(DEVICE_MODEL, deviceModel)
        setProperty(DEVICE_SDK, sdkInt.toString())
        setProperty(SCREEN_WIDTH, screenWidth.toString())
        setProperty(SCREEN_HEIGHT, screenHeight.toString())
        setProperty(SCREEN_DENSITY_DPI, densityDpi.toString())
        setProperty(FRAME_WIDTH, frameWidth.toString())
        setProperty(FRAME_HEIGHT, frameHeight.toString())
        setProperty(CUTOUT_LEFT, cutoutLeft.toString())
        setProperty(CUTOUT_TOP, cutoutTop.toString())
        setProperty(CUTOUT_RIGHT, cutoutRight.toString())
        setProperty(CUTOUT_BOTTOM, cutoutBottom.toString())
        setProperty(FOREGROUND_PACKAGE, foregroundPackage)
        setProperty(CAPTURED_AT, capturedAtMillis.toString())
    }

    companion object {
        const val APP_VERSION = "app.version"
        const val DEVICE_MODEL = "device.model"
        const val DEVICE_SDK = "device.sdk"
        const val SCREEN_WIDTH = "screen.width"
        const val SCREEN_HEIGHT = "screen.height"
        const val SCREEN_DENSITY_DPI = "screen.densityDpi"
        const val FRAME_WIDTH = "frame.width"
        const val FRAME_HEIGHT = "frame.height"
        const val CUTOUT_LEFT = "cutout.left"
        const val CUTOUT_TOP = "cutout.top"
        const val CUTOUT_RIGHT = "cutout.right"
        const val CUTOUT_BOTTOM = "cutout.bottom"
        const val FOREGROUND_PACKAGE = "foreground.package"
        const val CAPTURED_AT = "captured.at"

        /** Ném [IllegalStateException] nếu thiếu khóa, [NumberFormatException] nếu số sai định dạng. */
        fun fromProperties(p: Properties): SampleMeta {
            fun str(key: String): String = p.getProperty(key) ?: throw IllegalStateException("missing $key")
            fun int(key: String): Int = str(key).trim().toInt()
            return SampleMeta(
                appVersion = str(APP_VERSION),
                deviceModel = str(DEVICE_MODEL),
                sdkInt = int(DEVICE_SDK),
                screenWidth = int(SCREEN_WIDTH),
                screenHeight = int(SCREEN_HEIGHT),
                densityDpi = int(SCREEN_DENSITY_DPI),
                frameWidth = int(FRAME_WIDTH),
                frameHeight = int(FRAME_HEIGHT),
                cutoutLeft = int(CUTOUT_LEFT),
                cutoutTop = int(CUTOUT_TOP),
                cutoutRight = int(CUTOUT_RIGHT),
                cutoutBottom = int(CUTOUT_BOTTOM),
                foregroundPackage = str(FOREGROUND_PACKAGE),
                capturedAtMillis = str(CAPTURED_AT).trim().toLong(),
            )
        }
    }
}
