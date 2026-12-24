package io.github.ireinamaid150700.skiptale.touchtest

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.MAX_LANES
import io.github.ireinamaid150700.skiptale.core.touchtest.Criterion
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionCode
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionStatus
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionUnit
import io.github.ireinamaid150700.skiptale.core.touchtest.DodgeSummary
import io.github.ireinamaid150700.skiptale.core.touchtest.FingerGroup
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.PartStatus
import io.github.ireinamaid150700.skiptale.core.touchtest.TAP_COUNT
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestPart
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestReport
import io.github.ireinamaid150700.skiptale.core.touchtest.UnavoidableCancels
import io.github.ireinamaid150700.skiptale.core.touchtest.Verdict
import io.github.ireinamaid150700.skiptale.ui.components.AppButton
import io.github.ireinamaid150700.skiptale.ui.components.ButtonKind
import io.github.ireinamaid150700.skiptale.ui.components.InlineMessage
import io.github.ireinamaid150700.skiptale.ui.components.cardBorder
import io.github.ireinamaid150700.skiptale.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Thẻ nhận diện khung kết quả cho test. */
internal const val RESULT_PANEL_TAG = "touch_test_result_panel"

/** Thẻ test của dấu ✓ trên chip bài đang chọn: dấu này giấu khỏi cây trợ năng nên test tìm nó bằng thẻ. */
internal const val MODE_CHIP_CHECK_TAG = "touch_test_mode_chip_check"

/** Làn nằm trong khoảng này của chiều rộng, tránh mép màn hình (ColorOS nhận cử chỉ vuốt quay lại ở mép). */
internal const val LANES_LEFT = 0.14f
internal const val LANES_RIGHT = 0.86f

/** Điểm chạm của các làn ở độ cao này; nút và chữ nằm ở phần trên, cách xa. */
internal const val LANE_Y = 0.66f

/** Bán kính vòng tròn làn, dp. */
internal const val LANE_RADIUS_DP = 28

/** Nền các làn bắt đầu ở tỉ lệ này của chiều cao màn; phần đầu màn (tiêu đề, chip, nút) phải nằm trên đó. */
internal const val LANE_AREA_TOP_FRACTION = 0.4f

