package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.view.Display

/**
 * [DeviceReadings] đọc từ hệ thống: tần số quét qua `DisplayManager`, nhiệt độ qua intent dính `ACTION_BATTERY_CHANGED`
 * (đơn vị 0,1 độ C). Mọi lỗi được bắt lại và trả `null`; không cần thêm quyền.
 */
class AndroidDeviceReadings(context: Context) : DeviceReadings {
    private val appContext: Context = context.applicationContext ?: context

    override fun refreshRateHz(): Float? = try {
        val manager = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        manager?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
    } catch (_: Exception) {
        null
    }

    override fun temperatureC(): Float? = try {
        val battery = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        if (tenths == null || tenths == Int.MIN_VALUE) null else tenths / 10f
    } catch (_: Exception) {
        null
    }
}
