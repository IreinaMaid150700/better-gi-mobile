package io.github.ireinamaid150700.skiptale.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ireinamaid150700.skiptale.R

/** Màu thành công và cảnh báo, hai nhóm Material 3 không có. */
@Immutable
data class SkipTaleColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val LocalSkipTaleColors: ProvidableCompositionLocal<SkipTaleColors> =
    staticCompositionLocalOf { error("SkipTaleTheme is missing") }

object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

private val shapes = Shapes(large = RoundedCornerShape(16.dp))

private val typography = Typography().run {
    copy(
        titleLarge = titleLarge.sized(22, 28, FontWeight.Bold),
        titleMedium = titleMedium.sized(16, 24, FontWeight.Bold),
        bodyLarge = bodyLarge.sized(16, 24, FontWeight.Normal),
        bodyMedium = bodyMedium.sized(14, 20, FontWeight.Normal),
        bodySmall = bodySmall.sized(12, 16, FontWeight.Normal),
        labelLarge = labelLarge.sized(14, 20, FontWeight.Medium),
        labelMedium = labelMedium.sized(12, 16, FontWeight.Medium),
    )
}

private fun TextStyle.sized(size: Int, line: Int, weight: FontWeight) =
    copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)

/** Theme của app: sáng hoặc tối theo máy, mọi mã màu đọc từ `colors.xml`. Không dùng màu động. */
@Composable
fun SkipTaleTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSkipTaleColors provides skipTaleColors()) {
        MaterialTheme(colorScheme = colorScheme(), shapes = shapes, typography = typography, content = content)
    }
}

@Composable
private fun skipTaleColors() = SkipTaleColors(
    success = colorResource(R.color.st_success),
    onSuccess = colorResource(R.color.st_on_success),
    successContainer = colorResource(R.color.st_success_container),
    onSuccessContainer = colorResource(R.color.st_on_success_container),
    warning = colorResource(R.color.st_warning),
    onWarning = colorResource(R.color.st_on_warning),
    warningContainer = colorResource(R.color.st_warning_container),
    onWarningContainer = colorResource(R.color.st_on_warning_container),
)

/** Khai đủ 48 vai trò: vai trò bỏ trống sẽ giữ màu tím mặc định của Material 3. */
@Composable
private fun colorScheme(): ColorScheme = (if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()).copy(
    primary = colorResource(R.color.st_primary),
    onPrimary = colorResource(R.color.st_on_primary),
    primaryContainer = colorResource(R.color.st_primary_container),
    onPrimaryContainer = colorResource(R.color.st_on_primary_container),
    inversePrimary = colorResource(R.color.st_inverse_primary),
    secondary = colorResource(R.color.st_secondary),
    onSecondary = colorResource(R.color.st_on_secondary),
    secondaryContainer = colorResource(R.color.st_secondary_container),
    onSecondaryContainer = colorResource(R.color.st_on_secondary_container),
    tertiary = colorResource(R.color.st_tertiary),
    onTertiary = colorResource(R.color.st_on_tertiary),
    tertiaryContainer = colorResource(R.color.st_tertiary_container),
    onTertiaryContainer = colorResource(R.color.st_on_tertiary_container),
    error = colorResource(R.color.st_error),
    onError = colorResource(R.color.st_on_error),
    errorContainer = colorResource(R.color.st_error_container),
    onErrorContainer = colorResource(R.color.st_on_error_container),
    background = colorResource(R.color.st_background),
    onBackground = colorResource(R.color.st_on_background),
    surface = colorResource(R.color.st_surface),
    onSurface = colorResource(R.color.st_on_surface),
    surfaceVariant = colorResource(R.color.st_surface_variant),
    onSurfaceVariant = colorResource(R.color.st_on_surface_variant),
    surfaceTint = colorResource(R.color.st_surface_tint),
    inverseSurface = colorResource(R.color.st_inverse_surface),
    inverseOnSurface = colorResource(R.color.st_inverse_on_surface),
    outline = colorResource(R.color.st_outline),
    outlineVariant = colorResource(R.color.st_outline_variant),
    scrim = colorResource(R.color.st_scrim),
    surfaceBright = colorResource(R.color.st_surface_bright),
    surfaceDim = colorResource(R.color.st_surface_dim),
    surfaceContainerLowest = colorResource(R.color.st_surface_container_lowest),
    surfaceContainerLow = colorResource(R.color.st_surface_container_low),
    surfaceContainer = colorResource(R.color.st_surface_container),
    surfaceContainerHigh = colorResource(R.color.st_surface_container_high),
    surfaceContainerHighest = colorResource(R.color.st_surface_container_highest),
    primaryFixed = colorResource(R.color.st_primary_fixed),
    primaryFixedDim = colorResource(R.color.st_primary_fixed_dim),
    onPrimaryFixed = colorResource(R.color.st_on_primary_fixed),
    onPrimaryFixedVariant = colorResource(R.color.st_on_primary_fixed_variant),
    secondaryFixed = colorResource(R.color.st_secondary_fixed),
    secondaryFixedDim = colorResource(R.color.st_secondary_fixed_dim),
    onSecondaryFixed = colorResource(R.color.st_on_secondary_fixed),
    onSecondaryFixedVariant = colorResource(R.color.st_on_secondary_fixed_variant),
    tertiaryFixed = colorResource(R.color.st_tertiary_fixed),
    tertiaryFixedDim = colorResource(R.color.st_tertiary_fixed_dim),
    onTertiaryFixed = colorResource(R.color.st_on_tertiary_fixed),
    onTertiaryFixedVariant = colorResource(R.color.st_on_tertiary_fixed_variant),
)
