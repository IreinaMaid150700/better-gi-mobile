package io.github.ireinamaid150700.skiptale.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.ui.theme.LocalSkipTaleColors
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing

/** Thành công: đang chạy. Cảnh báo: người dùng cần làm gì đó để đi tiếp. Lỗi: một thao tác thất bại. */
enum class CardTone { NEUTRAL, SUCCESS, WARNING, ERROR }

/** Màu nền của thẻ chứa nút, để [AppButton] chọn màu chữ. */
internal val LocalCardTone = staticCompositionLocalOf { CardTone.NEUTRAL }

@Composable
internal fun cardBorder() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun AppCard(tone: CardTone, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val extended = LocalSkipTaleColors.current
    val (container, text) = when (tone) {
        CardTone.NEUTRAL -> colors.surfaceContainerLow to colors.onSurface
        CardTone.SUCCESS -> extended.successContainer to extended.onSuccessContainer
        CardTone.WARNING -> extended.warningContainer to extended.onWarningContainer
        CardTone.ERROR -> colors.errorContainer to colors.onErrorContainer
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = text,
        border = if (tone == CardTone.NEUTRAL) cardBorder() else null,
    ) {
        CompositionLocalProvider(LocalCardTone provides tone) {
            Column(
                modifier = Modifier.padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                content = content,
            )
        }
    }
}

/**
 * Trạng thái của phiên chạy; mỗi màn tối đa một thẻ, ở đầu màn. Trình đọc màn hình đọc tiêu đề và nội dung
 * thành một mục, và đọc lại khi đổi. [loading] thay icon bằng vòng quay.
 */
@Composable
fun StatusCard(
    tone: CardTone,
    @DrawableRes icon: Int?,
    title: String,
    body: String,
    loading: Boolean = false,
    actions: @Composable ColumnScope.() -> Unit = {},
) = AppCard(tone) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { Spinner() }
            } else if (icon != null) {
                Icon(painterResource(icon), contentDescription = null)
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
    actions()
}

/** Một việc cài đặt chưa xong; [active] là bước đang làm, ngược lại là bước còn khóa. */
@Composable
fun StepCard(
    number: Int,
    title: String,
    body: String,
    active: Boolean,
    actions: @Composable ColumnScope.() -> Unit = {},
) = AppCard(CardTone.NEUTRAL) {
    Column(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            StepNumber(number, active)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    actions()
}

/** Vòng tròn số bước: 24dp ở cỡ chữ thường, nở theo chữ. */
@Composable
internal fun StepNumber(number: Int, active: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Box(
        modifier = Modifier
            .size((lineHeight + Spacing.sm).coerceAtLeast(24.dp))
            .background(if (active) colors.primary else colors.surfaceVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = number.toString(),
            style = style,
            fontWeight = FontWeight.Bold,
            color = if (active) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

/** Gom nội dung ở các màn ngoài Thiết lập. [trailing] là giá trị bên phải tiêu đề. */
@Composable
fun SectionCard(
    title: String,
    tone: CardTone = CardTone.NEUTRAL,
    @DrawableRes icon: Int? = null,
    trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) = AppCard(tone) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    content()
}

@Composable
internal fun Spinner(color: Color = LocalContentColor.current) {
    CircularProgressIndicator(Modifier.size(18.dp), color = color, strokeWidth = 2.dp, trackColor = Color.Transparent)
}