/**
 * Giao diện màn Thử chạm. 6 làn ngang theo chiều rộng, sáng lên khi bị chạm; nút và chữ ở phần trên.
 * [onLanes] nhận điểm chạm của các làn và [onStopButton] nhận vùng nút Dừng, cả hai theo tọa độ màn hình thật.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TouchTestScreen(
    state: StateFlow<TouchTestState>,
    lit: SnapshotStateList<Boolean>,
    block: StartBlock?,
    mode: TouchTestMode,
    onMode: (TouchTestMode) -> Unit,
    onLanes: (List<LanePoint>) -> Unit,
    onStopButton: (Rect) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onClose: () -> Unit,
) {
    val current by state.collectAsState()
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val laneRadius = with(LocalDensity.current) { LANE_RADIUS_DP.dp.toPx() }
    Surface(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val loc = IntArray(2).also { view.getLocationOnScreen(it) }
                val origin = coords.positionInRoot() + Offset(loc[0].toFloat(), loc[1].toFloat())
                val w = coords.size.width.toFloat()
                val h = coords.size.height.toFloat()
                onLanes(laneCenters(w, h).map { LanePoint(origin.x + it.x, origin.y + it.y) })
            },
        color = colors.surface,
        contentColor = colors.onSurface,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centers = laneCenters(size.width, size.height)
            val laneWidth = size.width * (LANES_RIGHT - LANES_LEFT) / MAX_LANES
            centers.forEachIndexed { i, c ->
                val on = lit.getOrElse(i) { false }
                drawRect(
                    color = if (on) colors.primaryContainer else colors.surfaceContainer,
                    topLeft = Offset(c.x - laneWidth / 2 + 4f, size.height * LANE_AREA_TOP_FRACTION),
                    size = androidx.compose.ui.geometry.Size(laneWidth - 8f, size.height * (1f - LANE_AREA_TOP_FRACTION)),
                )
                if (on) {
                    drawCircle(colors.primary, laneRadius, c)
                } else {
                    drawCircle(colors.outline, laneRadius, c, style = Stroke(width = 3f))
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Row(
                // Lề an toàn của hệ thống (vết cắt màn hình, thanh hệ thống nếu hiện) là phần cộng thêm vào đệm 24 dp và 8 dp
                // của header, không thay cho đệm đó. Chỉ header chịu lề ngang: khung kết quả bên dưới phải thẳng với làn,
                // mà làn tính theo cả chiều rộng màn.
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                    .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
                verticalAlignment = Alignment.Top,
            ) {
                val choosing = current is TouchTestState.Idle || current is TouchTestState.Finished
                // Có dòng đỏ thì không cách giữa hàng chip và dòng đỏ (hàng chip đã có đệm vùng chạm 48 dp), để dòng đỏ xuống
                // 2 dòng cùng nút chữ vẫn kết thúc không quá mép trên vùng làn.
                val showsRedLine = block != null && choosing
                val gap = if (showsRedLine) 0.dp else Spacing.sm
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                    FlowRow(
                        Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.touch_test_title), style = MaterialTheme.typography.titleLarge)
                        if (choosing) {
                            for (m in TouchTestMode.entries) {
                                ModeChip(modeLabel(m), selected = mode == m, onClick = { onMode(m) })
                            }
                        }
                    }
                    // Có dòng đỏ thì ẩn lời giới thiệu để phần đầu không lấn xuống vùng làn.
                    if (!showsRedLine) StatusText(current, mode)
                    when (block) {
                        // Dòng đỏ và nút liền nhau (không cách), để cả cụm nằm trên vùng làn ở cỡ chữ 130%.
                        StartBlock.ACCESSIBILITY -> Column {
                            InlineMessage(stringResource(R.string.touch_test_need_a11y))
                            // Cần nút ôm chữ và căn trái cùng dòng đỏ; AppButton rộng hết cột và căn giữa chữ nên không hợp ở đây.
                            // Đệm đầu bằng 0 để chữ thẳng hàng với tiêu đề và dòng đỏ (Spacing.xl từ mép), vẫn cao tối thiểu 48 dp.
                            TextButton(
                                onClick = onOpenAccessibility,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(start = 0.dp, top = Spacing.sm, end = Spacing.md, bottom = Spacing.sm),
                            ) {
                                Text(stringResource(R.string.touch_test_need_a11y_action))
                            }
                        }
                        StartBlock.AUTOSKIP -> InlineMessage(stringResource(R.string.touch_test_autoskip_busy))
                        null -> Unit
                    }
                }
                Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    val running = current is TouchTestState.Starting || current is TouchTestState.Running
                    when {
                        running -> AppButton(
                            stringResource(R.string.touch_test_stop),
                            onStop,
                            modifier = Modifier.onGloballyPositioned { c ->
                                val loc = IntArray(2).also { view.getLocationOnScreen(it) }
                                onStopButton(c.boundsInRoot().translate(loc[0].toFloat(), loc[1].toFloat()))
                            },
                            kind = ButtonKind.OUTLINED,
                        )
                        current is TouchTestState.Scoring -> AppButton(stringResource(R.string.touch_test_scoring), {}, loading = true)
                        else -> {
                            AppButton(
                                stringResource(if (current is TouchTestState.Finished) R.string.touch_test_again else R.string.touch_test_start),
                                onStart,
                            )
                            AppButton(stringResource(R.string.touch_test_close), onClose, kind = ButtonKind.TEXT)
                        }
                    }
                }
            }
            val finished = current as? TouchTestState.Finished
            if (finished != null) {
                Spacer(Modifier.height(Spacing.sm))
                Surface(
                    Modifier
                        .weight(1f)
                        // Rộng đúng bằng vùng làn (làn đối xứng hai bên), để nền làn không lộ ra hai bên khung.
                        .fillMaxWidth(LANES_RIGHT - LANES_LEFT)
                        .align(Alignment.CenterHorizontally)
                        .testTag(RESULT_PANEL_TAG)
                        // Theo chiều dọc vẫn tôn trọng lề an toàn dưới.
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                        .padding(bottom = Spacing.lg),
                    shape = MaterialTheme.shapes.large,
                    tonalElevation = 3.dp,
                    shadowElevation = 3.dp,
                ) {
                    ResultPanel(finished)
                }
            }
        }
    }
}

/** Tâm 6 làn trong khung rộng [w], cao [h]. */
private fun laneCenters(w: Float, h: Float): List<Offset> {
    val left = w * LANES_LEFT
    val laneWidth = w * (LANES_RIGHT - LANES_LEFT) / MAX_LANES
    return (0 until MAX_LANES).map { Offset(left + laneWidth * (it + 0.5f), h * LANE_Y) }
}

