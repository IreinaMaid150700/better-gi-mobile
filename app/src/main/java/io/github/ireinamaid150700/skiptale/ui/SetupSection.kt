package io.github.ireinamaid150700.skiptale.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.game.AppMode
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
 * @property mode chế độ hiện tại; quyết định chữ của S6, S7.
 * @property showHelpLink máy có hạn chế cài đặt với app cài từ file APK (Android 13 trở lên).
 */
data class SetupUiState(
    val home: HomeState,
    val secondary: SecondaryRow?,
    val sharing: Boolean,
    val showHelpLink: Boolean,
    val mode: AppMode = AppMode.AUTO_SKIP,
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

private class SessionStyle(
    val tone: CardTone,
    @param:DrawableRes val icon: Int?,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
)

private fun sessionStyle(home: HomeState, mode: AppMode): SessionStyle? = when (home) {
    HomeState.NEED_ACCESSIBILITY -> null // SetupSteps
    HomeState.ACCESSIBILITY_NOT_RESPONDING -> SessionStyle(
        CardTone.WARNING, R.drawable.ic_status_error, R.string.accessibility_dead, R.string.accessibility_dead_body,
    )
    HomeState.READY -> SessionStyle(
        CardTone.NEUTRAL, R.drawable.ic_status_off, R.string.session_off, R.string.capture_hint,
    )
    HomeState.STARTING -> SessionStyle(CardTone.NEUTRAL, null, R.string.session_starting, R.string.capture_hint)
    HomeState.AUTO_SKIP_OFF -> SessionStyle(
        CardTone.SUCCESS, R.drawable.ic_status_idle, R.string.session_ready,
        if (mode == AppMode.MUSIC) R.string.session_ready_music_body else R.string.session_ready_body,
    )
    HomeState.AUTO_SKIP_ON -> if (mode == AppMode.MUSIC) {
        SessionStyle(CardTone.SUCCESS, R.drawable.ic_status_idle, R.string.session_on_music, R.string.session_on_music_body)
    } else {
        SessionStyle(CardTone.SUCCESS, R.drawable.ic_status_idle, R.string.session_on, R.string.session_on_body)
    }
    HomeState.CAPTURE_REFUSED -> SessionStyle(
        CardTone.WARNING, R.drawable.ic_status_error, R.string.session_denied, R.string.session_denied_body,
    )
    HomeState.START_FAILED -> SessionStyle(
        CardTone.ERROR, R.drawable.ic_status_error, R.string.session_failed, R.string.session_failed_body,
    )
    HomeState.STOPPED_BY_SYSTEM -> SessionStyle(
        CardTone.WARNING, R.drawable.ic_status_error, R.string.session_stopped, R.string.session_stopped_body,
    )
}

/** Gọi [StatusCard] ở đúng một chỗ: đổi trạng thái là đổi chữ của cùng một thẻ, nên TalkBack đọc lại. */
@Composable
private fun SessionCard(state: SetupUiState, actions: SetupActions) {
    val style = sessionStyle(state.home, state.mode) ?: return
    StatusCard(
        tone = style.tone,
        icon = style.icon,
        title = stringResource(style.title),
        body = stringResource(style.body),
        loading = state.home == HomeState.STARTING,
    ) {
        when (state.home) {
            HomeState.NEED_ACCESSIBILITY -> Unit
            HomeState.ACCESSIBILITY_NOT_RESPONDING -> {
                AppButton(stringResource(R.string.open_a11y), actions.openAccessibility)
                if (state.sharing) StopButton(actions)
            }
            HomeState.READY -> AppButton(stringResource(R.string.start_capture), actions.start)
            HomeState.STARTING -> AppButton(stringResource(R.string.starting_button), onClick = {}, loading = true)
            HomeState.AUTO_SKIP_OFF, HomeState.AUTO_SKIP_ON -> StopButton(actions)
            HomeState.CAPTURE_REFUSED -> AppButton(stringResource(R.string.retry), actions.start)
            HomeState.START_FAILED -> {
                AppButton(stringResource(R.string.retry), actions.start)
                AppButton(stringResource(R.string.open_diagnostics), actions.openDiagnostics, kind = ButtonKind.TEXT)
            }
            HomeState.STOPPED_BY_SYSTEM -> AppButton(stringResource(R.string.restart), actions.start)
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
