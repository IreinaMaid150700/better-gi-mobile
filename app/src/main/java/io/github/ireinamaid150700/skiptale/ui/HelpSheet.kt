package io.github.ireinamaid150700.skiptale.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.StepNumber
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing

/** Nhớ theo tiến trình, để bảng chỉ tự mở một lần trong mỗi phiên app. */
internal object HelpSession {
    /** Vừa bấm mở cài đặt Trợ năng lúc Trợ năng đang tắt; xét lại khi quay về app. */
    var openedSettings = false
    var autoShown = false
}

/** Bảng đáy chỉ cách gỡ hạn chế cài đặt của Android 13 trở lên với app cài từ file APK. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(onDismiss: () -> Unit, onOpenAppInfo: () -> Unit, onOpenAccessibility: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        HelpSheetContent(onOpenAppInfo, onOpenAccessibility)
    }
}

@Composable
fun HelpSheetContent(onOpenAppInfo: () -> Unit, onOpenAccessibility: () -> Unit) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            text = stringResource(R.string.restricted_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.restricted_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HelpStep(1, R.string.restricted_step_1)
        HelpStep(2, R.string.restricted_step_2)
        HelpStep(3, R.string.restricted_step_3)
        AppButton(stringResource(R.string.open_app_info), onOpenAppInfo)
        AppButton(stringResource(R.string.open_a11y), onOpenAccessibility, kind = ButtonKind.OUTLINED)
    }
}

@Composable
private fun HelpStep(number: Int, @StringRes text: Int) {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        StepNumber(number)
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}
