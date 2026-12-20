package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.engine.AutoSkipSettings
import io.github.ireinamaid150700.skiptale.core.engine.OptionStrategy
import kotlin.math.roundToLong

/** Bước của thanh độ trễ (ms). */
private const val DELAY_STEP_MS = 100L

private val strategyOptions = listOf(
    OptionStrategy.FIRST to R.string.strategy_first,
    OptionStrategy.LAST to R.string.strategy_last,
    OptionStrategy.RANDOM to R.string.strategy_random,
    OptionStrategy.NONE to R.string.strategy_none,
)

/** Ba cài đặt AutoSkip: cách chọn lựa chọn, độ trễ trước khi chọn, và tua nhanh hội thoại. */
@Composable
fun SettingsSection(
    settings: AutoSkipSettings,
    onOptionStrategyChange: (OptionStrategy) -> Unit,
    onDelayChange: (Long) -> Unit,
    onQuickSkipChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleMedium)

        Column {
            Text(stringResource(R.string.option_strategy_label), style = MaterialTheme.typography.titleSmall)
            strategyOptions.forEach { (strategy, label) ->
                val selected = settings.optionStrategy == strategy
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onOptionStrategyChange(strategy) },
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Text(stringResource(label), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }

        Column {
            Text(stringResource(R.string.delay_label), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.delay_value, settings.delayBeforeChooseMs))
            Slider(
                value = settings.delayBeforeChooseMs.toFloat(),
                onValueChange = { onDelayChange((it / DELAY_STEP_MS).roundToLong() * DELAY_STEP_MS) },
                valueRange = 0f..AutoSkipSettings.MAX_DELAY_MS.toFloat(),
                // Số điểm rời rạc ở giữa hai đầu: 0..5000 bước 100 là 51 điểm, tức 49 điểm giữa.
                steps = (AutoSkipSettings.MAX_DELAY_MS / DELAY_STEP_MS - 1).toInt(),
            )
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.quick_skip_label), modifier = Modifier.weight(1f))
            Switch(checked = settings.quickSkip, onCheckedChange = onQuickSkipChange)
        }
    }
}
