package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard
import io.github.ireinamaid150700.skiptale.ui.theme.LocalSkipTaleColors
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing

/**
 * Thẻ "Chế độ", dùng chung ở đầu trang AutoSkip và trang 千音雅集 (đặc tả Designer mục 2.2). [active] là chế độ của trang
 * này đang được dùng: hiện dòng báo, không có nút. Chưa dùng thì có nút đặc [onUse]; bấm là đổi chế độ, không Toast.
 */
@Composable
fun ModeCard(active: Boolean, onUse: () -> Unit) {
    SectionCard(stringResource(R.string.mode_title)) {
        if (active) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_status_idle), contentDescription = null, tint = LocalSkipTaleColors.current.success)
                Text(stringResource(R.string.mode_active), style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Text(stringResource(R.string.mode_inactive), style = MaterialTheme.typography.bodyLarge)
            AppButton(stringResource(R.string.mode_use), onUse)
        }
        Text(
            text = stringResource(R.string.mode_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
