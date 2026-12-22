package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import io.github.ireinamaid150700.skiptale.core.engine.PickupBlacklist
import io.github.ireinamaid150700.skiptale.core.engine.PickupFilterMode
import io.github.ireinamaid150700.skiptale.core.home.AccessibilityState
import io.github.ireinamaid150700.skiptale.core.home.delaySecondsText
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.InlineMessage
import io.github.ireinamaid150700.skiptale.ui.components.RadioRow
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard
import io.github.ireinamaid150700.skiptale.ui.components.SwitchRow
import io.github.ireinamaid150700.skiptale.ui.theme.LocalSkipTaleColors
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing
import kotlin.math.roundToLong

/** Bước của thanh độ trễ (ms). */
private const val DELAY_STEP_MS = 100L

private val strategyOptions = listOf(
    OptionStrategy.FIRST to R.string.strategy_first,
    OptionStrategy.LAST to R.string.strategy_last,
    OptionStrategy.RANDOM to R.string.strategy_random,
    OptionStrategy.NONE to R.string.strategy_none,
)

private val pickupFilterOptions = listOf(
    PickupFilterMode.BLACKLIST to R.string.pickup_mode_blacklist,
    PickupFilterMode.WHITELIST to R.string.pickup_mode_whitelist,
)

private val blacklistPresets = listOf(
    "Điều tra",
    "Mở Rương",
    "Quả Tùng",
    "Cà rốt",
    "Hạt thông",
    "Thịt",
    "Trứng",
    "Bướm",
    "Ếch",
)

private val whitelistPresets = listOf(
    "Rương",
    "Điều tra",
    "Bạc Hà",
    "Hoa Ngọt",
    "Quả Tùng",
    "Cà rốt",
    "Nấm",
    "Khoáng",
    "Mora",
    "EXP",
)

/**
 * Cài đặt: AutoSkip (cách chọn lựa chọn, độ trễ trước khi chọn, tua nhanh hội thoại, tự nhặt đồ) và thẻ Che UID
 * ở cuối trang. Đổi là có hiệu lực ngay. Công tắc Che UID không bao giờ bị làm mờ; thiếu Trợ năng thì
 * chỉ hiện cảnh báo kèm lối tới Thiết lập.
 */
