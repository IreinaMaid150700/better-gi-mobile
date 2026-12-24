package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.music.MeasurePhase
import io.github.ireinamaid150700.skiptale.core.music.MeasureStopReason
import io.github.ireinamaid150700.skiptale.core.music.MeasureSummary
import io.github.ireinamaid150700.skiptale.core.music.MusicShownState
import io.github.ireinamaid150700.skiptale.core.music.play.OffsetLevels
import io.github.ireinamaid150700.skiptale.core.music.play.PlayRunInfo
import io.github.ireinamaid150700.skiptale.core.music.play.TEST_LEVELS_MS
import io.github.ireinamaid150700.skiptale.core.music.play.levelText
import io.github.ireinamaid150700.skiptale.music.MeasureStatus
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.InlineMessage
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard
import io.github.ireinamaid150700.skiptale.ui.components.SwitchRow
import io.github.ireinamaid150700.skiptale.ui.components.cardBorder
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing
import java.util.Locale

/** Một thao tác chạy nền của màn Chẩn đoán; [FAILED] giữ đến lần thử sau. */
enum class TaskState { IDLE, RUNNING, FAILED }

/**
 * Chẩn đoán: chụp ảnh mẫu (chỉ khi đang chia sẻ màn hình), thử chạm, công cụ Đo 千音雅集 và xuất log.
 * [measureOn] là công cụ Đo đang bật (xem `AppState.exclusiveTool`); [measureStatus] là trạng thái của nó.
 * Thẻ Tự chơi thử: [playTestOn] là công cụ đang bật, [playShown] trạng thái phiên tự chơi, [levels] các mức độ lệch,
 * [breakTest] ngắt thử cho lần chơi tới, [lastRun] lần vừa chơi (chỉ hiện khi là của công cụ Tự chơi thử).
 */
@OptIn(ExperimentalLayoutApi::class)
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
    playTestOn: Boolean,
    playShown: MusicShownState,
    levels: OffsetLevels,
    breakTest: Boolean,
    lastRun: PlayRunInfo?,
    onPlayTestChange: (Boolean) -> Unit,
    onPickLevel: (Int) -> Unit,
    onReplayLevel: () -> Unit,
    onBreakTestChange: (Boolean) -> Unit,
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
            CardNote(stringResource(R.string.measure_step_autoskip))
            CardNote(stringResource(R.string.measure_step_enter))
            CardNote(stringResource(R.string.measure_step_play))
            CardNote(stringResource(R.string.measure_step_export))
            if (!sharing) {
                Text(stringResource(R.string.measure_needs_capture), style = MaterialTheme.typography.bodyMedium)
                AppButton(stringResource(R.string.open_setup), onOpenSetup, kind = ButtonKind.TEXT)
            }
            MeasureStatusLines(measureStatus)
        }
        SectionCard(stringResource(R.string.play_test_title)) {
            SwitchRow(stringResource(R.string.play_test_switch), playTestOn, onPlayTestChange)
            CardNote(stringResource(R.string.play_test_step_autoskip))
            CardNote(stringResource(R.string.play_test_step_enter))
            CardNote(stringResource(R.string.play_test_step_stop))
            CardNote(stringResource(R.string.play_test_step_export))
            if (!sharing) {
                Text(stringResource(R.string.play_test_needs_capture), style = MaterialTheme.typography.bodyMedium)
                AppButton(stringResource(R.string.open_setup), onOpenSetup, kind = ButtonKind.TEXT)
            }
            Text(stringResource(R.string.play_test_level, levelText(levels.current)), style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                for (level in TEST_LEVELS_MS) {
                    LevelChip(level, selected = level == levels.current, onClick = { onPickLevel(level) })
                }
            }
            val last = levels.lastPlayed
            if (last != null && last != levels.current) {
                AppButton(stringResource(R.string.play_test_replay, levelText(last)), onReplayLevel, kind = ButtonKind.TEXT)
            }
            CardNote(stringResource(R.string.play_test_auto_next))
            SwitchRow(stringResource(R.string.play_test_break_switch), breakTest, onBreakTestChange)
            CardNote(stringResource(R.string.play_test_break_note))
            if (playTestOn && sharing) {
                val state = when (playShown) {
                    MusicShownState.READY -> R.string.play_test_state_ready
                    MusicShownState.PLAYING -> R.string.play_test_state_playing
                    MusicShownState.PAUSED -> R.string.play_test_state_paused
                    MusicShownState.NEED_CAPTURE -> null
                }
                if (state != null) Text(stringResource(state), style = MaterialTheme.typography.bodyMedium)
            }
            if (lastRun != null && lastRun.testTool) {
                val text = if (lastRun.complete) R.string.play_test_last_complete else R.string.play_test_last_early
                CardNote(stringResource(text, levelText(lastRun.offsetMs), lastRun.notes, lastRun.appMisses))
                if (lastRun.breakTest) CardNote(stringResource(R.string.play_test_last_break))
            }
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
        MeasureStatus.Stopping -> Text(stringResource(R.string.measure_stopping), style = MaterialTheme.typography.bodyMedium)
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

/**
 * Chip chọn mức: chọn một trong nhiều nên vai trò RadioButton (`FilterChip` báo là ô đánh dấu), một đích chạm duy nhất,
 * cùng kiểu `ModeChip` của màn Thử chạm. Chữ hiện là mức có dấu (mức 0 không dấu); nhãn đọc màn hình thêm đơn vị ms.
 */
@Composable
private fun LevelChip(levelMs: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // music_offset_signed nhận số (PR C2 dùng cho ô độ lệch của chế độ 千音雅集); mức 0 đọc "0 ms", không có dấu.
    val spoken = if (levelMs == 0) stringResource(R.string.music_offset_zero) else stringResource(R.string.music_offset_signed, levelMs)
    Surface(
        shape = FilterChipDefaults.shape,
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        border = if (selected) null else cardBorder(),
        modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
        Row(
            Modifier
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = spoken }
                .heightIn(min = 32.dp)
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.play_test_level_chip, levelText(levelMs)),
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}
