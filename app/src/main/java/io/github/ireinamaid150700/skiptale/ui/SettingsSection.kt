package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import io.github.ireinamaid150700.skiptale.core.home.delaySecondsText
import io.github.ireinamaid150700.skiptale.ui.components.RadioRow
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard
import io.github.ireinamaid150700.skiptale.ui.components.SwitchRow
import kotlin.math.roundToLong

/** Bước của thanh độ trễ (ms). */
private const val DELAY_STEP_MS = 100L

private val strategyOptions = listOf(
    OptionStrategy.FIRST to R.string.strategy_first,
    OptionStrategy.LAST to R.string.strategy_last,
    OptionStrategy.RANDOM to R.string.strategy_random,
    OptionStrategy.NONE to R.string.strategy_none,
)

/** Ba cài đặt AutoSkip: cách chọn lựa chọn, độ trễ trước khi chọn, và tua nhanh hội thoại. Đổi là có hiệu lực ngay. */
@Composable
fun SettingsSection(
    settings: AutoSkipSettings,
    onOptionStrategyChange: (OptionStrategy) -> Unit,
    onDelayChange: (Long) -> Unit,
    onQuickSkipChange: (Boolean) -> Unit,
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
    }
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
