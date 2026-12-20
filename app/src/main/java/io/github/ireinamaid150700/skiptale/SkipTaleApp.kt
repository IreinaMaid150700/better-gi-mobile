package io.github.ireinamaid150700.skiptale

import android.app.Application
import io.github.ireinamaid150700.skiptale.log.AppLog
import org.opencv.android.OpenCVLoader

class SkipTaleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        if (OpenCVLoader.initLocal()) AppLog.i("OpenCV ready") else AppLog.e("OpenCV load failed")

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, t ->
            try {
                AppLog.e("Crash", t)
            } finally {
                previous?.uncaughtException(thread, t)
            }
        }
    }
}
