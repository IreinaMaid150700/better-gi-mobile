package io.github.ireinamaid150700.skiptale.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.music.MUSIC_DEFAULT_OFFSET_MS
import io.github.ireinamaid150700.skiptale.core.music.MUSIC_OFFSET_MAX_MS
import io.github.ireinamaid150700.skiptale.core.music.MUSIC_OFFSET_MIN_MS
import io.github.ireinamaid150700.skiptale.core.music.MUSIC_OFFSET_STEP_MS
import io.github.ireinamaid150700.skiptale.core.music.MusicLastRun
import io.github.ireinamaid150700.skiptale.core.music.MusicStatusCard
import io.github.ireinamaid150700.skiptale.core.music.MusicWarning
import io.github.ireinamaid150700.skiptale.core.music.clampMusicOffsetMs
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.CardTone
import io.github.ireinamaid150700.skiptale.ui.components.InlineMessage
import io.github.ireinamaid150700.skiptale.ui.components.ScreenColumn
import io.github.ireinamaid150700.skiptale.ui.components.SectionCard
import io.github.ireinamaid150700.skiptale.ui.components.StatusCard
import io.github.ireinamaid150700.skiptale.ui.components.StepNumber
import io.github.ireinamaid150700.skiptale.ui.theme.LocalSkipTaleColors
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * Trang 千音雅集 (đặc tả Designer mục 2). Sáu thẻ theo thứ tự: trạng thái (chỉ khi [modeActive]), Chế độ, Lần chơi gần
 * nhất (chỉ khi [lastRun] khác null), Độ lệch thời điểm chạm, Trước khi chơi, Khi chơi.
 *
 * @param statusCard dòng của thẻ trạng thái, xem [io.github.ireinamaid150700.skiptale.core.music.musicStatusCard].
 * @param offsetMs độ lệch thời điểm chạm đang lưu (ms); [onOffsetChange] nhận giá trị mới, chưa kẹp.
 */
@Composable
fun MusicSection(
    modeActive: Boolean,
    statusCard: MusicStatusCard,
    lastRun: MusicLastRun?,
    offsetMs: Int,
    onUseMode: () -> Unit,
    onOffsetChange: (Int) -> Unit,
    onOpenSetup: () -> Unit,
) {
    ScreenColumn(stringResource(R.string.music_title)) {
        if (modeActive) MusicStatus(statusCard, onOpenSetup)
        ModeCard(active = modeActive, onUse = onUseMode)
        if (lastRun != null) LastRunCard(lastRun)
        OffsetCard(offsetMs, onOffsetChange)
        PreparationCard()
        PlayingCard()
    }
}

private class StatusStyle(
    val tone: CardTone,
    @param:DrawableRes val icon: Int,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
)

private fun statusStyle(card: MusicStatusCard) = when (card) {
    MusicStatusCard.NEED_ACCESSIBILITY ->
        StatusStyle(CardTone.WARNING, R.drawable.ic_status_error, R.string.music_need_a11y_title, R.string.music_need_a11y_body)
    MusicStatusCard.NEED_CAPTURE ->
        StatusStyle(CardTone.WARNING, R.drawable.ic_status_error, R.string.music_need_capture_title, R.string.music_need_capture_body)
    MusicStatusCard.READY ->
        StatusStyle(CardTone.SUCCESS, R.drawable.ic_play_circle, R.string.music_ready_title, R.string.music_ready_body)
    MusicStatusCard.PAUSED ->
        StatusStyle(CardTone.WARNING, R.drawable.ic_status_pause, R.string.music_paused_title, R.string.music_paused_body)
    MusicStatusCard.PLAYING ->
        StatusStyle(CardTone.SUCCESS, R.drawable.ic_music_note, R.string.music_playing_title, R.string.music_playing_body)
}

/** Một [StatusCard] duy nhất, đổi dòng là đổi chữ của cùng thẻ nên trình đọc màn hình đọc lại. */
@Composable
private fun MusicStatus(card: MusicStatusCard, onOpenSetup: () -> Unit) {
    val style = statusStyle(card)
    StatusCard(
        tone = style.tone,
        icon = style.icon,
        title = stringResource(style.title),
        body = stringResource(style.body),
    ) {
        if (card == MusicStatusCard.NEED_ACCESSIBILITY || card == MusicStatusCard.NEED_CAPTURE) {
            AppButton(stringResource(R.string.open_setup), onOpenSetup, kind = ButtonKind.TEXT)
        }
    }
}

