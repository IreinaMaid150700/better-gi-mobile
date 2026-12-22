package io.github.ireinamaid150700.skiptale.core.engine

import java.text.Normalizer
import java.util.Locale

/**
 * Danh sách loại trừ khi tự nhặt đồ (lọc bằng OCR tên dòng tương tác), tham khảo cơ chế blacklist của BetterGI.
 *
 * Mọi chuỗi được chuẩn hóa bỏ dấu tiếng Việt và viết thường để khớp ổn định kể cả khi OCR đọc thiếu dấu.
 * Không chặn "Điều tra" hay "Mở rương".
 */
object PickupBlacklist {
    val DEFAULT_KEYWORDS: List<String> = listOf(
        // Chế tạo, nấu nướng, rèn, ấm trần ca
        "nau nuong",
        "cook",
        "dai ghep",
        "crafting",
        "ban che tao",
        "che tao",
        "ren",
        "forge",
        "am tran ca",
        "serenitea",
        // Dịch chuyển, tượng, cây cổ thụ, hoa địa mạch
        "diem dich chuyen",
        "teleport",
        "tuong that thien",
        "statue of the seven",
        "hoa dia mach",
        "ley line",
        "cay co thu",
        "than thu",
        // Cơ chế, giải đố, khiêu chiến, bí cảnh (kết hợp cùng lọc icon bánh răng)
        "dat lai",
        "khoi dong",
        "khieu chien",
        "challenge",
        "thap sang",
        "mo cua",
        "dong cua",
        "vao bi canh",
        "kham pha bi canh",
        "kich hoat",
        "giai phong",
        // Nói chuyện NPC, đọc sách/biển báo, ngồi/nghỉ
        "noi chuyen",
        "talk",
        "doc",
        "ngoi",
        "nghi ngoi",
        "bang thong bao",
        "uy thac",
    )

    private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val whitespace = Regex("\\s+")

    /** Chuẩn hóa chuỗi: bỏ dấu tiếng Việt, đổi `đ/Đ` thành `d`, viết thường và gom khoảng trắng. */
    fun normalize(raw: String): String {
        val replaced = raw.replace('đ', 'd').replace('Đ', 'D')
        val decomposed = Normalizer.normalize(replaced, Normalizer.Form.NFD)
        return combiningMarks.replace(decomposed, "")
            .lowercase(Locale.ROOT)
            .replace(whitespace, " ")
            .trim()
    }

    /** Trả `true` nếu [ocrText] chứa bất kỳ từ khóa nào trong [DEFAULT_KEYWORDS] hoặc [customBlacklist]. */
    fun isBlocked(ocrText: String, customBlacklist: String = ""): Boolean {
        val text = normalize(ocrText)
        if (text.isEmpty()) return false
        if (DEFAULT_KEYWORDS.any { text.contains(it) }) return true
        if (customBlacklist.isBlank()) return false
        return matchesAnyLine(text, customBlacklist)
    }

    /**
     * Quyết định có bỏ qua dòng có chữ [ocrText] theo [mode] hay không:
     * - [PickupFilterMode.BLACKLIST]: bỏ qua khi nằm trong [DEFAULT_KEYWORDS] hoặc [customBlacklist].
     * - [PickupFilterMode.WHITELIST]: chỉ cho phép khi nằm trong [customWhitelist] (ngược lại bỏ qua).
     */
    fun shouldSkip(
        ocrText: String,
        mode: PickupFilterMode,
        customBlacklist: String = "",
        customWhitelist: String = "",
    ): Boolean = when (mode) {
        PickupFilterMode.BLACKLIST -> isBlocked(ocrText, customBlacklist)
        PickupFilterMode.WHITELIST -> {
            val text = normalize(ocrText)
            text.isEmpty() || !matchesAnyLine(text, customWhitelist)
        }
    }

    private fun matchesAnyLine(normalizedText: String, lines: String): Boolean =
        lines.lineSequence()
            .map(::normalize)
            .filter { it.length >= 2 }
            .any { normalizedText.contains(it) }
}