@Composable
fun SettingsSection(
    settings: AutoSkipSettings,
    hideUid: Boolean,
    accessibility: AccessibilityState,
    onOptionStrategyChange: (OptionStrategy) -> Unit,
    onDelayChange: (Long) -> Unit,
    onQuickSkipChange: (Boolean) -> Unit,
    onAutoPickupChange: (Boolean) -> Unit = {},
    onPickupFilterModeChange: (PickupFilterMode) -> Unit = {},
    onPickupBlacklistChange: (String) -> Unit = {},
    onPickupWhitelistChange: (String) -> Unit = {},
    onHideUidChange: (Boolean) -> Unit,
    onOpenSetup: () -> Unit,
) {
    ScreenColumn(stringResource(R.string.settings_title)) {
        SectionCard(stringResource(R.string.option_strategy_label)) {
            Column(Modifier.selectableGroup()) {
                strategyOptions.forEach { (strategy, label) ->
                    RadioRow(
                        text = stringResource(label),
                        selected = settings.optionStrategy == strategy,
                        onSelect = { onOptionStrategyChange(strategy) },
                    )
                }
            }
            Text(
                text = stringResource(R.string.strategy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DelayCard(settings.delayBeforeChooseMs, onDelayChange)
        SwitchRow(stringResource(R.string.quick_skip_label), settings.quickSkip, onQuickSkipChange)
        SwitchRow(stringResource(R.string.auto_pickup_label), settings.autoPickup, onAutoPickupChange)
        if (settings.autoPickup) {
            SectionCard(stringResource(R.string.pickup_filter_label)) {
                Column(Modifier.selectableGroup()) {
                    pickupFilterOptions.forEach { (mode, label) ->
                        RadioRow(
                            text = stringResource(label),
                            selected = settings.pickupFilterMode == mode,
                            onSelect = { onPickupFilterModeChange(mode) },
                        )
                    }
                }
                val isWhitelist = settings.pickupFilterMode == PickupFilterMode.WHITELIST
                val currentList = if (isWhitelist) settings.pickupWhitelist else settings.pickupBlacklist
                val onListChange = if (isWhitelist) onPickupWhitelistChange else onPickupBlacklistChange
                val presets = if (isWhitelist) whitelistPresets else blacklistPresets
                Text(
                    text = stringResource(if (isWhitelist) R.string.pickup_whitelist_note else R.string.pickup_blacklist_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PickupPresetChips(
                    presets = presets,
                    currentText = currentList,
                    onToggle = { keyword -> onListChange(toggleKeywordLine(currentList, keyword)) },
                )
                OutlinedTextField(
                    value = currentList,
                    onValueChange = onListChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(stringResource(if (isWhitelist) R.string.pickup_whitelist_hint else R.string.pickup_blacklist_hint))
                    },
                    minLines = 2,
                    maxLines = 5,
                )
            }
        }
        HideUidCard(hideUid, accessibility, onHideUidChange, onOpenSetup)
    }
}

@Composable
private fun HideUidCard(
    hideUid: Boolean,
    accessibility: AccessibilityState,
    onHideUidChange: (Boolean) -> Unit,
    onOpenSetup: () -> Unit,
) {
    val warning = when (accessibility) {
        AccessibilityState.OFF -> R.string.hide_uid_warning_off
        AccessibilityState.NOT_RESPONDING -> R.string.hide_uid_warning_not_responding
        AccessibilityState.CONNECTING, AccessibilityState.CONNECTED -> null
    }
    SectionCard(stringResource(R.string.hide_uid_title)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = hideUid, role = Role.Switch, onValueChange = onHideUidChange)
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.hide_uid_label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = hideUid, onCheckedChange = null)
        }
        NoteText(stringResource(R.string.hide_uid_description))
        NoteText(stringResource(R.string.hide_uid_limits))
        if (hideUid && warning != null) {
            InlineMessage(stringResource(warning), LocalSkipTaleColors.current.warning)
            AppButton(stringResource(R.string.open_setup), onOpenSetup, kind = ButtonKind.TEXT)
        }
    }
}

@Composable
private fun NoteText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DelayCard(delayMs: Long, onDelayChange: (Long) -> Unit) {
    val title = stringResource(R.string.delay_label)
    val value = if (delayMs == 0L) {
        stringResource(R.string.delay_zero)
    } else {
        stringResource(R.string.delay_seconds, delaySecondsText(delayMs))
    }
    SectionCard(title, trailing = value) {
        Slider(
            value = delayMs.toFloat(),
            onValueChange = { onDelayChange((it / DELAY_STEP_MS).roundToLong() * DELAY_STEP_MS) },
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = value
            },
            valueRange = 0f..AutoSkipSettings.MAX_DELAY_MS.toFloat(),
            // Số điểm rời rạc ở giữa hai đầu: 0..5000 bước 100 là 51 điểm, tức 49 điểm giữa.
            // Cần có để phím mũi tên và TalkBack đi đúng 100 ms; chấm của từng bước thì không vẽ.
            steps = (AutoSkipSettings.MAX_DELAY_MS / DELAY_STEP_MS - 1).toInt(),
            track = { SliderDefaults.Track(it, drawStopIndicator = null, drawTick = { _, _ -> }) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickupPresetChips(
    presets: List<String>,
    currentText: String,
    onToggle: (String) -> Unit,
) {
    val activeLines = currentText.lineSequence().map(PickupBlacklist::normalize).toSet()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.typography.bodySmall.fontSize.value.let { androidx.compose.ui.unit.Dp(8f) }),
    ) {
        presets.forEach { preset ->
            val selected = PickupBlacklist.normalize(preset) in activeLines
            FilterChip(
                selected = selected,
                onClick = { onToggle(preset) },
                label = { Text(preset) },
            )
        }
    }
}

private fun toggleKeywordLine(currentText: String, keyword: String): String {
    val target = PickupBlacklist.normalize(keyword)
    val lines = currentText.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toMutableList()
    val removed = lines.removeAll { PickupBlacklist.normalize(it) == target }
    if (!removed) lines.add(keyword)
    return lines.joinToString("\n")
}
