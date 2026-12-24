package io.github.ireinamaid150700.skiptale.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.BuildConfig
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.capture.ScreenCaptureService
import io.github.ireinamaid150700.skiptale.core.game.AppMode
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.game.modeRunning
import io.github.ireinamaid150700.skiptale.core.music.musicStatusCard
import io.github.ireinamaid150700.skiptale.core.home.AccessibilityState
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.home.NotificationState
import io.github.ireinamaid150700.skiptale.core.home.accessibilityState
import io.github.ireinamaid150700.skiptale.core.home.homeState
import io.github.ireinamaid150700.skiptale.core.home.secondaryRow
import io.github.ireinamaid150700.skiptale.core.home.shouldAutoOpenHelp
import io.github.ireinamaid150700.skiptale.diag.LogExporter
import io.github.ireinamaid150700.skiptale.diag.SampleWriter
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.permission.ACCESSIBILITY_GRACE_MS
import io.github.ireinamaid150700.skiptale.permission.PermissionReader
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository
import io.github.ireinamaid150700.skiptale.touchtest.TouchTestActivity
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class MainActivity : ComponentActivity() {

    companion object {
        /** Extra `true`: mở ngay hộp thoại xin quyền chụp màn hình. Nút nổi (OverlayController) dùng cờ này. */
        const val EXTRA_REQUEST_CAPTURE = "requestCapture"

        private const val KEY_SECTION = "section"
        private const val KEY_HELP = "help"
        private const val KEY_ACCESSIBILITY_DEAD = "accessibilityDead"
        private const val SAMPLE_TIMEOUT_MS = 5_000L
        private const val BETTERGI_URL = "https://github.com/babalae/better-genshin-impact"
    }

    private var section by mutableStateOf(MainSection.SETUP)
    private var helpVisible by mutableStateOf(false)
    private val snackbarHostState = SnackbarHostState()
    private var sample by mutableStateOf(TaskState.IDLE)
    private var export by mutableStateOf(TaskState.IDLE)
    internal var accessibility by mutableStateOf(AccessibilityState.OFF)
        private set
    internal var notifications by mutableStateOf(NotificationState.GRANTED)
        private set
    private val permissions by lazy { PermissionReader(this) }
    private var accessibilityGrace: Job? = null
    private var sampleCount by mutableIntStateOf(0)

    private val setupActions = SetupActions(
        openAccessibility = { openAccessibilitySettings() },
        openHelp = { helpVisible = true },
        start = { requestCapture() },
        stop = { ScreenCaptureService.stop(this) },
        openDiagnostics = { section = MainSection.DIAGNOSTICS },
        askNotifications = { askNotifications() },
        openNotificationSettings = { openNotificationSettings() },
    )

    private val captureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            when {
                result.resultCode != RESULT_OK ->
                    if (AppState.captureState.value != CaptureState.RUNNING) AppState.setCaptureState(CaptureState.REFUSED)
                data == null -> AppState.setCaptureState(CaptureState.START_FAILED)
                else -> ScreenCaptureService.start(this, result.resultCode, data)
            }
        }

    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) permissions.markNotificationsAsked()
            refreshPermissions()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Menu đã có nền đặc: bỏ lớp phủ mờ hệ thống thêm dưới 3 nút điều hướng.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        savedInstanceState?.getString(KEY_SECTION)?.let { section = MainSection.valueOf(it) }
        helpVisible = savedInstanceState?.getBoolean(KEY_HELP) == true
        if (savedInstanceState?.getBoolean(KEY_ACCESSIBILITY_DEAD) == true) accessibility = AccessibilityState.NOT_RESPONDING
        lifecycleScope.launch { AppState.accessibilityConnected.collect { refreshPermissions() } }
        setContent {
            SkipTaleTheme {
                MainScreen()
            }
        }
        // Chỉ xử lý khi tạo mới, để xoay màn hình không mở lại hộp thoại.
        if (savedInstanceState == null) {
            clearPendingRequest()
            handleRequestCapture(intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SECTION, section.name)
        outState.putBoolean(KEY_HELP, helpVisible)
        outState.putBoolean(KEY_ACCESSIBILITY_DEAD, accessibility == AccessibilityState.NOT_RESPONDING)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRequestCapture(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        autoOpenHelp()
        countSamples()
    }

    private fun countSamples() {
        sampleCount = SampleWriter(File(filesDir, "samples")).list().count { it.extension == "png" }
    }

    override fun onDestroy() {
        if (isFinishing) clearPendingRequest()
        super.onDestroy()
    }

    /** Hộp thoại đã mất cùng activity cũ thì không còn kết quả nào về nữa. */
    private fun clearPendingRequest() {
        if (AppState.captureState.value == CaptureState.REQUESTING) AppState.setCaptureState(CaptureState.IDLE)
    }

    /** Mở hộp thoại xin quyền chụp nếu intent yêu cầu, rồi xóa extra để không mở lại. */
    private fun handleRequestCapture(i: Intent?) {
        val target = i ?: return
        if (target.getBooleanExtra(EXTRA_REQUEST_CAPTURE, false)) {
            target.removeExtra(EXTRA_REQUEST_CAPTURE)
            section = MainSection.SETUP
            requestCapture()
        }
    }

    private fun requestCapture() {
        when (AppState.captureState.value) {
            CaptureState.REQUESTING, CaptureState.STARTING, CaptureState.RUNNING -> return
            else -> Unit
        }
        AppState.setCaptureState(CaptureState.REQUESTING)
        try {
            captureLauncher.launch(ScreenCaptureService.captureIntent(this))
        } catch (e: ActivityNotFoundException) {
            AppLog.e("no screen capture dialog", e)
            AppState.setCaptureState(CaptureState.START_FAILED)
        }
    }

    /**
     * Đọc lại quyền từ máy. Vừa thấy Trợ năng bật mà chưa kết nối thì chờ [ACCESSIBILITY_GRACE_MS];
     * đã báo không phản hồi thì giữ nguyên, không chờ lại, đến khi kết nối được hoặc bị tắt.
     */
    private fun refreshPermissions(graceElapsed: Boolean = accessibility == AccessibilityState.NOT_RESPONDING) {
        val previous = accessibility
        accessibility = accessibilityState(
            enabledInSettings = permissions.accessibilityEnabledInSettings(),
            connected = AppState.accessibilityConnected.value,
            graceElapsed = graceElapsed,
        )
        if (accessibility != AccessibilityState.CONNECTING) {
            accessibilityGrace?.cancel()
        } else if (previous != AccessibilityState.CONNECTING) {
            accessibilityGrace = lifecycleScope.launch {
                delay(ACCESSIBILITY_GRACE_MS)
                refreshPermissions(graceElapsed = true)
            }
        }
        if (accessibility != AccessibilityState.OFF) helpVisible = false
        notifications = permissions.notificationState(this)
    }

    internal fun askNotifications() = notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)

    private fun autoOpenHelp() {
        val show = shouldAutoOpenHelp(
            sdkInt = Build.VERSION.SDK_INT,
            openedSettings = HelpSession.openedSettings,
            enabledInSettings = permissions.accessibilityEnabledInSettings(),
            alreadyShown = HelpSession.autoShown,
        )
        HelpSession.openedSettings = false
        if (show) {
            HelpSession.autoShown = true
            helpVisible = true
        }
    }

    private fun openAccessibilitySettings() {
        // Chỉ nhớ khi đang tắt: người vào để tắt rồi bật lại (S3) không phải người bị Android chặn.
        HelpSession.openedSettings = accessibility == AccessibilityState.OFF
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openNotificationSettings() {
        try {
            startActivity(permissions.notificationSettingsIntent())
        } catch (e: ActivityNotFoundException) {
            AppLog.e("no notification settings", e)
            openAppInfo()
        }
    }

    private fun openAppInfo() = startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
    )

    /** Menu đáy chọn mục; phía trên là một cột cuộn của mục đang chọn. */
    @Composable
    private fun MainScreen() {
        val captureState by AppState.captureState.collectAsState()
        val autoSkipEnabled by AppState.autoSkipEnabled.collectAsState()
        val exclusiveTool by AppState.exclusiveTool.collectAsState()
        val measureStatus by AppState.measureStatus.collectAsState()
        val musicSession by AppState.musicSession.collectAsState()
        val musicLastRun by AppState.musicLastRun.collectAsState()
        val settingsRepository = SettingsRepository.get(this@MainActivity)
        val mode by settingsRepository.mode.collectAsState()
        val musicOffsetMs by settingsRepository.musicOffsetMs.collectAsState()
        val settings by settingsRepository.settings.collectAsState()
        val hideUid by settingsRepository.hideUid.collectAsState()
        Scaffold(
            bottomBar = { SectionBar(selected = section, onSelect = { section = it }) },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { pad ->
            Box(Modifier.padding(pad).consumeWindowInsets(pad)) {
                // key: đổi mục thì cuộn về đầu, không mang vị trí cuộn của mục cũ sang.
                key(section) {
                    when (section) {
                        MainSection.SETUP -> SetupSection(
                            state = SetupUiState(
                                home = homeState(accessibility, captureState, modeRunning(mode, autoSkipEnabled, musicSession)),
                                secondary = secondaryRow(notifications, accessibility),
                                sharing = captureState == CaptureState.RUNNING,
                                showHelpLink = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                                mode = mode,
                            ),
                            actions = setupActions,
                        )
                        MainSection.SETTINGS -> SettingsSection(
                            settings = settings,
                            hideUid = hideUid,
                            accessibility = accessibility,
                            mode = mode,
                            onUseMode = { AppState.switchMode(settingsRepository, AppMode.AUTO_SKIP) },
                            onOptionStrategyChange = settingsRepository::setOptionStrategy,
                            onDelayChange = settingsRepository::setDelayBeforeChooseMs,
                            onQuickSkipChange = settingsRepository::setQuickSkip,
                            onHideUidChange = settingsRepository::setHideUid,
                            onOpenSetup = { section = MainSection.SETUP },
                        )
                        MainSection.MUSIC -> MusicSection(
                            modeActive = mode == AppMode.MUSIC,
                            statusCard = musicStatusCard(accessibility, captureState == CaptureState.RUNNING, musicSession),
                            lastRun = musicLastRun,
                            offsetMs = musicOffsetMs,
                            onUseMode = { AppState.switchMode(settingsRepository, AppMode.MUSIC) },
                            onOffsetChange = settingsRepository::setMusicOffsetMs,
                            onOpenSetup = { section = MainSection.SETUP },
                        )
                        MainSection.DIAGNOSTICS -> DiagnosticsSection(
                            sharing = captureState == CaptureState.RUNNING,
                            sampleCount = sampleCount,
                            sample = sample,
                            export = export,
                            onSampleCapture = { captureSample() },
                            onOpenSetup = { section = MainSection.SETUP },
                            onExportLogs = { exportLogs() },
                            onOpenTouchTest = { startActivity(Intent(this@MainActivity, TouchTestActivity::class.java)) },
                            measureOn = exclusiveTool == ExclusiveTool.MUSIC_MEASURE,
                            measureStatus = measureStatus,
                            onMeasureChange = { AppState.setExclusiveTool(if (it) ExclusiveTool.MUSIC_MEASURE else ExclusiveTool.NONE) },
                        )
                        MainSection.ABOUT -> AboutSection(versionName = BuildConfig.VERSION_NAME, onOpenBetterGi = { openBetterGi() })
                    }
                }
            }
        }
        if (helpVisible) {
            HelpSheet(
                onDismiss = { helpVisible = false },
                onOpenAppInfo = { openAppInfo() },
                onOpenAccessibility = { openAccessibilitySettings() },
            )
        }
    }

    private fun openBetterGi() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BETTERGI_URL)))
        } catch (e: ActivityNotFoundException) {
            AppLog.e("no browser", e)
            lifecycleScope.launch { snackbarHostState.showSnackbar(getString(R.string.open_web_failed)) }
        }
    }

    /** Nhờ service chụp một ảnh mẫu; quá [SAMPLE_TIMEOUT_MS] không có kết quả thì coi là lỗi. */
    private fun captureSample() {
        if (sample == TaskState.RUNNING) return
        sample = TaskState.RUNNING
        lifecycleScope.launch {
            val saved = withTimeoutOrNull(SAMPLE_TIMEOUT_MS) {
                // Nghe trước rồi mới gửi yêu cầu, để không lỡ kết quả về ngay.
                AppState.sampleResults.onSubscription { AppState.sampleRequests.tryEmit(Unit) }.first()
            } ?: false
            sample = if (saved) TaskState.IDLE else TaskState.FAILED
            if (saved) {
                countSamples()
                snackbarHostState.showSnackbar(getString(R.string.sample_saved))
            }
        }
    }

    /** Đóng zip trên [Dispatchers.IO] rồi mở menu chia sẻ; lỗi thì ghi log và báo trong thẻ Log. */
    private fun exportLogs() {
        if (export == TaskState.RUNNING) return
        export = TaskState.RUNNING
        lifecycleScope.launch {
            try {
                val zip = withContext(Dispatchers.IO) {
                    // snapshot() trả bản clone: giải phóng sau khi xuất, kể cả khi xuất lỗi.
                    val frames = AppState.frameRing.snapshot()
                    try {
                        LogExporter.export(this@MainActivity, frames)
                    } finally {
                        frames.forEach { it.release() }
                    }
                }
                startActivity(LogExporter.shareIntent(this@MainActivity, zip))
                export = TaskState.IDLE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("log export failed", e)
                export = TaskState.FAILED
            }
        }
    }
}
