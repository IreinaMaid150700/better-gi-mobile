package io.github.ireinamaid150700.skiptale.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R

/** Các mục của cột trái màn hình chính, theo thứ tự hiển thị. */
enum class MainSection(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    SETUP(R.string.setup_title, R.drawable.ic_nav_setup),
    SETTINGS(R.string.settings_title, R.drawable.ic_nav_settings),
    DIAGNOSTICS(R.string.diagnostics_title, R.drawable.ic_nav_diagnostics),
    ABOUT(R.string.about_title, R.drawable.ic_nav_about),
}

private val RAIL_WIDTH = 96.dp

/** Cột trái cố định [RAIL_WIDTH]: một mục cho mỗi [MainSection]; mục đang chọn có nền pill. */
@Composable
fun SectionRail(selected: MainSection, onSelect: (MainSection) -> Unit) {
    Column(
        modifier = Modifier
            .width(RAIL_WIDTH)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MainSection.entries.forEach { section ->
            RailItem(section = section, selected = section == selected, onClick = { onSelect(section) })
        }
    }
}

@Composable
private fun RailItem(section: MainSection, selected: Boolean, onClick: () -> Unit) {
    val iconTint = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val labelColor = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Icon(
                painter = painterResource(section.icon),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = stringResource(section.label),
            style = MaterialTheme.typography.labelMedium,
            color = labelColor,
            textAlign = TextAlign.Center,
        )
    }
}
