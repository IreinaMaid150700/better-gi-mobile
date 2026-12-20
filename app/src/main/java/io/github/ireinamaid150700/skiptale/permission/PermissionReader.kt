package io.github.ireinamaid150700.skiptale.permission

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.home.NotificationState
import io.github.ireinamaid150700.skiptale.core.home.isServiceListed
import io.github.ireinamaid150700.skiptale.core.home.notificationState

/** Trợ năng đang bật trong máy mà quá thời gian này dịch vụ chưa kết nối thì coi là không phản hồi. */
const val ACCESSIBILITY_GRACE_MS = 3_000L

/** Đọc quyền từ máy, và nhớ đã từng hỏi quyền thông báo hay chưa. */
class PermissionReader(private val context: Context) {

    private val prefs get() = context.getSharedPreferences("ui_state", Context.MODE_PRIVATE)

    /** Công tắc trong cài đặt của máy; dịch vụ có thể chưa chạy. */
    fun accessibilityEnabledInSettings(): Boolean = isServiceListed(
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
        context.packageName,
        SkipTaleAccessibilityService::class.java.name,
    )

    fun notificationState(activity: Activity): NotificationState = notificationState(
        sdkInt = Build.VERSION.SDK_INT,
        enabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        rationale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS),
        asked = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false),
    )

    fun markNotificationsAsked() = prefs.edit { putBoolean(KEY_NOTIFICATIONS_ASKED, true) }

    fun notificationSettingsIntent(): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    private companion object {
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
    }
}
