package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R

/** Giới thiệu: phiên bản, credit BetterGI, credit icon, giấy phép và miễn trừ trách nhiệm. */
@Composable
fun AboutSection(versionName: String, onOpenBetterGi: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.about_version, versionName))
        Text(stringResource(R.string.about_credit))
        Text(stringResource(R.string.about_icons_credit))
        OutlinedButton(onClick = onOpenBetterGi) {
            Text(stringResource(R.string.about_open_link))
        }
        Text(stringResource(R.string.about_license))
        Text(stringResource(R.string.about_disclaimer))
    }
}
