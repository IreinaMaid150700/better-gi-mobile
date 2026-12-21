package io.github.ireinamaid150700.skiptale.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import io.github.ireinamaid150700.skiptale.R

/** Các mục của menu đáy, theo thứ tự hiển thị. */
enum class MainSection(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    SETUP(R.string.setup_title, R.drawable.ic_nav_setup),
    SETTINGS(R.string.nav_autoskip, R.drawable.ic_nav_settings),
    DIAGNOSTICS(R.string.diagnostics_title, R.drawable.ic_nav_diagnostics),
    ABOUT(R.string.about_title, R.drawable.ic_nav_about),
}

/** Nhãn menu không phóng quá mức này: ở cỡ chữ 200% "AutoSkip" sẽ gãy giữa từ. */
private const val MAX_LABEL_FONT_SCALE = 1.3f

/** Menu đáy; tự chừa thanh điều hướng của hệ thống. */
@Composable
fun SectionBar(selected: MainSection, onSelect: (MainSection) -> Unit) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = colors.onPrimaryContainer,
        indicatorColor = colors.primaryContainer,
        selectedTextColor = colors.primary,
        unselectedIconColor = colors.onSurfaceVariant,
        unselectedTextColor = colors.onSurfaceVariant,
    )
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_LABEL_FONT_SCALE)),
    ) {
        NavigationBar {
            MainSection.entries.forEach { section ->
                NavigationBarItem(
                    selected = section == selected,
                    onClick = { onSelect(section) },
                    icon = { Icon(painterResource(section.icon), contentDescription = null) },
                    label = {
                        Text(
                            text = stringResource(section.label),
                            fontWeight = if (section == selected) FontWeight.Bold else null,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    },
                    colors = itemColors,
                )
            }
        }
    }
}
