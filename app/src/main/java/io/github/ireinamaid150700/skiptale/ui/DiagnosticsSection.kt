package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R

/** Chẩn đoán: số ảnh mẫu và nút xuất log. Bật/tắt AutoSkip nằm ở nút nổi. */
@Composable
fun DiagnosticsSection(
    sampleCount: Int,
    exporting: Boolean,
    onExportLogs: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.diagnostics_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.sample_count, sampleCount))
        Button(onClick = onExportLogs, enabled = !exporting) {
            Text(stringResource(R.string.export_logs))
        }
    }
}
