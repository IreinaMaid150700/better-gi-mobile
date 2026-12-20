package io.github.ireinamaid150700.skiptale.capture

import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowMetrics
import androidx.annotation.RequiresApi

/** Kích thước thật, tai thỏ và mật độ điểm ảnh của màn hình chính (display mặc định). */
object ScreenMetrics {

    /** Kích thước thật (gồm cả vùng tai thỏ và thanh hệ thống) theo hướng xoay hiện tại: (rộng, cao). */
    fun realSize(context: Context): Pair<Int, Int> {
        val display = defaultDisplay(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = maximumWindowMetrics(context, display).bounds
            return bounds.width() to bounds.height()
        }
        val size = Point()
        @Suppress("DEPRECATION")
        display.getRealSize(size)
        return size.x to size.y
    }

    /** Vùng tai thỏ theo thứ tự `[left, top, right, bottom]`; máy dưới API 30 trả toàn 0. */
    fun cutoutInsets(context: Context): IntArray {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return IntArray(4)
        val insets = maximumWindowMetrics(context, defaultDisplay(context))
            .windowInsets.getInsets(WindowInsets.Type.displayCutout())
        return intArrayOf(insets.left, insets.top, insets.right, insets.bottom)
    }

    fun densityDpi(context: Context): Int = context.resources.displayMetrics.densityDpi

    private fun defaultDisplay(context: Context): Display =
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    @RequiresApi(Build.VERSION_CODES.R)
    private fun maximumWindowMetrics(context: Context, display: Display): WindowMetrics =
        context.createDisplayContext(display)
            .getSystemService(WindowManager::class.java)
            .maximumWindowMetrics
}
