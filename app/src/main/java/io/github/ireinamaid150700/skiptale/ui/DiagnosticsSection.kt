package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R

/** Chẩn đoán: số ảnh mẫu, nút chụp mẫu và nút xuất log. Bật/tắt AutoSkip nằm ở nút nổi. */
@Composable
fun DiagnosticsSection(
    sampleCount: Int,
    exporting: Boolean,
    onSampleCapture: () -> Unit,
    onExportLogs: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.diagnostics_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.sample_count, sampleCount))
        OutlinedButton(onClick = onSampleCapture) {
            Text("${stringResource(R.string.sample_capture_icon)} ${stringResource(R.string.sample_capture)}")
        }
        Button(onClick = onExportLogs, enabled = !exporting) {
            Text(stringResource(R.string.export_logs))
        }
    }
}
