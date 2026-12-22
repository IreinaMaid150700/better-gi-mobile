package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.music.MeasurePhase
import io.github.ireinamaid150700.skiptale.core.music.MeasureStopReason
import io.github.ireinamaid150700.skiptale.core.music.MeasureSummary
import io.github.ireinamaid150700.skiptale.music.MeasureStatus
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.InlineMessage
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard
import io.github.ireinamaid150700.skiptale.ui.components.SwitchRow
import java.util.Locale

/** Một thao tác chạy nền của màn Chẩn đoán; [FAILED] giữ đến lần thử sau. */
enum class TaskState { IDLE, RUNNING, FAILED }

/**
 * Chẩn đoán: chụp ảnh mẫu (chỉ khi đang chia sẻ màn hình), thử chạm, công cụ Đo 千音雅集 và xuất log.
 * [measureOn] là công cụ Đo đang bật (xem `AppState.exclusiveTool`); [measureStatus] là trạng thái của nó.
 */
@Composable
fun DiagnosticsSection(
    sharing: Boolean,
    sampleCount: Int,
    sample: TaskState,
    export: TaskState,
    onSampleCapture: () -> Unit,
    onOpenSetup: () -> Unit,
    onExportLogs: () -> Unit,
    onOpenTouchTest: () -> Unit,
    measureOn: Boolean,
    measureStatus: MeasureStatus,
    onMeasureChange: (Boolean) -> Unit,
) {
    ScreenColumn(stringResource(R.string.diagnostics_title)) {
        SectionCard(stringResource(R.string.samples_title)) {
            CardNote(stringResource(R.string.sample_count, sampleCount))
            if (sharing) {
                if (sample == TaskState.FAILED) InlineMessage(stringResource(R.string.sample_failed))
                val running = sample == TaskState.RUNNING
                AppButton(
                    text = stringResource(if (running) R.string.sample_running else R.string.sample_capture),
                    onClick = onSampleCapture,
                    kind = ButtonKind.OUTLINED,
                    loading = running,
                    icon = R.drawable.ic_photo_camera,
                )
            } else {
                Text(stringResource(R.string.sample_needs_capture), style = MaterialTheme.typography.bodyMedium)
                AppButton(stringResource(R.string.open_setup), onOpenSetup, kind = ButtonKind.TEXT)
            }
        }
        SectionCard(stringResource(R.string.touch_test_title)) {
            CardNote(stringResource(R.string.touch_test_card_body))
            AppButton(stringResource(R.string.touch_test_open), onOpenTouchTest, kind = ButtonKind.OUTLINED)
        }
        SectionCard(stringResource(R.string.measure_title)) {
            SwitchRow(stringResource(R.string.measure_switch), measureOn, onMeasureChange)
            if (measureOn) {
                CardNote(stringResource(R.string.measure_step_autoskip))
                CardNote(stringResource(R.string.measure_step_enter))
                CardNote(stringResource(R.string.measure_step_play))
                CardNote(stringResource(R.string.measure_step_export))
                if (!sharing) {
                    Text(stringResource(R.string.measure_needs_capture), style = MaterialTheme.typography.bodyMedium)
                    AppButton(stringResource(R.string.open_setup), onOpenSetup, kind = ButtonKind.TEXT)
                }
            } else {
                CardNote(stringResource(R.string.measure_off_body))
            }
            MeasureStatusLines(measureStatus)
        }
        SectionCard(stringResource(R.string.log_title)) {
            CardNote(stringResource(R.string.log_body))
            if (export == TaskState.FAILED) InlineMessage(stringResource(R.string.export_failed))
            val running = export == TaskState.RUNNING
            AppButton(
                text = stringResource(if (running) R.string.log_exporting else R.string.export_logs),
                onClick = onExportLogs,
                loading = running,
            )
        }
    }
}

@Composable
private fun CardNote(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun MeasureStatusLines(status: MeasureStatus) {
    when (status) {
        MeasureStatus.Idle -> Unit
        is MeasureStatus.Running -> {
            val phase = when (status.phase) {
                MeasurePhase.FINDING_LANES -> R.string.measure_phase_finding_lanes
                MeasurePhase.PROBING -> R.string.measure_phase_probing
                MeasurePhase.RECORDING -> R.string.measure_phase_recording
            }
            Text(
                stringResource(R.string.measure_running, stringResource(phase)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        is MeasureStatus.Finished -> MeasureFinished(status.summary)
    }
}

@Composable
private fun MeasureFinished(summary: MeasureSummary) {
    val reason = when (summary.stopReason) {
        MeasureStopReason.USER -> R.string.measure_stop_user
        MeasureStopReason.LANES_GONE -> R.string.measure_stop_lanes_gone
        MeasureStopReason.TIME_LIMIT -> R.string.measure_stop_time_limit
        MeasureStopReason.NO_LANES -> R.string.measure_stop_no_lanes
        MeasureStopReason.CAPTURE_STOPPED -> R.string.measure_stop_capture_stopped
        MeasureStopReason.ACCESSIBILITY_OFF -> R.string.measure_stop_accessibility_off
        MeasureStopReason.TOOL_OFF -> R.string.measure_stop_tool_off
        MeasureStopReason.ERROR -> R.string.measure_stop_error
    }
    val failed = summary.stopReason == MeasureStopReason.NO_LANES || summary.stopReason == MeasureStopReason.ERROR
    if (failed) InlineMessage(stringResource(reason)) else Text(stringResource(reason), style = MaterialTheme.typography.bodyMedium)
    summary.timing?.let {
        CardNote(
            stringResource(
                R.string.measure_numbers,
                String.format(Locale.ROOT, "%.1f", it.fps),
                String.format(Locale.ROOT, "%.1f", it.intervalP99Ms),
                String.format(Locale.ROOT, "%.1f", it.processingP95Ms),
            ),
        )
    }
    if (summary.probes.isNotEmpty()) {
        CardNote(stringResource(R.string.measure_probes, summary.probes.count { it.roundTripMs != null }, summary.probes.size))
    }
}
