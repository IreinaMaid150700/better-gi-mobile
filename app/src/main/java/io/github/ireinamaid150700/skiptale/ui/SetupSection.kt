package io.github.ireinamaid150700.skiptale.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R

/** Ba bước thiết lập: thông báo (khuyến nghị), Trợ năng, chụp màn hình. */
@Composable
fun SetupSection(
    notificationsGranted: Boolean,
    onRequestNotifications: () -> Unit,
    accessibilityConnected: Boolean,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    captureActive: Boolean,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
) {
    val tiramisu = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)

        if (tiramisu) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusTitle(notificationsGranted, stringResource(R.string.setup_notifications))
                if (!notificationsGranted) {
                    OutlinedButton(onClick = onRequestNotifications) {
                        Text(stringResource(R.string.grant_permission))
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusTitle(accessibilityConnected, stringResource(R.string.setup_a11y))
            if (tiramisu) {
                Text(stringResource(R.string.restricted_hint), style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenAccessibility) {
                    Text(stringResource(R.string.open_a11y))
                }
                if (tiramisu) {
                    OutlinedButton(onClick = onOpenAppInfo) {
                        Text(stringResource(R.string.open_app_info))
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusTitle(captureActive, stringResource(R.string.setup_capture))
            Text(stringResource(if (captureActive) R.string.capture_status_on else R.string.capture_status_off))
            Text(stringResource(R.string.capture_hint), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onStartCapture, enabled = accessibilityConnected && !captureActive) {
                    Text(stringResource(R.string.start_capture))
                }
                OutlinedButton(onClick = onStopCapture, enabled = captureActive) {
                    Text(stringResource(R.string.stop_capture))
                }
            }
        }
    }
}

@Composable
private fun StatusTitle(ok: Boolean, label: String) {
    val icon = stringResource(if (ok) R.string.status_ok else R.string.status_warn)
    Text("$icon $label", style = MaterialTheme.typography.titleSmall)
}
