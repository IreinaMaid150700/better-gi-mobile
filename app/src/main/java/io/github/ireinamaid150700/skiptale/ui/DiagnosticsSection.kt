package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.InlineMessage
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard

/** Một thao tác chạy nền của màn Chẩn đoán; [FAILED] giữ đến lần thử sau. */
enum class TaskState { IDLE, RUNNING, FAILED }

/** Chẩn đoán: chụp ảnh mẫu (chỉ khi đang chia sẻ màn hình), thử chạm và xuất log. */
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
