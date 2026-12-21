package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.ui.components.CardTone
import io.github.ireinamaid150700.skiptale.ui.components.LinkRow
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard

/** Giới thiệu: miễn trừ trách nhiệm ở đầu, rồi phiên bản, giấy phép, credit BetterGI và credit icon. */
@Composable
fun AboutSection(versionName: String, onOpenBetterGi: () -> Unit) {
    val body = MaterialTheme.typography.bodyMedium
    ScreenColumn(stringResource(R.string.about_title)) {
        SectionCard(stringResource(R.string.about_risk_title), CardTone.WARNING, R.drawable.ic_status_error) {
            Text(stringResource(R.string.about_disclaimer), style = body)
        }
        SectionCard(stringResource(R.string.about_version, versionName)) {
            Text(stringResource(R.string.about_license), style = body)
            Text(stringResource(R.string.about_credit), style = body)
            Text(
                text = stringResource(R.string.about_icons_credit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinkRow(stringResource(R.string.about_open_link), R.drawable.ic_open_in_new, onOpenBetterGi)
    }
}