@Composable
private fun LastRunCard(run: MusicLastRun) {
    SectionCard(stringResource(R.string.music_last_run_title)) {
        Text(stringResource(R.string.music_last_run_taps, run.tappedNotes), style = MaterialTheme.typography.bodyLarge)
        val warning = when (val w = run.warning) {
            is MusicWarning.GesturesCancelled -> stringResource(R.string.music_cancel_warning, w.count)
            is MusicWarning.PushedToBackground -> stringResource(R.string.music_background_warning)
            null -> null
        }
        if (warning != null) InlineMessage(warning, LocalSkipTaleColors.current.warning)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OffsetCard(offsetMs: Int, onChange: (Int) -> Unit) {
    val title = stringResource(R.string.music_offset_title)
    val value = if (offsetMs == 0) {
        stringResource(R.string.music_offset_zero)
    } else {
        stringResource(R.string.music_offset_signed, offsetMs)
    }
    val state = when {
        offsetMs > 0 -> stringResource(R.string.music_offset_state_later, offsetMs)
        offsetMs < 0 -> stringResource(R.string.music_offset_state_earlier, -offsetMs)
        else -> stringResource(R.string.music_offset_state_zero)
    }
    SectionCard(title, trailing = value) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(clampMusicOffsetMs(offsetMs - MUSIC_OFFSET_STEP_MS)) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.music_offset_earlier_cd))
            }
            Slider(
                value = offsetMs.toFloat(),
                onValueChange = { onChange(clampMusicOffsetMs(it.roundToInt())) },
                modifier = Modifier.weight(1f).semantics {
                    contentDescription = title
                    stateDescription = state
                },
                valueRange = MUSIC_OFFSET_MIN_MS.toFloat()..MUSIC_OFFSET_MAX_MS.toFloat(),
                // -500..500 bước 10 là 101 điểm, tức 99 điểm giữa hai đầu; chấm của từng bước thì không vẽ.
                steps = (MUSIC_OFFSET_MAX_MS - MUSIC_OFFSET_MIN_MS) / MUSIC_OFFSET_STEP_MS - 1,
                track = { SliderDefaults.Track(it, drawStopIndicator = null, drawTick = { _, _ -> }) },
            )
            IconButton(onClick = { onChange(clampMusicOffsetMs(offsetMs + MUSIC_OFFSET_STEP_MS)) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.music_offset_later_cd))
            }
        }
        AppButton(
            text = stringResource(R.string.music_offset_reset, MUSIC_DEFAULT_OFFSET_MS),
            onClick = { onChange(MUSIC_DEFAULT_OFFSET_MS) },
            kind = ButtonKind.TEXT,
        )
        Text(
            text = stringResource(R.string.music_offset_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PreparationCard() {
    SectionCard(stringResource(R.string.music_pre_title)) {
        Text(
            text = stringResource(R.string.music_pre_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Step(1, R.string.music_pre_1, bullets = listOf(
            R.string.music_gesture_1, R.string.music_gesture_2, R.string.music_gesture_3, R.string.music_gesture_4,
        ), tail = R.string.music_pre_1_tail)
        Step(2, R.string.music_pre_2, bullets = listOf(R.string.music_pre_2_a, R.string.music_pre_2_b))
        Step(3, R.string.music_pre_3)
        Step(4, R.string.music_pre_4)
        Step(5, R.string.music_pre_5)
    }
}

@Composable
private fun PlayingCard() {
    SectionCard(stringResource(R.string.music_play_title)) {
        Step(1, R.string.music_play_1)
        Step(2, R.string.music_play_2)
        Step(3, R.string.music_play_3)
        Step(4, R.string.music_play_4)
    }
}

/** Một bước đánh số; [bullets] là các dòng chấm đầu dòng, [tail] là dòng `bodySmall` cuối bước. */
@Composable
private fun Step(number: Int, @StringRes text: Int, bullets: List<Int> = emptyList(), @StringRes tail: Int? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        StepNumber(number)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            bullets.forEach { Bullet(stringResource(it)) }
            if (tail != null) {
                Text(
                    text = stringResource(tail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(start = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text("•", style = MaterialTheme.typography.bodyMedium)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}
