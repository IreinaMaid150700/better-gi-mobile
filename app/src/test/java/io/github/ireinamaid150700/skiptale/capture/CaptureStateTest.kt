package io.github.ireinamaid150700.skiptale.capture

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.core.geometry.CaptureGeometry
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class CaptureStateTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val state get() = AppState.captureState.value

    @Before fun reset() = AppState.setCaptureState(CaptureState.IDLE)

    private fun service() = Robolectric.buildService(ScreenCaptureService::class.java, Intent()).create()

    private fun launchRequesting(block: (ActivityScenario<MainActivity>) -> Unit) {
        val intent = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_REQUEST_CAPTURE, true)
        ActivityScenario.launch<MainActivity>(intent).use(block)
    }

    /** Mở hộp thoại xin chia sẻ rồi trả kết quả; [before] chạy ngay trước khi kết quả về. */
    private fun consent(code: Int, data: Intent?, before: () -> Unit = {}) = launchRequesting { scenario ->
        scenario.onActivity { activity ->
            val request = shadowOf(activity).nextStartedActivityForResult
            before()
            shadowOf(activity).receiveResult(request.intent, code, data)
        }
    }

    @Test fun `start without consent data fails and the reason survives destroy`() {
        AppState.setCaptureState(CaptureState.STARTING)
        val controller = service().startCommand(0, 1)
        assertThat(state).isEqualTo(CaptureState.START_FAILED)
        controller.destroy()
        assertThat(state).isEqualTo(CaptureState.START_FAILED)
        assertThat(AppState.captureActive.value).isFalse()
    }

    @Test fun `stopping a running session goes back to idle`() {
        val controller = service()
        AppState.setCaptureState(CaptureState.RUNNING)
        assertThat(AppState.captureActive.value).isTrue()
        controller.destroy()
        assertThat(state).isEqualTo(CaptureState.IDLE)
    }

    @Test fun `system stop is remembered after destroy`() {
        val controller = service()
        AppState.setCaptureState(CaptureState.RUNNING)
        controller.get().onSystemStop()
        controller.destroy()
        assertThat(state).isEqualTo(CaptureState.STOPPED_BY_SYSTEM)
    }

    @Test fun `sample without a frame reports one failure`() {
        val results = mutableListOf<Boolean>()
        val collector = CoroutineScope(Dispatchers.Unconfined)
        collector.launch { AppState.sampleResults.collect { results += it } }
        service().get().saveSample(CaptureGeometry(2376, 1080))
        assertThat(results).containsExactly(false)
        collector.cancel()
    }

    @Test fun `cancelled consent is refused`() {
        consent(Activity.RESULT_CANCELED, null)
        assertThat(state).isEqualTo(CaptureState.REFUSED)
    }

    @Test fun `cancelled consent does not touch a running session`() {
        consent(Activity.RESULT_CANCELED, null, before = { AppState.setCaptureState(CaptureState.RUNNING) })
        assertThat(state).isEqualTo(CaptureState.RUNNING)
    }

    @Test fun `accepted consent starts`() {
        consent(Activity.RESULT_OK, Intent())
        assertThat(state).isEqualTo(CaptureState.STARTING)
    }

    @Test fun `accepted consent without data fails`() {
        consent(Activity.RESULT_OK, null)
        assertThat(state).isEqualTo(CaptureState.START_FAILED)
    }

    @Test fun `missing consent dialog fails`() {
        shadowOf(app).checkActivities(true)
        launchRequesting { assertThat(state).isEqualTo(CaptureState.START_FAILED) }
    }

    @Test fun `rejected service start fails`() {
        val context = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent): ComponentName = throw IllegalStateException("not allowed")
            override fun getApplicationContext(): Context = this
        }
        ScreenCaptureService.start(context, Activity.RESULT_OK, Intent())
        assertThat(state).isEqualTo(CaptureState.START_FAILED)
    }

    @Test fun `starting gives up after ten seconds`() {
        ScreenCaptureService.start(app, Activity.RESULT_OK, Intent())
        ShadowLooper.idleMainLooper(9, TimeUnit.SECONDS)
        assertThat(state).isEqualTo(CaptureState.STARTING)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertThat(state).isEqualTo(CaptureState.START_FAILED)
    }

    @Test fun `running session is not failed by the start timer`() {
        ScreenCaptureService.start(app, Activity.RESULT_OK, Intent())
        AppState.setCaptureState(CaptureState.RUNNING)
        ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS)
        assertThat(state).isEqualTo(CaptureState.RUNNING)
    }

    @Test fun `request extra asks once and closing the app clears it`() {
        launchRequesting { scenario ->
            assertThat(state).isEqualTo(CaptureState.REQUESTING)
            scenario.onActivity { assertThat(shadowOf(it).nextStartedActivityForResult).isNotNull() }
            scenario.recreate()
            scenario.onActivity { assertThat(shadowOf(it).nextStartedActivityForResult).isNull() }
            assertThat(state).isEqualTo(CaptureState.REQUESTING)
        }
        assertThat(state).isEqualTo(CaptureState.IDLE)
    }

    @Test fun `fresh start clears a stale request`() {
        AppState.setCaptureState(CaptureState.REQUESTING)
        ActivityScenario.launch(MainActivity::class.java).use { assertThat(state).isEqualTo(CaptureState.IDLE) }
    }

    @Test fun `refusal survives recreate`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            AppState.setCaptureState(CaptureState.REFUSED)
            scenario.recreate()
            assertThat(state).isEqualTo(CaptureState.REFUSED)
        }
    }

    @Test fun `main activity is single top`() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertThat(info.launchMode).isEqualTo(ActivityInfo.LAUNCH_SINGLE_TOP)
    }
}
