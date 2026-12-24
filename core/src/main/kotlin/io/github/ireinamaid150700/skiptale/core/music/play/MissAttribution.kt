package io.github.ireinamaid150700.skiptale.core.music.play

/** Nguyên nhân có thể của một lần trượt (chỉ để chẩn đoán, Tech lead sau log Bài 3, #16). */
enum class MissCause {
    /** Có dòng UNAVOIDABLE hoặc RISKY phía trước trong cùng lượt chạm: "có thể do hủy hệ thống". */
    MAYBE_SYSTEM_CANCEL,

    /** Không có dòng như vậy: "do thời điểm hoặc nhận nốt". */
    TIMING_OR_READING,
}

/** Một dòng luật né có thể làm ColorOS hủy chạm. */
enum class RiskKind { UNAVOIDABLE, RISKY }

/**
 * Lần trượt [missAtNanos] (mốc của tín hiệu trượt) được gắn với dòng [rule] lúc [ruleAtNanos] (cả hai `null` khi không
 * có), nên có nguyên nhân [cause].
 */
data class AttributedMiss(val missAtNanos: Long, val cause: MissCause, val rule: RiskKind?, val ruleAtNanos: Long?)

/**
 * Gắn mỗi lần trượt với dòng UNAVOIDABLE hoặc RISKY gần nhất phía trước, trong cùng lượt chạm (Tech lead sau log Bài 3,
 * #16). ColorOS không gọi `onCancelled`, nên app không biết được lần chạm nào bị hủy; dòng luật né là dấu hiệu duy nhất.
 *
 * Lượt chạm bắt đầu khi một cử chỉ đặt ngón xuống lúc không còn ngón nào giữ, hoặc ở cử chỉ ngắt lượt ([onRunStart]).
 * Tín hiệu trượt (combo giảm, vòng đỏ) tới sau lúc nhấn lẽ ra phải có; vì vậy lượt chạm của lần trượt là lượt đang mở lúc
 * `missAtNanos - lagMs`. Dòng luật né thuộc cùng lượt khi không có lượt nào bắt đầu sau nó và trước mốc đó.
 *
 * @param lagMs độ trễ từ lúc nhấn tới tín hiệu trượt. Lúc nhấn sớm hơn lúc tới vạch 50 ms, vòng đỏ hiện khi nốt qua vạch
 *   một chút, nên mặc định 100 ms; chỉnh lại ở Lần B theo log.
 */
class MissAttribution(private val lagMs: Long = 100) {
    private val runStarts = ArrayList<Long>()
    private val rules = ArrayList<Pair<Long, RiskKind>>()

    fun onRunStart(atNanos: Long) {
        runStarts += atNanos
    }

    fun onRule(atNanos: Long, kind: RiskKind) {
        rules += atNanos to kind
    }

    fun attribute(missAtNanos: Long): AttributedMiss {
        val rule = rules.lastOrNull { it.first <= missAtNanos }
            ?: return AttributedMiss(missAtNanos, MissCause.TIMING_OR_READING, null, null)
        val pressAt = missAtNanos - lagMs * 1_000_000L
        val newerRun = runStarts.any { it > rule.first && it <= pressAt }
        return if (newerRun) {
            AttributedMiss(missAtNanos, MissCause.TIMING_OR_READING, null, null)
        } else {
            AttributedMiss(missAtNanos, MissCause.MAYBE_SYSTEM_CANCEL, rule.second, rule.first)
        }
    }
}
