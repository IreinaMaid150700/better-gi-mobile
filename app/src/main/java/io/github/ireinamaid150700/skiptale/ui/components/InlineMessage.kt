package io.github.ireinamaid150700.skiptale.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing

/** Lỗi của một thao tác trong thẻ, đặt ngay trên nút của thao tác đó. [color] mặc định là màu lỗi; cảnh báo truyền màu cảnh báo. */
@Composable
fun InlineMessage(text: String, color: Color = MaterialTheme.colorScheme.error) {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_status_error), contentDescription = null, tint = color)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}
