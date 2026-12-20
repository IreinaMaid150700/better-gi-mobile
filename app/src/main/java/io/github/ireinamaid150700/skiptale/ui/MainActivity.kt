package io.github.ireinamaid150700.skiptale.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.capture.ScreenCaptureService
import io.github.ireinamaid150700.skiptale.diag.LogExporter
import io.github.ireinamaid150700.skiptale.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var exporting by mutableStateOf(false)

    private val captureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                ScreenCaptureService.start(this, result.resultCode, result.data!!)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    val captureActive by AppState.captureActive.collectAsState()
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(R.string.app_name))
                        Text(
                            stringResource(
                                if (captureActive) R.string.capture_status_on else R.string.capture_status_off,
                            ),
                        )
                        Button(onClick = { captureLauncher.launch(ScreenCaptureService.captureIntent(this@MainActivity)) }) {
                            Text(stringResource(R.string.start_capture))
                        }
                        Button(onClick = { ScreenCaptureService.stop(this@MainActivity) }) {
                            Text(stringResource(R.string.stop_capture))
                        }
                        Button(onClick = { exportLogs() }, enabled = !exporting) {
                            Text(stringResource(R.string.export_logs))
                        }
                    }
                }
            }
        }
    }

    /** Đóng zip trên [Dispatchers.IO] rồi mở menu chia sẻ; lỗi thì ghi log và báo bằng Toast. */
    private fun exportLogs() {
        if (exporting) return
        exporting = true
        lifecycleScope.launch {
            try {
                val zip = withContext(Dispatchers.IO) { LogExporter.export(this@MainActivity) }
                startActivity(LogExporter.shareIntent(this@MainActivity, zip))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, R.string.export_failed, Toast.LENGTH_SHORT).show()
                AppLog.e("log export failed", e)
            } finally {
                exporting = false
            }
        }
    }
}
