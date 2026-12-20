package io.github.ireinamaid150700.skiptale.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.home.HomeState
import io.github.ireinamaid150700.skiptale.core.home.SecondaryRow
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.CardTone
import io.github.ireinamaid150700.skiptale.ui.components.InfoRow
import io.github.ireinamaid150700.skiptale.ui.components.LinkRow
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.StatusCard
import io.github.ireinamaid150700.skiptale.ui.components.StepCard

/**
 * @property sharing đang chia sẻ màn hình; cần cho trường hợp Trợ năng mất giữa phiên mà vẫn phải dừng được.
 * @property showHelpLink máy có hạn chế cài đặt với app cài từ file APK (Android 13 trở lên).
 */
data class SetupUiState(
    val home: HomeState,
    val secondary: SecondaryRow?,
    val sharing: Boolean,
    val showHelpLink: Boolean,
)

class SetupActions(
    val openAccessibility: () -> Unit,
    val openHelp: () -> Unit,
    val start: () -> Unit,
    val stop: () -> Unit,
    val openDiagnostics: () -> Unit,
    val askNotifications: () -> Unit,
    val openNotificationSettings: () -> Unit,
)

/** Màn Thiết lập: một khối chính theo [SetupUiState.home] và tối đa một dòng phụ. */
@Composable
fun SetupSection(state: SetupUiState, actions: SetupActions) {
    val needsSteps = state.home == HomeState.NEED_ACCESSIBILITY
    ScreenColumn(
        title = stringResource(R.string.app_name),
        // Đang chia sẻ thì bước 2 đã xong, nên không còn đúng "2 bước".
        lead = if (needsSteps && !state.sharing) stringResource(R.string.home_lead) else null,
    ) {
        if (needsSteps) SetupSteps(state, actions) else SessionCard(state, actions)
        SecondaryRow(state.secondary, actions)
    }
}

@Composable
private fun SetupSteps(state: SetupUiState, actions: SetupActions) {
    StepCard(
        number = 1,
        title = stringResource(R.string.setup_a11y),
        body = stringResource(R.string.step_accessibility_body),
        active = true,
    ) {
        AppButton(stringResource(R.string.open_a11y), actions.openAccessibility)
        if (state.showHelpLink) {
            AppButton(stringResource(R.string.restricted_link), actions.openHelp, kind = ButtonKind.TEXT)
        }
    }
    StepCard(
        number = 2,
        title = stringResource(R.string.setup_capture),
        body = stringResource(if (state.sharing) R.string.sharing_title else R.string.step_locked),
        active = false,
    ) {
        if (state.sharing) StopButton(actions)
    }
}

@Composable
private fun SessionCard(state: SetupUiState, actions: SetupActions) {
    when (state.home) {
        HomeState.NEED_ACCESSIBILITY -> Unit // SetupSteps
        HomeState.ACCESSIBILITY_NOT_RESPONDING -> StatusCard(
            tone = CardTone.WARNING,
            icon = R.drawable.ic_status_error,
            title = stringResource(R.string.accessibility_dead),
            body = stringResource(R.string.accessibility_dead_body),
        ) {
            AppButton(stringResource(R.string.open_a11y), actions.openAccessibility)
            if (state.sharing) StopButton(actions)
        }
        HomeState.READY -> StatusCard(
            tone = CardTone.NEUTRAL,
            icon = R.drawable.ic_status_off,
            title = stringResource(R.string.session_off),
            body = stringResource(R.string.capture_hint),
        ) {
            AppButton(stringResource(R.string.start_capture), actions.start)
        }
        HomeState.STARTING -> StatusCard(
            tone = CardTone.NEUTRAL,
            icon = null,
            title = stringResource(R.string.session_starting),
            body = stringResource(R.string.capture_hint),
            loading = true,
        ) {
            AppButton(stringResource(R.string.starting_button), onClick = {}, loading = true)
        }
        HomeState.AUTO_SKIP_OFF -> StatusCard(
            tone = CardTone.SUCCESS,
            icon = R.drawable.ic_status_idle,
            title = stringResource(R.string.session_ready),
            body = stringResource(R.string.session_ready_body),
        ) {
            StopButton(actions)
        }
        HomeState.AUTO_SKIP_ON -> StatusCard(
            tone = CardTone.SUCCESS,
            icon = R.drawable.ic_status_idle,
            title = stringResource(R.string.session_on),
            body = stringResource(R.string.session_on_body),
        ) {
            StopButton(actions)
        }
        HomeState.CAPTURE_REFUSED -> StatusCard(
            tone = CardTone.WARNING,
            icon = R.drawable.ic_status_error,
            title = stringResource(R.string.session_denied),
            body = stringResource(R.string.session_denied_body),
        ) {
            AppButton(stringResource(R.string.retry), actions.start)
        }
        HomeState.START_FAILED -> StatusCard(
            tone = CardTone.ERROR,
            icon = R.drawable.ic_status_error,
            title = stringResource(R.string.session_failed),
            body = stringResource(R.string.session_failed_body),
        ) {
            AppButton(stringResource(R.string.retry), actions.start)
            AppButton(stringResource(R.string.open_diagnostics), actions.openDiagnostics, kind = ButtonKind.TEXT)
        }
        HomeState.STOPPED_BY_SYSTEM -> StatusCard(
            tone = CardTone.WARNING,
            icon = R.drawable.ic_status_error,
            title = stringResource(R.string.session_stopped),
            body = stringResource(R.string.session_stopped_body),
        ) {
            AppButton(stringResource(R.string.restart), actions.start)
        }
    }
}

@Composable
private fun StopButton(actions: SetupActions) =
    AppButton(stringResource(R.string.stop_sharing), actions.stop, kind = ButtonKind.OUTLINED)

@Composable
private fun SecondaryRow(row: SecondaryRow?, actions: SetupActions) {
    when (row) {
        SecondaryRow.ASK_NOTIFICATIONS -> LinkRow(
            title = stringResource(R.string.setup_notifications),
            icon = R.drawable.ic_chevron_right,
            onClick = actions.askNotifications,
            subtitle = stringResource(R.string.notification_body),
            value = stringResource(R.string.notification_off),
        )
        SecondaryRow.NOTIFICATIONS_BLOCKED -> LinkRow(
            title = stringResource(R.string.setup_notifications),
            icon = R.drawable.ic_chevron_right,
            onClick = actions.openNotificationSettings,
            subtitle = stringResource(R.string.notification_blocked_body),
            value = stringResource(R.string.notification_blocked),
        )
        SecondaryRow.ALL_GRANTED -> InfoRow(stringResource(R.string.permissions_ok), R.drawable.ic_status_idle)
        null -> Unit
    }
}
