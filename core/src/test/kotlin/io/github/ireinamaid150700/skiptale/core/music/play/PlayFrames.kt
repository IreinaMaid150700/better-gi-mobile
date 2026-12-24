package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.music.FrameSample
import io.github.ireinamaid150700.skiptale.core.music.LaneGeometry
import io.github.ireinamaid150700.skiptale.core.music.LaneLayout
import java.io.DataInputStream
import java.io.EOFException
import java.util.zip.GZIPInputStream

/** Hình học làn của Lần A (khung 2376x1080, lanes.properties của lần đo 2026-12-23 18:20). */
val LAN_A_GEOMETRY = LaneGeometry(LaneLayout(listOf(564, 814, 1063, 1313, 1562, 1812), 909), 2376, 1080)

private const val LANES = 6
private const val NS_PER_MS = 1_000_000L

/** [FrameSample] chỉ có dải giữa của vùng đọc: [zone] là R, G, B theo làn rồi khối (35 khối mỗi làn). */
fun zoneSample(timestampNanos: Long, zone: ByteArray, dotLevel: Int = 245): FrameSample {
    val profile = ByteArray(LANES * LaneGeometry.PROFILE_BLOCKS * 2 * 3)
    for (lane in 0 until LANES) for (block in 0 until LaneGeometry.READ_ZONE_BLOCKS) for (c in 0..2) {
        profile[((lane * LaneGeometry.PROFILE_BLOCKS + block) * 2 + 1) * 3 + c] =
            zone[(lane * LaneGeometry.READ_ZONE_BLOCKS + block) * 3 + c]
    }
    return FrameSample(timestampNanos, IntArray(LANES * 3) { dotLevel }, IntArray(LANES * 3), IntArray(LANES * 3), profile)
}

/**
 * Các lần chụp của Lần A, chỉ phần dải giữa 40 px trong vùng đọc y 509–789 của 6 làn (không có vùng UID), cắt từ
 * `profile.bin.gz` của lần đo 2026-12-23 18:20 (bài Fitness Lesson / Huyền Thoại, chủ chơi tay, khoảng 45 khung game mỗi
 * giây vì bật chèn khung). Giữ nguyên các lần chụp trùng, để test cả bước bỏ khung trùng.
 */
fun lanACaptures(): List<FrameSample> {
    val out = ArrayList<FrameSample>(5100)
    val stream = requireNotNull(object {}.javaClass.getResourceAsStream("/music/lan-a-readzone-rgb.bin.gz")) { "missing Lan A read zone" }
    DataInputStream(GZIPInputStream(stream).buffered()).use { input ->
        var last: ByteArray? = null
        while (true) {
            val ts = try { input.readLong() } catch (_: EOFException) { break }
            val zone = if (input.readByte().toInt() == 1) {
                requireNotNull(last)
            } else {
                ByteArray(LANES * LaneGeometry.READ_ZONE_BLOCKS * 3).also { input.readFully(it) }
            }
            out += zoneSample(ts, zone)
            last = zone
        }
    }
    return out
}

/** Màu khối dùng trong bài tổng hợp. */
object SynthColor {
    val BACKGROUND = intArrayOf(70, 50, 60)
    val YELLOW = intArrayOf(250, 205, 110)
    val PINK = intArrayOf(245, 150, 125)
    val BAR = intArrayOf(205, 90, 40)
    val CREAM = intArrayOf(240, 232, 200)
}

/** Một nốt của bài tổng hợp: nốt nhấn ([tailMs] = null) hoặc nốt giữ từ [arrivalMs] tới [tailMs] (lúc tới vạch). */
data class SynthNote(val lane: Int, val arrivalMs: Double, val tailMs: Double? = null)

/**
 * Bài tổng hợp rơi đều ở tốc độ [speed] (px/ms, khung 1080) trên hình học Lần A: hoa cao [FLOWER_PX], mép dưới ở
 * `909 + 50 − speed × (lúc tới vạch − t)`. Nốt nhấn là hoa vàng; nốt giữ là hai hoa hồng nối bằng thanh.
 * [extra] vẽ thêm lên vùng đọc (chữ, đường nối...).
 */
class SynthSong(
    private val notes: List<SynthNote>,
    private val speed: Double = 0.64,
    private val extra: (tMs: Double, paint: (lane: Int, block: Int, rgb: IntArray) -> Unit) -> Unit = { _, _ -> },
) {
    fun zoneAt(tMs: Double): ByteArray {
        val zone = ByteArray(LANES * LaneGeometry.READ_ZONE_BLOCKS * 3)
        fun paint(lane: Int, block: Int, rgb: IntArray) {
            if (block !in 0 until LaneGeometry.READ_ZONE_BLOCKS) return
            val i = (lane * LaneGeometry.READ_ZONE_BLOCKS + block) * 3
            for (c in 0..2) zone[i + c] = rgb[c].toByte()
        }
        for (lane in 0 until LANES) for (block in 0 until LaneGeometry.READ_ZONE_BLOCKS) paint(lane, block, SynthColor.BACKGROUND)
        fun bottomAt(arrivalMs: Double) = 909 + 50 - speed * (arrivalMs - tMs)
        fun fill(lane: Int, fromY: Double, toY: Double, rgb: IntArray) {
            for (block in 0 until LaneGeometry.READ_ZONE_BLOCKS) {
                val center = 509 + block * 8 + 4
                if (center >= fromY && center < toY) paint(lane, block, rgb)
            }
        }
        for (note in notes) {
            val head = bottomAt(note.arrivalMs)
            if (note.tailMs == null) {
                fill(note.lane, head - FLOWER_PX, head, SynthColor.YELLOW)
            } else {
                val tail = bottomAt(note.tailMs)
                fill(note.lane, tail, head - FLOWER_PX, SynthColor.BAR)
                fill(note.lane, head - FLOWER_PX, head, SynthColor.PINK)
                fill(note.lane, tail - FLOWER_PX, tail, SynthColor.PINK)
            }
        }
        extra(tMs) { lane, block, rgb -> paint(lane, block, rgb) }
        return zone
    }

    /** Các khung từ [fromMs] tới [toMs], cách nhau [frameMs] (mốc ms → ns). */
    fun frames(fromMs: Double, toMs: Double, frameMs: Double = 1000.0 / 60): List<FrameSample> {
        val out = ArrayList<FrameSample>()
        var t = fromMs
        while (t <= toMs) {
            out += zoneSample((t * NS_PER_MS).toLong(), zoneAt(t))
            t += frameMs
        }
        return out
    }

    companion object {
        const val FLOWER_PX = 96.0
    }
}