@StringRes
internal fun modeLabel(mode: TouchTestMode): Int = when (mode) {
    TouchTestMode.TAPS_AND_RANDOM -> R.string.touch_test_mode_taps_random
    TouchTestMode.GAME -> R.string.touch_test_mode_game
}

@Composable
private fun StatusText(state: TouchTestState, mode: TouchTestMode) {
    val style = MaterialTheme.typography.bodyLarge
    when (state) {
        TouchTestState.Idle, is TouchTestState.Finished -> Text(
            stringResource(if (mode == TouchTestMode.GAME) R.string.touch_test_intro_game else R.string.touch_test_intro),
            style = style,
        )
        is TouchTestState.Starting -> {
            var now by remember { mutableLongStateOf(android.os.SystemClock.uptimeMillis()) }
            LaunchedEffect(state) {
                while (true) {
                    now = android.os.SystemClock.uptimeMillis()
                    delay(200)
                }
            }
            val seconds = ceil((state.untilUptimeMs - now).coerceAtLeast(0) / 1000.0).toInt()
            Text(stringResource(R.string.touch_test_starting, seconds), style = style)
        }
        is TouchTestState.Running -> {
            val p = state.progress
            val line = when (p.part) {
                TouchTestPart.TAPS -> stringResource(R.string.touch_test_taps_progress, (p.doneChanges + 1) / 2, TAP_COUNT)
                TouchTestPart.RANDOM -> stringResource(
                    R.string.touch_test_random_progress,
                    minutesCeil(p.remainingMs),
                )
                TouchTestPart.GAME -> stringResource(R.string.touch_test_game_progress, minutesCeil(p.remainingMs))
            }
            Text(line, style = style)
            if (!isLastPart(mode, p.part)) {
                Text(stringResource(R.string.touch_test_total_remaining, minutesCeil(p.remainingMs)), style = MaterialTheme.typography.bodyMedium)
            }
        }
        TouchTestState.Scoring -> Text(stringResource(R.string.touch_test_scoring), style = style)
    }
}

/** Bài [part] là bài cuối của chế độ [mode]: dòng của bài đó đã nói số phút còn lại, nên ẩn dòng tổng. */
internal fun isLastPart(mode: TouchTestMode, part: TouchTestPart): Boolean = mode.parts.last() == part

private fun minutesCeil(ms: Long): Int = ceil(ms / 60_000.0).toInt()

/**
 * Dòng đỏ "hệ thống đã giành chạm" chỉ hiện khi có lần hủy ở chỗ app tưởng là né được; lần hủy giải thích được đã có ở
 * dòng "Hủy do hệ thống", nên dòng đỏ không bao giờ nằm dưới tiêu đề Đạt vì những lần đó.
 */
internal fun showSystemCanceledWarning(report: TouchTestReport): Boolean = (report.systemCancelsWithoutUnavoidable ?: 0) > 0

