package io.github.ireinamaid150700.skiptale.input

import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.os.Handler
import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.touch.GestureDispatcher
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.core.touch.MultiLaneTouchController
import io.github.ireinamaid150700.skiptale.log.AppLog

/**
 * Dịch [GesturePlan] của [MultiLaneTouchController] sang `GestureDescription` rồi gửi qua Trợ năng. Không có logic riêng:
 * nét mới thành `StrokeDescription(path, startMs, durationMs, willContinue)`, nét nối thành
 * `continueStroke(...)` trên nét gần nhất đã gửi của cùng làn. `path` chỉ có một điểm.
 *
 * Mọi hàm gọi trên luồng của [handler], cũng là luồng của bộ điều khiển; kết quả báo về qua [onResult] trên luồng đó.
 * Khi bộ điều khiển đặt lại trạng thái, gọi [forget] để bỏ các nét đã nhớ.
 */
class AccessibilityLaneDispatcher(
    private val handler: Handler,
    private val onResult: (id: Long, outcome: GestureOutcome) -> Unit,
) : GestureDispatcher {

    /** Nét gần nhất đã gửi của mỗi làn còn giữ. */
    private val last = HashMap<Int, StrokeDescription>()

    override fun dispatch(id: Long, plan: GesturePlan): Boolean {
        val service = SkipTaleAccessibilityService.instance ?: return false
        val created = HashMap<Int, StrokeDescription>()
        val gesture = try {
            val builder = GestureDescription.Builder()
            for (s in plan.strokes) {
                val path = Path().apply { moveTo(s.point.x, s.point.y) }
                val stroke = if (s.continuesPrevious) {
                    val previous = last[s.lane] ?: run {
                        AppLog.w("lane gesture $id: no stroke to continue on lane ${s.lane}")
                        return false
                    }
                    previous.continueStroke(path, s.startMs, s.durationMs, s.willContinue)
                } else {
                    StrokeDescription(path, s.startMs, s.durationMs, s.willContinue)
                }
                builder.addStroke(stroke)
                created[s.lane] = stroke
            }
            builder.build()
        } catch (e: RuntimeException) {
            // IllegalArgumentException / IllegalStateException của Builder và StrokeDescription.
            AppLog.e("lane gesture $id: cannot build", e)
            return false
        }
        val accepted = service.dispatchLaneGesture(gesture, handler) { completed ->
            onResult(id, if (completed) GestureOutcome.COMPLETED else GestureOutcome.CANCELLED)
        }
        if (accepted) {
            for (s in plan.strokes) {
                if (s.willContinue) last[s.lane] = created.getValue(s.lane) else last.remove(s.lane)
            }
        }
        return accepted
    }

    /** Bỏ mọi nét đã nhớ, sau khi bộ điều khiển đặt lại trạng thái. */
    fun forget() = last.clear()
}
