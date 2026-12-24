package io.github.ireinamaid150700.skiptale.capture

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Surface
import androidx.annotation.MainThread
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.BuildConfig
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.diag.SampleMeta
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.core.geometry.CaptureGeometry
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.home.afterServiceDestroyed
import io.github.ireinamaid150700.skiptale.diag.SampleWriter
import io.github.ireinamaid150700.skiptale.input.AccessibilityTouchInput
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.music.MusicMeasure
import io.github.ireinamaid150700.skiptale.music.MusicPlay
import io.github.ireinamaid150700.skiptale.runtime.AutoSkipRunner
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.Locale

/**
 * Foreground service giữ phiên MediaProjection. Màn hình được phản chiếu vào một VirtualDisplay
 * cao [CaptureGeometry.REFERENCE_HEIGHT], rộng [CaptureGeometry.frameWidth]; [grabFrame] lấy khung mới nhất.
 */
class ScreenCaptureService : Service() {

    /** Task 5 và Task 16 chạy coroutine của mình trong scope này; bị hủy ở [onDestroy]. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Khóa của [reader]: [grabFrame] chạy ở luồng nền, còn [onDestroy] đóng reader ở main thread.
     * Đóng reader giữa lúc đang đọc ảnh sẽ làm ảnh mất hiệu lực, nên hai việc này không được chồng nhau.
     */
    private val frameLock = Any()
    private var reader: ImageReader? = null

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var runnerJob: Job? = null

    private val sampleWriter by lazy { SampleWriter(File(filesDir, "samples")) }

    private val projectionCallback = object : MediaProjection.Callback() {
        // Hệ thống dừng chia sẻ màn hình (chip trên thanh trạng thái, khóa máy...): dừng luôn service.
        override fun onStop() = onSystemStop()
    }

