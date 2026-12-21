package io.github.ireinamaid150700.skiptale.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.ui.theme.LocalSkipTaleColors
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing

/** Một lựa chọn trong nhóm radio, đặt trong thẻ; bấm được cả dòng. */
@Composable
fun RadioRow(text: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Dòng công tắc đứng riêng; bấm được cả dòng. */
@Composable
fun SwitchRow(text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    CardRow(Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Dòng dẫn tới một nơi khác; [icon] ở cuối dòng cho biết trong app hay ngoài app, [value] là trạng thái hiện tại. */
@Composable
fun LinkRow(
    title: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    subtitle: String? = null,
    value: String? = null,
) {
    val typography = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    CardRow(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = if (subtitle == null) typography.bodyLarge else typography.bodyMedium)
            if (subtitle != null) Text(subtitle, style = typography.bodySmall, color = secondary)
        }
        if (value != null) Text(value, style = typography.bodyMedium, color = secondary)
        Icon(painterResource(icon), contentDescription = null)
    }
}

/** Dòng báo một điều đã ổn; không bấm được. */
@Composable
fun InfoRow(text: String, @DrawableRes icon: Int) {
    CardRow(Modifier.semantics(mergeDescendants = true) {}) {
        Icon(painterResource(icon), contentDescription = null, tint = LocalSkipTaleColors.current.success)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CardRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = cardBorder(),
    ) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
