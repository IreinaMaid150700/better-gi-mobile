package io.github.ireinamaid150700.skiptale.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing

/** Đặc: việc nên làm tiếp, mỗi màn tối đa một. Viền: việc phụ hoặc dừng. Chữ: đường đi phụ. */
enum class ButtonKind { FILLED, OUTLINED, TEXT }

/** Nút rộng hết thẻ, cao tối thiểu 48dp, chữ tự xuống dòng. [loading] hiện vòng quay và không bấm được. */
@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.FILLED,
    loading: Boolean = false,
    @DrawableRes icon: Int? = null,
) {
    val colors = MaterialTheme.colorScheme
    val onTintedCard = LocalCardTone.current != CardTone.NEUTRAL
    val content = when (kind) {
        ButtonKind.FILLED -> colors.onPrimary
        ButtonKind.OUTLINED -> LocalContentColor.current
        ButtonKind.TEXT -> if (onTintedCard) LocalContentColor.current else colors.primary
    }
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = !loading,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (kind == ButtonKind.FILLED) colors.primary else Color.Transparent,
            contentColor = content,
            disabledContainerColor = colors.surfaceContainerHighest,
            disabledContentColor = colors.onSurfaceVariant,
        ),
        border = if (kind == ButtonKind.OUTLINED && !loading) BorderStroke(1.dp, colors.outline) else null,
        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                Spinner()
            } else if (icon != null) {
                Icon(painterResource(icon), contentDescription = null)
            }
            Text(
                text = text,
                modifier = Modifier.weight(1f, fill = false),
                textAlign = TextAlign.Center,
                textDecoration = if (kind == ButtonKind.TEXT && onTintedCard) TextDecoration.Underline else null,
            )
        }
    }
}