@Composable
private fun ResultPanel(finished: TouchTestState.Finished) {
    val report = finished.report
    Column(
        Modifier.padding(Spacing.lg).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        val (title, body) = when (report.verdict) {
            Verdict.PASSED_ON_TEST_SCREEN -> stringResource(R.string.touch_test_passed) to stringResource(R.string.touch_test_passed_body)
            Verdict.FAILED -> stringResource(R.string.touch_test_failed) to stringResource(R.string.touch_test_failed_body)
            Verdict.INVALID -> stringResource(R.string.touch_test_invalid) to stringResource(
                R.string.touch_test_invalid_body,
                stringResource(reasonLabel(report.invalidReason)),
            )
        }
        if (showSystemCanceledWarning(report)) {
            Text(
                stringResource(R.string.touch_test_system_canceled, report.systemCancelsWithoutUnavoidable ?: 0),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodyMedium)
        report.dodge?.let { DodgeLines(it, report.verdict, dodgeCancelsIsError(report)) }
        // Số lần hệ thống hủy ở chỗ app tưởng là né được đã có ở hàng quyết định của Bài 3 và ở dòng "Hủy do hệ thống".
        val (deciding, reference) = splitCriteria(report.criteria.filter { it.code != CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE })
        val scored = report.verdict != Verdict.INVALID
        if (!scored) {
            Text(
                stringResource(R.string.touch_test_unscored_header),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        deciding.forEach { CriterionRow(it, scored) }
        val unavoidable = report.dodge?.unavoidableCancels.orEmpty()
        if (reference.isNotEmpty() || unavoidable.isNotEmpty()) {
            Text(
                // Lần chạy không hợp lệ đã có tiêu đề "không tính" ở nhóm trên, nhóm này không nhắc lại.
                stringResource(if (scored) R.string.touch_test_reference_header else R.string.touch_test_reference_header_unscored),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
            reference.forEach { CriterionRow(it, scored) }
            unavoidable.forEach { UnavoidableCancelsRow(it) }
        }
        Text(
            stringResource(if (finished.logFile != null) R.string.touch_test_log_saved else R.string.touch_test_log_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Chữ của dòng luật né: lần chạy [Verdict.INVALID] bị gián đoạn nên luật né không được tính, kể cả khi tiêu chí đang đạt. */
@StringRes
internal fun dodgeStatusLabel(dodge: DodgeSummary, verdict: Verdict): Int = when {
    verdict == Verdict.INVALID -> R.string.touch_test_dodge_not_scored
    dodge.status == PartStatus.PASSED -> R.string.touch_test_dodge_passed
    dodge.status == PartStatus.FAILED -> R.string.touch_test_dodge_failed
    else -> R.string.touch_test_dodge_not_run
}

/**
 * Dòng "Hủy do hệ thống" chỉ đỏ khi hàng quyết định tương ứng ([CriterionCode.GAME_UNEXPLAINED_CANCELS]) hiện ✗, tức lần chạy
 * hợp lệ và tiêu chí trượt; ngược lại màu thường.
 */
internal fun dodgeCancelsIsError(report: TouchTestReport): Boolean = report.verdict != Verdict.INVALID &&
    report.criteria.any { it.code == CriterionCode.GAME_UNEXPLAINED_CANCELS && it.status == CriterionStatus.FAILED }

/** Hai dòng tóm tắt luật né của Bài 3: kết quả và số lần hủy do hệ thống. */
@Composable
private fun DodgeLines(dodge: DodgeSummary, verdict: Verdict, cancelsIsError: Boolean) {
    val style = MaterialTheme.typography.bodyMedium
    Text(stringResource(dodgeStatusLabel(dodge, verdict)), style = style, fontWeight = FontWeight.SemiBold)
    if (dodge.status == PartStatus.NOT_RUN) return
    when {
        dodge.cancelEvents == 0 -> Text(stringResource(R.string.touch_test_dodge_cancels_none), style = style)
        dodge.unexplainedCancels == 0 ->
            Text(stringResource(R.string.touch_test_dodge_cancels_explained, dodge.cancelEvents), style = style)
        else -> Text(
            stringResource(R.string.touch_test_dodge_cancels_unexplained, dodge.cancelEvents, dodge.unexplainedCancels),
            style = style,
            color = if (cancelsIsError) MaterialTheme.colorScheme.error else Color.Unspecified,
        )
    }
}

/** Tách [criteria] thành nhóm quyết định (đạt, trượt, chưa chạy) và nhóm tham khảo (INFO), giữ thứ tự. */
internal fun splitCriteria(criteria: List<Criterion>): Pair<List<Criterion>, List<Criterion>> =
    criteria.partition { it.status != CriterionStatus.INFO }

/** Bề rộng ô dấu ✓/✗/·/–, cố định để chữ nhãn của mọi dòng thẳng hàng. */
private val MARK_CELL_WIDTH = 20.dp

/** Ô dấu ✓/✗/·/– rộng cố định để chữ nhãn các dòng thẳng hàng. */
@Composable
private fun MarkCell(mark: String, color: Color) {
    Box(Modifier.width(MARK_CELL_WIDTH), contentAlignment = Alignment.Center) {
        Text(mark, color = color, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

/** Giá trị `x/y (z%)` của tỉ lệ hủy sau lần không né được; không có lần nào thì chỉ `0/0`. */
internal fun cancelRateText(context: Context, u: UnavoidableCancels): String =
    if (u.cases == 0) context.getString(R.string.touch_test_rate_none)
    else context.getString(R.string.touch_test_rate, u.cancelled, u.cases, (u.cancelled * 100.0 / u.cases).roundToInt())

@Composable
private fun UnavoidableCancelsRow(u: UnavoidableCancels) {
    val label = when (u.fingers) {
        FingerGroup.THREE -> R.string.touch_test_unavoidable_cancels_three
        FingerGroup.FOUR_PLUS -> R.string.touch_test_unavoidable_cancels_four_plus
    }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        MarkCell("·", color)
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(cancelRateText(LocalContext.current, u), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Chip chọn bài. Tự dựng thay `FilterChip` để chỉ có một đích chạm: `FilterChip` có `onClick` riêng,
 * thêm `selectable` lên nó sẽ thành hai đích (hai điểm focus, gợn sóng không theo hình chip).
 * Ở đây chỉ có một `selectable` vai trò RadioButton nằm trong `Surface` có hình chip nên gợn sóng bị cắt theo hình.
 * Dấu ✓ chỉ để nhìn (trạng thái chọn không dựa riêng vào màu): giấu khỏi cây trợ năng vì Selected đã làm TalkBack đọc
 * "đã chọn", để chữ gộp của chip chỉ còn tên bài.
 */
@Composable
private fun ModeChip(@StringRes label: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = FilterChipDefaults.shape,
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        border = if (selected) null else cardBorder(),
        modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
        Row(
            Modifier
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 32.dp)
                // Như FilterChip: có dấu ✓ đầu thì cách trái 8 dp, không có thì 16 dp; cách phải luôn 16 dp.
                .padding(start = if (selected) Spacing.sm else Spacing.lg, end = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Text(
                    "✓",
                    Modifier.clearAndSetSemantics { testTag = MODE_CHIP_CHECK_TAG },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSecondaryContainer,
                )
            }
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CriterionRow(c: Criterion, scored: Boolean) {
    val colors = MaterialTheme.colorScheme
    // Lần chạy không hợp lệ: số đo chỉ để xem, không đạt hay trượt, kể cả hàng chưa chạy.
    val (mark, color) = if (!scored) {
        "·" to colors.onSurfaceVariant
    } else {
        when (c.status) {
            CriterionStatus.PASSED -> "✓" to colors.primary
            CriterionStatus.FAILED -> "✗" to colors.error
            CriterionStatus.INFO -> "·" to colors.onSurfaceVariant
            CriterionStatus.NOT_RUN -> "–" to colors.onSurfaceVariant
        }
    }
    val value = when (c.status) {
        CriterionStatus.NOT_RUN -> stringResource(R.string.touch_test_not_run)
        else -> buildString {
            append(format(c.measured, c.unit))
            if (c.status != CriterionStatus.INFO && c.threshold != null) {
                append(" (").append(stringResource(R.string.touch_test_limit, format(c.threshold, c.unit))).append(')')
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        MarkCell(mark, color)
        Text(stringResource(criterionLabel(c)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = if (scored && c.status == CriterionStatus.FAILED) colors.error else colors.onSurface)
    }
}

/** Số thập phân trên màn dùng dấu phẩy kiểu tiếng Việt; CSV vẫn dùng dấu chấm. */
internal fun decimal(value: Double, digits: Int): String = String.format(VIETNAMESE, "%.${digits}f", value)

/** Ngôn ngữ của số thập phân trên màn (dấu phẩy). */
private val VIETNAMESE: Locale = Locale.forLanguageTag("vi")

@Composable
private fun format(value: Double?, unit: CriterionUnit): String = when {
    value == null -> "–"
    unit == CriterionUnit.COUNT -> value.roundToInt().toString()
    unit == CriterionUnit.MS -> stringResource(R.string.touch_test_value_ms, decimal(value, 1))
    else -> stringResource(R.string.touch_test_value_per_minute, decimal(value, 2))
}

@StringRes
internal fun reasonLabel(reason: InvalidReason?): Int = when (reason) {
    InvalidReason.HAND_TOUCH, null -> R.string.touch_test_reason_hand
    InvalidReason.ACCESSIBILITY_OFF -> R.string.touch_test_reason_a11y
    InvalidReason.SCREEN_OFF -> R.string.touch_test_reason_screen
    InvalidReason.INCOMING_CALL -> R.string.touch_test_reason_call
    InvalidReason.FOCUS_LOST -> R.string.touch_test_reason_focus_lost
    InvalidReason.BACKGROUND -> R.string.touch_test_reason_background
    InvalidReason.RECREATED -> R.string.touch_test_reason_recreated
    InvalidReason.USER_STOPPED -> R.string.touch_test_reason_stopped
}

@StringRes
internal fun criterionLabel(c: Criterion): Int = when (c.code) {
    CriterionCode.TAPS_ALL_RECEIVED -> R.string.crit_taps_all_received
    CriterionCode.TAPS_PRESS_P95_MINUS_P50 -> R.string.crit_taps_press_p95_p50
    CriterionCode.TAPS_PRESS_P99_MINUS_P50 -> R.string.crit_taps_press_p99_p50
    CriterionCode.TAPS_PRESS_P95 -> R.string.crit_taps_press_p95
    CriterionCode.TAPS_RELEASE_P95_MINUS_P50 -> R.string.crit_taps_release_p95_p50
    CriterionCode.TAPS_RELEASE_P99_MINUS_P50 -> R.string.crit_taps_release_p99_p50
    CriterionCode.TAPS_RELEASE_P95 -> R.string.crit_taps_release_p95
    CriterionCode.TAPS_MAX_LATENCY -> R.string.crit_taps_max
    CriterionCode.TAPS_SLOW_COUNT -> R.string.crit_taps_slow
    CriterionCode.RANDOM_NO_CANCELLED_GESTURES -> R.string.crit_random_cancelled
    CriterionCode.RANDOM_NO_CANCEL_EVENTS -> R.string.crit_random_cancel_events
    CriterionCode.RANDOM_ORDER_MATCHES -> R.string.crit_random_order
    CriterionCode.RANDOM_CANCELS_PER_MINUTE -> R.string.crit_random_cancels_per_minute
    CriterionCode.RANDOM_CANCEL_EVENTS_PER_MINUTE -> R.string.crit_random_cancel_events_per_minute
    CriterionCode.RANDOM_RUN_BREAKS_PER_MINUTE -> R.string.crit_random_run_breaks_per_minute
    CriterionCode.RANDOM_HOLD_DEVIATION_P50 -> R.string.crit_random_hold_p50
    CriterionCode.RANDOM_HOLD_DEVIATION_P95 -> R.string.crit_random_hold_p95
    CriterionCode.RANDOM_HOLD_DEVIATION_MAX -> R.string.crit_random_hold_max
    CriterionCode.ANOMALY_OFF_LANE -> R.string.crit_off_lane
    CriterionCode.ANOMALY_EXTRA_POINTERS -> R.string.crit_extra_pointers
    CriterionCode.ANOMALY_UNEXPECTED_DOWN -> R.string.crit_unexpected_down
    CriterionCode.RANDOM_DROPPED -> R.string.crit_random_dropped
    CriterionCode.GAME_UNEXPLAINED_CANCELS -> R.string.crit_game_unexplained_cancels
    CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES -> R.string.crit_game_unexplained_cancelled
    CriterionCode.GAME_REJECTED_GESTURES -> R.string.crit_game_rejected
    CriterionCode.GAME_MAX_APP_POINTER_ID -> R.string.crit_game_max_app_pointer_id
    CriterionCode.GAME_CANCELLED_GESTURES -> R.string.crit_game_cancelled
    CriterionCode.GAME_CANCEL_EVENTS -> R.string.crit_game_cancel_events
    CriterionCode.GAME_ORDER_MATCHES -> R.string.crit_game_order
    CriterionCode.GAME_EARLY_RELEASES -> R.string.crit_game_early_releases
    CriterionCode.GAME_UNAVOIDABLE -> R.string.crit_game_unavoidable
    CriterionCode.GAME_DROPPED -> R.string.crit_game_dropped
    CriterionCode.GAME_DELAYED -> R.string.crit_game_delayed
    CriterionCode.GAME_MAX_DELAY_MS -> R.string.crit_game_max_delay
    CriterionCode.GAME_MAX_SHORT_OF_MIN_MS -> R.string.crit_game_max_short_of_min
    CriterionCode.GAME_RUN_BREAKS -> R.string.crit_game_run_breaks
    CriterionCode.GAME_CANCEL_EVENTS_PER_MINUTE -> R.string.crit_game_cancel_events_per_minute
    CriterionCode.GAME_PRESSES_LOST_IN_SHADOW -> R.string.crit_game_presses_lost_in_shadow
    CriterionCode.RUN_MAX_NEW_PRESSES -> R.string.crit_run_max_new_presses
    CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE -> R.string.crit_system_cancels_without_unavoidable
    CriterionCode.PART_NOT_RUN -> when (c.part) {
        TouchTestPart.RANDOM -> R.string.crit_random_not_run
        TouchTestPart.GAME -> R.string.crit_game_not_run
        TouchTestPart.TAPS, null -> R.string.crit_taps_not_run
    }
}