    /** Android dừng chia sẻ, không phải do app: ghi lý do trước khi dừng service. */
    internal fun onSystemStop() {
        AppState.setCaptureState(CaptureState.STOPPED_BY_SYSTEM)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Phải lên foreground (loại mediaProjection) trước khi lấy MediaProjection.
        startForegroundWithNotification()
        if (projection != null) {
            AppLog.w("capture already running")
            AppState.setCaptureState(CaptureState.RUNNING)
            return START_NOT_STICKY
        }
        try {
            startCapture(intent)
        } catch (e: RuntimeException) {
            AppLog.e("capture start failed", e)
            AppState.setCaptureState(CaptureState.START_FAILED)
            stopSelf()
        }
        // Mã thông báo MediaProjection chỉ dùng được một lần: không để hệ thống tự khởi động lại.
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.capture_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(getString(R.string.capture_notification_title))
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.stop_capture), stopIntent)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
    }

    private fun startCapture(intent: Intent?) {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data = requireNotNull(
            intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_RESULT_DATA, Intent::class.java) },
        ) { "missing $EXTRA_RESULT_DATA" }

        val mp = getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode, data)
            ?: error("getMediaProjection returned null")
        projection = mp
        // Phải đăng ký callback trước khi tạo VirtualDisplay (API 34+ ném lỗi nếu ngược lại).
        mp.registerCallback(projectionCallback, mainHandler)

        val (rawWidth, rawHeight) = ScreenMetrics.realSize(this)
        val geometry = CaptureGeometry(rawWidth, rawHeight)
        AppState.geometry = geometry

        val frameWidth = geometry.frameWidth
        val frameHeight = CaptureGeometry.REFERENCE_HEIGHT
        val imageReader = ImageReader.newInstance(frameWidth, frameHeight, PixelFormat.RGBA_8888, 2)
        synchronized(frameLock) { reader = imageReader }
        virtualDisplay = mp.createVirtualDisplay(
            "skiptale",
            frameWidth,
            frameHeight,
            ScreenMetrics.densityDpi(this),
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            mainHandler,
        )

        instance = this
        AppState.setCaptureState(CaptureState.RUNNING)
        AppLog.i(
            "capture started frame=${frameWidth}x$frameHeight " +
                "screen=${geometry.screenWidth}x${geometry.screenHeight}",
        )

        runnerJob = scope.launch {
            logFirstFrames()
            // Trong scope.launch, this là CoroutineScope: phải ghi rõ this@ScreenCaptureService.
            AutoSkipRunner(
                ::grabFrame,
                AccessibilityTouchInput(),
                { SettingsRepository.get(this@ScreenCaptureService).settings.value },
                { SettingsRepository.get(this@ScreenCaptureService).mode.value },
            ).run()
        }

        scope.launch {
            AppState.sampleRequests.collect { saveSample(geometry) }
        }
    }

    /**
     * Chụp một ảnh mẫu (đã che UID) kèm thông tin máy vào `files/samples`, rồi báo qua [AppState.sampleResults].
     * Lỗi chỉ được log và báo `false`: một ảnh mẫu hỏng không được làm dừng service.
     */
    internal fun saveSample(geometry: CaptureGeometry) {
        AppState.sampleResults.tryEmit(writeSample(geometry))
    }

    private fun writeSample(geometry: CaptureGeometry): Boolean {
        var frame: Mat? = null
        try {
            frame = grabFrame()
            if (frame == null) {
                AppLog.w("sample skipped: no frame")
                return false
            }
            val cutout = ScreenMetrics.cutoutInsets(this)
            val meta = SampleMeta(
                appVersion = BuildConfig.VERSION_NAME,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                sdkInt = Build.VERSION.SDK_INT,
                screenWidth = geometry.screenWidth,
                screenHeight = geometry.screenHeight,
                densityDpi = ScreenMetrics.densityDpi(this),
                frameWidth = geometry.frameWidth,
                frameHeight = geometry.frameHeight,
                cutoutLeft = cutout[0],
                cutoutTop = cutout[1],
                cutoutRight = cutout[2],
                cutoutBottom = cutout[3],
                foregroundPackage = AppState.foregroundPackage.value ?: "",
                capturedAtMillis = System.currentTimeMillis(),
            )
            val file = sampleWriter.write(frame, meta)
            AppLog.i("sample saved ${file.name}")
            return true
        } catch (e: Exception) {
            AppLog.e("sample failed", e)
            return false
        } finally {
            frame?.release()
        }
    }

    /**
     * Log độ sáng của [PROBE_FRAME_COUNT] khung đầu (luma ≈ 0 nghĩa là game chặn chụp), rồi mới chạy runner.
     * Màn hình đứng yên thì không có khung mới: bỏ cuộc sau [PROBE_MAX_ATTEMPTS] lần thử để runner vẫn chạy.
     * Lỗi ở đây chỉ được log, không làm dừng service.
     */
    private suspend fun logFirstFrames() {
        try {
            var logged = 0
            var attempts = 0
            while (logged < PROBE_FRAME_COUNT && attempts < PROBE_MAX_ATTEMPTS) {
                attempts++
                grabFrame()?.let { frame ->
                    if (frame.empty()) {
                        frame.release()
                    } else {
                        logged++
                        val luma = meanLuma(frame)
                        AppLog.i("frame#$logged luma=${String.format(Locale.ROOT, "%.1f", luma)}")
                    }
                }
                delay(PROBE_INTERVAL_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { AppLog.e("luma probe failed", e) }
        }
    }

    /** Độ sáng trung bình của ảnh xám; giải phóng luôn [frame]. */
    private fun meanLuma(frame: Mat): Double {
        val gray = Mat()
        try {
            Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY)
            return Core.mean(gray).`val`[0]
        } finally {
            gray.release()
            frame.release()
        }
    }

    /**
     * Khung mới nhất dạng BGR, kích thước `frameWidth × 1080`; người gọi phải `release()`.
     * Trả `null` nếu chưa có ảnh mới hoặc service đã dừng.
     */
    fun grabFrame(): Mat? = synchronized(frameLock) {
        // Màn ảo đang vẽ cho công cụ Đo: bộ nhận của AutoSkip chỉ còn khung cũ, không trả khung nào (ảnh mẫu báo lỗi).
        if (framesRedirected) null else reader?.acquireLatestImage()?.use { FrameConverter.toBgr(it) }
    }

    @Volatile
    private var framesRedirected = false

    /** Cỡ khung của màn ảo ([CaptureGeometry.frameWidth] × 1080); `null` khi chưa chụp. */
    val frameSize: Pair<Int, Int>?
        get() = AppState.geometry?.let { it.frameWidth to it.frameHeight }

    /**
     * Cho màn ảo vẽ vào [surface] thay cho bộ nhận khung của AutoSkip (công cụ Đo 千音雅集), hoặc trả về bộ của AutoSkip
     * khi [surface] = `null`. Trả `false` khi chưa chụp.
     *
     * Dùng lại màn ảo sẵn có thay vì tạo màn ảo thứ hai, vì từ Android 14 mỗi MediaProjection chỉ được tạo màn ảo một
     * lần. Trong lúc chuyển, bộ nhận khung của AutoSkip không nhận khung mới, nhưng khi đó AutoSkip đã bị tắt
     * (xem [io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool]). [surface] phải cùng cỡ [frameSize].
     */
    @MainThread
    fun redirectFrames(surface: Surface?): Boolean {
        val display = virtualDisplay ?: return false
        val target = surface ?: synchronized(frameLock) { reader?.surface } ?: return false
        display.surface = target
        framesRedirected = surface != null
        return true
    }

    override fun onDestroy() {
        // Công cụ Đo và lần tự chơi đóng bộ nhận khung của chúng trước, khi màn ảo còn đó và bộ của AutoSkip chưa đóng.
        MusicMeasure.onCaptureStopping()
        MusicPlay.onCaptureStopping()
        scope.cancel()
        // cancel() không dừng một tick đang chạy dở: chờ nó xong (tối đa RUNNER_STOP_TIMEOUT_MS) để không có
        // lần chạm, khung hay trạng thái nào được ghi sau khi service đã dọn trạng thái bên dưới.
        runnerJob?.let { job -> runBlocking { withTimeoutOrNull(RUNNER_STOP_TIMEOUT_MS) { job.join() } } }
        runnerJob = null
        virtualDisplay?.release()
        virtualDisplay = null
        synchronized(frameLock) {
            reader?.close()
            reader = null
        }
        projection?.let {
            it.unregisterCallback(projectionCallback)
            it.stop()
        }
        projection = null
        instance = null
        AppState.setCaptureState(AppState.captureState.value.afterServiceDestroyed())
        AppState.geometry = null
        AppState.status.value = RunnerStatus.NEED_CAPTURE
        AppState.frameRing.clear()
        AppLog.i("capture stopped")
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        const val ACTION_STOP = "io.github.ireinamaid150700.skiptale.STOP_CAPTURE"
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "capture"

        /** Quá thời gian này từ lúc người dùng đồng ý mà service chưa chụp thì coi là khởi động lỗi. */
        const val START_TIMEOUT_MS = 10_000L

        private const val PROBE_INTERVAL_MS = 500L
        private const val PROBE_FRAME_COUNT = 3
        private const val PROBE_MAX_ATTEMPTS = 6
        private const val RUNNER_STOP_TIMEOUT_MS = 1_000L

        @Volatile
        var instance: ScreenCaptureService? = null
            private set

        private val startTimeoutHandler = Handler(Looper.getMainLooper())
        private val startTimeout = Runnable {
            if (AppState.captureState.value == CaptureState.STARTING) {
                AppLog.w("capture start timed out")
                AppState.setCaptureState(CaptureState.START_FAILED)
            }
        }

        @MainThread
        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
            AppState.setCaptureState(CaptureState.STARTING)
            startTimeoutHandler.removeCallbacks(startTimeout)
            startTimeoutHandler.postDelayed(startTimeout, START_TIMEOUT_MS)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: RuntimeException) {
                AppLog.e("capture service rejected", e)
                AppState.setCaptureState(CaptureState.START_FAILED)
            }
        }

        /**
         * Dùng `stopService`, không dùng `startForegroundService`: nếu service chưa chạy (hoặc vừa
         * `stopSelf`), một lệnh startForegroundService mà không kèm startForeground sẽ làm app crash.
         */
        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
        }

        /** API 34+ bắt buộc chia sẻ toàn màn hình (display mặc định). */
        fun captureIntent(context: Context): Intent {
            val mpm = context.getSystemService(MediaProjectionManager::class.java)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                mpm.createScreenCaptureIntent()
            }
        }
    }
}
