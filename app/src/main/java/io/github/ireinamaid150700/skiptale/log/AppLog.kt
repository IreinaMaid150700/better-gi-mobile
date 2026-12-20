package io.github.ireinamaid150700.skiptale.log

import android.content.Context
import android.util.Log
import io.github.ireinamaid150700.skiptale.core.log.RotatingFileLog
import java.io.File

/** Ghi log ra logcat (tag [TAG]) và ra file `files/logs/skiptale.log`. */
object AppLog {
    const val TAG = "SkipTale"

    @Volatile
    private var file: RotatingFileLog? = null

    fun init(context: Context) {
        file = RotatingFileLog(File(context.filesDir, "logs/skiptale.log"), 1_000_000)
    }

    fun i(msg: String) {
        Log.i(TAG, msg)
        file?.write('I', TAG, msg)
    }

    fun w(msg: String) {
        Log.w(TAG, msg)
        file?.write('W', TAG, msg)
    }

    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, msg, t)
        file?.write('E', TAG, if (t == null) msg else "$msg\n${t.stackTraceToString()}")
    }

    fun files(): List<File> = file?.files().orEmpty()
}
