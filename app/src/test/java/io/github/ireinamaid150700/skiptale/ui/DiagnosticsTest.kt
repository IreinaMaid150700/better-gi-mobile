package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.core.game.ExclusiveTool
import io.github.ireinamaid150700.skiptale.core.home.CaptureState
import io.github.ireinamaid150700.skiptale.core.music.MeasurePhase
import io.github.ireinamaid150700.skiptale.core.music.MeasureStopReason
import io.github.ireinamaid150700.skiptale.core.music.MeasureSummary
import io.github.ireinamaid150700.skiptale.music.MeasureStatus
import io.github.ireinamaid150700.skiptale.ui.theme.SkipTaleTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

class DiagnosticsTest : UiTestBase() {

    private val failed = "Không chụp được ảnh. Thử lại."
    private val exportFailed = "Không xuất được log. Thử lại."

    private fun tab(label: String) =
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(label))

    @Before fun clearSamples() {
        File(app.filesDir, "samples").deleteRecursively()
        setNotificationsEnabled(true)
    }

    private fun launchDiagnostics(sharing: Boolean = true, block: () -> Unit) {
        if (sharing) AppState.setCaptureState(CaptureState.RUNNING)
        launch {
            tab("Chẩn đoán").performClick()
            block()
        }
    }

    private fun showSection(
        sharing: Boolean = true,
        sample: TaskState = TaskState.IDLE,
        export: TaskState = TaskState.IDLE,
        onExport: () -> Unit = {},
        onOpenTouchTest: () -> Unit = {},
        measureOn: Boolean = false,
        measureStatus: MeasureStatus = MeasureStatus.Idle,
    ) = show {
        SkipTaleTheme {
            Scaffold(bottomBar = { SectionBar(MainSection.DIAGNOSTICS) {} }) { pad ->
                Box(Modifier.padding(pad)) { DiagnosticsSection(sharing, 3, sample, export, {}, {}, onExport, onOpenTouchTest, measureOn, measureStatus, {}) }
            }
        }
    }.also { applyInsets(it) }

    @Test fun `without sharing it points to setup`() = launchDiagnostics(sharing = false) {
        compose.onAllNodesWithText("Chụp mẫu").assertCountEquals(0)
        compose.onNodeWithText("Chia sẻ màn hình ở mục Thiết lập trước khi\u00A0chụp.").assertExists()
        compose.onAllNodesWithText("Mở Thiết lập")[0].performClick()
        tab("Thiết lập").assertIsSelected()
    }

    @Test fun `saved sample updates the count`() = launchDiagnostics {
        var requests = 0
        val service = CoroutineScope(Dispatchers.Unconfined)
        service.launch { AppState.sampleRequests.collect { requests++ } }
        compose.onNodeWithText("Ảnh màn hình lưu lại để sửa lỗi nhận diện. Đã\u00A0lưu:\u00A00.").assertExists()
        compose.onNodeWithText("Chụp mẫu").performClick()
        compose.onNodeWithText("Đang chụp…").assertIsNotEnabled()
        assertThat(requests).isEqualTo(1)
        File(app.filesDir, "samples").mkdirs()
        File(app.filesDir, "samples/20261220-000000-000.png").writeBytes(byteArrayOf(1))
        AppState.sampleResults.tryEmit(true)
        compose.waitForIdle()
        compose.onNodeWithText("Đã lưu ảnh mẫu").assertExists()
        compose.onNodeWithText("Ảnh màn hình lưu lại để sửa lỗi nhận diện. Đã\u00A0lưu:\u00A01.").assertExists()
        compose.onNodeWithText("Chụp mẫu").assertIsEnabled()
        service.cancel()
    }

    @Test fun `failed sample can be retried`() = launchDiagnostics {
        compose.onNodeWithText("Chụp mẫu").performClick()
        AppState.sampleResults.tryEmit(false)
        compose.waitForIdle()
        compose.onNodeWithText(failed).assertExists()
        compose.onNodeWithText("Chụp mẫu").assertIsEnabled().performClick()
        compose.onAllNodesWithText(failed).assertCountEquals(0)
    }

    @Test fun `silent service counts as failure after five seconds`() = launchDiagnostics {
        compose.onNodeWithText("Chụp mẫu").performClick()
        ShadowLooper.idleMainLooper(4_900, TimeUnit.MILLISECONDS)
        compose.onNodeWithText("Đang chụp…").assertIsNotEnabled()
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        compose.waitForIdle()
        compose.onNodeWithText(failed).assertExists()
        compose.onNodeWithText("Chụp mẫu").assertIsEnabled()
    }

    @Test fun `touch test button opens the touch test`() {
        var opened = 0
        showSection(onOpenTouchTest = { opened++ })
        compose.onNodeWithText("Mở Thử chạm").performClick()
        assertThat(opened).isEqualTo(1)
    }

    private fun summary(reason: MeasureStopReason) =
        MeasureSummary(0L, reason, null, null, emptyList(), emptyList(), null, emptyList(), null)

    @Test fun `measure switch selects the tool and turns autoskip off`() = launchDiagnostics {
        AppState.autoSkipEnabled.value = true
        compose.onNodeWithText("Bật công cụ Đo 千音雅集").performClick()
        compose.waitForIdle()
        assertThat(AppState.exclusiveTool.value).isEqualTo(ExclusiveTool.MUSIC_MEASURE)
        assertThat(AppState.autoSkipEnabled.value).isFalse()
        compose.onNodeWithText("Bật công cụ thì AutoSkip tự\u00A0tắt.").assertExists()
        compose.onNodeWithText("Bật công cụ Đo 千音雅集").performClick()
        compose.waitForIdle()
        assertThat(AppState.exclusiveTool.value).isEqualTo(ExclusiveTool.NONE)
    }

    @Test fun `measure card points to setup when not sharing even with the switch off`() {
        var opened = 0
        show {
            SkipTaleTheme {
                DiagnosticsSection(false, 3, TaskState.IDLE, TaskState.IDLE, {}, { opened++ }, {}, {}, false, MeasureStatus.Idle, {})
            }
        }
        compose.onNodeWithText("Chia sẻ màn hình ở mục Thiết lập trước khi đo.").assertExists()
        compose.onNodeWithText("Vào một bài 传说", substring = true).assertExists()
        compose.onAllNodesWithText("Mở Thiết lập").assertCountEquals(2)
        compose.onAllNodesWithText("Mở Thiết lập")[1].performScrollTo()
        compose.onAllNodesWithText("Mở Thiết lập")[1].performClick()
        assertThat(opened).isEqualTo(1)
    }

    @Test fun `no lanes result explains what to do`() {
        showSection(measureOn = true, measureStatus = MeasureStatus.Finished(summary(MeasureStopReason.NO_LANES)))
        compose.onNodeWithText("Không thấy đủ 6 làn: chưa chọn kiểu rơi thẳng đứng hoặc chưa vào màn chơi.").assertExists()
    }

    @Test fun `running measure shows its phase`() {
        showSection(measureOn = true, measureStatus = MeasureStatus.Running(0L, MeasurePhase.PROBING))
        compose.onNodeWithText("Đang đo: chạm thử").assertExists()
    }

    @Test fun `stopping measure says it is saving`() {
        showSection(measureOn = true, measureStatus = MeasureStatus.Stopping)
        compose.onNodeWithText("Đang dừng đo, chờ lưu xong…").assertExists()
    }

    @Test fun `idle measure shows no status line`() {
        showSection(measureOn = true)
        compose.onAllNodesWithText("Đang đo", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Đã dừng đo", substring = true).assertCountEquals(0)
    }

    @Test fun `exporting blocks the button`() {
        var clicks = 0
        showSection(export = TaskState.RUNNING, onExport = { clicks++ })
        compose.onNodeWithText("Đang xuất…").assertIsNotEnabled().performClick()
        assertThat(clicks).isEqualTo(0)
    }

    @Test fun `export error is above the button`() {
        showSection(export = TaskState.FAILED)
        val message = compose.onNodeWithText(exportFailed).fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithText("Xuất log").assertIsEnabled().fetchSemanticsNode().boundsInRoot
        assertThat(message.bottom).isAtMost(button.top)
    }

    @Test fun `failed export is reported in the card`() {
        val exportDir = File(app.cacheDir, "export").apply { deleteRecursively(); writeText("chặn tạo thư mục") }
        launchDiagnostics {
            compose.onNodeWithText("Xuất log").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                ShadowLooper.idleMainLooper()
                compose.onAllNodesWithText(exportFailed).fetchSemanticsNodes().isNotEmpty()
            }
        }
        exportDir.delete()
    }

    @Test fun `no clipped text at font 130`() {
        RuntimeEnvironment.setFontScale(1.3f)
        showSection(sharing = false, export = TaskState.FAILED)
        assertNoClippedText()
        showSection(sample = TaskState.FAILED)
        assertNoClippedText()
    }

    @Test fun shots() = forEachVariant { variant ->
        shoot(showSection(sharing = false), "diagnostics-not-sharing-$variant")
        shoot(showSection(), "diagnostics-sharing-$variant")
        shoot(showSection(export = TaskState.FAILED), "diagnostics-export-failed-$variant")
        withSpinners {
            val scenario = showSection(sample = TaskState.FAILED, export = TaskState.RUNNING)
            compose.mainClock.advanceTimeBy(700)
            shoot(scenario, "diagnostics-sample-failed-exporting-$variant")
        }
        withSpinners {
            val scenario = showSection(sample = TaskState.RUNNING)
            compose.mainClock.advanceTimeBy(700)
            shoot(scenario, "diagnostics-sampling-$variant")
        }
        AppState.setCaptureState(CaptureState.RUNNING)
        launch { scenario ->
            tab("Chẩn đoán").performClick()
            compose.onNodeWithText("Chụp mẫu").performClick()
            AppState.sampleResults.tryEmit(true)
            shoot(scenario, "diagnostics-saved-$variant")
        }
    }
}
