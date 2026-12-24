package io.github.ireinamaid150700.skiptale.music

import io.github.ireinamaid150700.skiptale.core.diag.UidMask
import io.github.ireinamaid150700.skiptale.core.music.ComboReading
import io.github.ireinamaid150700.skiptale.core.music.MissSignal
import io.github.ireinamaid150700.skiptale.core.music.RgbaFrame
import io.github.ireinamaid150700.skiptale.core.music.play.AttributedMiss
import io.github.ireinamaid150700.skiptale.core.music.play.BreakCheck
import io.github.ireinamaid150700.skiptale.core.music.play.BreakDecision
import io.github.ireinamaid150700.skiptale.core.music.play.NoteRow
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.log.AppLog
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.BufferedWriter
import java.io.File
import java.util.Locale
import java.util.Properties
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Ghi log của một lần tự chơi vào [dir] (kế hoạch #13, mục "Log của mỗi lần chơi"). Mọi lần ghi xếp hàng trên một luồng
 * ghi riêng, nên gọi được từ luồng khung và luồng chạm mà không chặn chúng. Lỗi ghi chỉ được đếm và ghi vào log của app,
 * không bao giờ làm dừng lần chơi.
 *
 * File trong thư mục lần chơi. Mốc giờ tính bằng ns theo `System.nanoTime`, cùng đồng hồ với mốc khung và lệnh chạm:
 * - `events.log`: mỗi dòng một mốc ns và một sự kiện (bắt đầu, làn, tạm dừng, chơi tiếp, Toast, cảnh báo, điều bất thường của
 *   luật nhận nốt, tốc độ rơi đổi, dừng).
 * - `frames.csv`: mỗi khung đã xử lý một dòng, gồm mốc khung, lúc nhận, thời gian xử lý, khung trùng, có hoa trong vùng đọc,
 *   số combo đọc được.
 * - `touches.csv`: nhật ký chạm, gồm mọi sự kiện của bộ điều khiển chạm.
 * - `misses.csv`: tín hiệu trượt (combo giảm, vòng đỏ) kèm nguyên nhân có thể ([AttributedMiss]). `t_ns` là mốc khung đầu
 *   tiên thấy tín hiệu, `combo_zero_t_ns` là mốc khung thấy combo về 0 (khi combo giảm về 0 hay ẩn), `reported_t_ns` là mốc
 *   khung xác nhận tín hiệu (combo cần hai khung giống nhau).
 * - `notes.csv` và `breaks.csv`: ghi lúc kết thúc. Mỗi nốt một dòng, kèm lệnh nhấn và nhả của nó. Mỗi quyết định ngắt thử
 *   và mỗi lần ngắt đã giao cũng một dòng; dòng lần ngắt kèm lúc đuôi tới vạch và số vòng đỏ cùng làn, số lần combo giảm từ
 *   lúc ngắt tới đuôi + 200 ms ([BreakCheck]).
 * - `summary.properties`: ghi lúc kết thúc.
 * - Khung màn kết quả (`result-off±N.png`): khung đầy đủ lúc chủ chạm dừng, đã che UID.
 *
 * Mỗi lần chơi có thể có nhiều đoạn (tạm dừng rồi chơi tiếp). Cột `segment` (đếm từ 1) cho biết dòng thuộc đoạn nào, vì
 * mã nốt và mã lệnh đếm lại từ 1 ở mỗi đoạn.
 */
internal class PlayRecorder(val dir: File) {

    private val io: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "music-play-log") }

    // Chỉ dùng trên luồng ghi.
    private val events = writer(EVENTS, null)
    private val frames = writer(FRAMES, "segment,frame,t_ns,received_ns,processing_ns,duplicate,in_zone,combo,speed,speed_source")
    private val touches = writer(TOUCHES, "segment,t_ns,event,id,detail")
    private val misses = writer(MISSES, MISSES_HEADER)
    private var writeErrors = 0

    @Volatile
    private var closed = false

    private fun writer(name: String, header: String?): BufferedWriter? = try {
        if (!dir.isDirectory && !dir.mkdirs()) throw java.io.IOException("cannot create $dir")
        File(dir, name).bufferedWriter().also { if (header != null) it.appendLine(header) }
    } catch (e: Exception) {
        AppLog.e("music play log: cannot open $name", e)
        null
    }

    private fun submit(job: () -> Unit) {
        if (closed) return
        try {
            io.execute {
                try {
                    job()
                } catch (e: Exception) {
                    writeErrors++
                    runCatching { AppLog.e("music play log write failed", e) }
                }
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            Unit // đã đóng
        }
    }

    fun event(atNanos: Long, text: String) = submit { events?.appendLine("$atNanos $text") }

    fun frame(
        segment: Int,
        index: Int,
        timestampNanos: Long,
        receivedNanos: Long,
        processingNanos: Long,
        duplicate: Boolean,
        inZone: Boolean,
        combo: ComboReading?,
        speed: Double?,
        speedSource: String?,
    ) = submit {
        frames?.appendLine(
            "$segment,$index,$timestampNanos,$receivedNanos,$processingNanos,${duplicate.bit()},${inZone.bit()}," +
                "${comboText(combo)},${speed?.let { String.format(Locale.ROOT, "%.4f", it) } ?: ""},${speedSource ?: ""}",
        )
    }

    fun controller(segment: Int, e: ControllerEvent) = submit {
        val (kind, id, detail) = describe(e)
        touches?.appendLine("$segment,${e.atNanos},$kind,${id ?: ""},$detail")
    }

    /** Tín hiệu trượt [signal] được báo ở khung [reportedNanos], kèm nguyên nhân có thể [attributed]. */
    fun miss(segment: Int, signal: MissSignal, reportedNanos: Long, attributed: AttributedMiss) = submit {
        misses?.appendLine(missLine(segment, signal, reportedNanos, attributed))
    }

    /**
     * Chép khung [frame] ngay trên luồng gọi (khung còn mở), rồi ghi ra `name` trên luồng ghi sau khi che UID. Chỉ dùng
     * cho khung màn kết quả: khung này không bao giờ vào repo hay làm dữ liệu test.
     */
    fun resultFrame(frame: RgbaFrame, name: String) {
        if (closed) return
        val bytes = ByteArray(frame.width * frame.height * 4)
        val view = frame.pixels.duplicate()
        for (y in 0 until frame.height) {
            view.position(y * frame.rowStride)
            view.get(bytes, y * frame.width * 4, frame.width * 4)
        }
        val width = frame.width
        val height = frame.height
        submit { writeMaskedPng(bytes, width, height, File(dir, name)) }
    }

    /**
     * Ghi `notes.csv`, `breaks.csv` và `summary.properties`, đóng mọi file rồi dừng luồng ghi. Chờ tối đa [timeoutMs];
     * trả `false` khi chưa ghi xong trong thời gian đó (phần đã xếp hàng vẫn được ghi tiếp trên luồng ghi).
     */
    fun finish(
        rows: List<Pair<Int, NoteRow>>,
        breakChecks: List<Pair<Int, BreakCheck>>,
        breakDecisions: List<Pair<Int, BreakDecision>>,
        summary: Map<String, String>,
        timeoutMs: Long = FINISH_TIMEOUT_MS,
    ): Boolean {
        submit {
            File(dir, NOTES).bufferedWriter().use { out ->
                out.appendLine(NOTES_HEADER)
                rows.forEach { (segment, row) -> out.appendLine(noteLine(segment, row)) }
            }
            File(dir, BREAKS).bufferedWriter().use { out ->
                out.appendLine(BREAKS_HEADER)
                breakDecisions.forEach { (segment, d) ->
                    out.appendLine("decision,$segment,${d.noteId},${d.lane},${d.holdMs},${d.ordinal},${d.outcome.name},${d.atNanos ?: ""},,,,,,,,")
                }
                breakChecks.forEach { (segment, c) ->
                    val r = c.record
                    out.appendLine(
                        "handed,$segment,${r.touch.noteId},${r.touch.lane},,,,${r.touch.atNanos},${r.touch.id}," +
                            "${r.handedNanos ?: ""},${r.actualNanos ?: ""},${r.fate.name}," +
                            "${c.tailArrivalNanos ?: ""},${c.windowEndNanos ?: ""},${c.redRingsSameLane},${c.comboDrops}",
                    )
                }
            }
            listOf(events, frames, touches, misses).forEach { w -> runCatching { w?.close() } }
            val props = Properties()
            summary.forEach { (k, v) -> props.setProperty(k, v) }
            props.setProperty("log.write_errors", writeErrors.toString())
            File(dir, SUMMARY).outputStream().use { props.store(it, "SkipTale music play run") }
        }
        closed = true
        io.shutdown()
        return try {
            io.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun writeMaskedPng(bytes: ByteArray, width: Int, height: Int, file: File) {
        val rgba = Mat(height, width, CvType.CV_8UC4)
        val bgr = Mat()
        val params = MatOfInt(Imgcodecs.IMWRITE_PNG_COMPRESSION, PNG_LEVEL)
        try {
            rgba.put(0, 0, bytes)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            UidMask.apply(bgr)
            if (!Imgcodecs.imwrite(file.absolutePath, bgr, params)) {
                writeErrors++
                AppLog.w("music play log: cannot write ${file.name}")
            }
        } finally {
            params.release()
            rgba.release()
            bgr.release()
        }
    }

    companion object {
        const val EVENTS = "events.log"
        const val FRAMES = "frames.csv"
        const val TOUCHES = "touches.csv"
        const val MISSES = "misses.csv"
        const val NOTES = "notes.csv"
        const val BREAKS = "breaks.csv"
        const val SUMMARY = "summary.properties"
        private const val PNG_LEVEL = 3
        private const val FINISH_TIMEOUT_MS = 5_000L

        const val MISSES_HEADER =
            "segment,t_ns,signal,lane,combo_from,combo_to,combo_zero_t_ns,reported_t_ns,cause,rule,rule_t_ns"

        const val BREAKS_HEADER = "row,segment,note,lane,hold_ms,ordinal,outcome,at_ns,id,handed_ns,actual_ns,fate," +
            "tail_arrival_ns,window_end_ns,red_rings_same_lane,combo_drops"

        /** Một dòng `misses.csv`. */
        fun missLine(segment: Int, signal: MissSignal, reportedNanos: Long, attributed: AttributedMiss): String {
            val row = when (signal) {
                is MissSignal.ComboDropped ->
                    "combo_drop,,${signal.from ?: ""},${signal.to ?: ""},${if (signal.to == 0) signal.atNanos else ""}"
                is MissSignal.RedRing -> "red_ring,${signal.lane},,,"
            }
            return "$segment,${signal.atNanos},$row,$reportedNanos,${attributed.cause.name},${attributed.rule?.name ?: ""}," +
                "${attributed.ruleAtNanos ?: ""}"
        }

        const val NOTES_HEADER = "segment,note,lane,kind,sightings,arrival_ns,slope,bar_seen,first_seen_ns,decided_ns," +
            "press_id,press_action,press_at_ns,press_handed_ns,press_actual_ns,press_fate," +
            "release_id,release_at_ns,release_handed_ns,release_actual_ns,release_fate,early_release_ns"

        /** Một dòng `notes.csv`: nốt, lệnh nhấn (lúc định gửi, lúc giao, lúc gửi thật, kết cục), lệnh nhả, lúc bị nhả sớm. */
        fun noteLine(segment: Int, row: NoteRow): String {
            val n = row.note
            val p = row.press
            val r = row.release
            return listOf(
                segment, n.id, n.lane, n.kind.name, n.sightings, n.arrivalNanos,
                n.slope?.let { String.format(Locale.ROOT, "%.4f", it) } ?: "", n.barSeen.bit(), n.firstSeenNanos, n.decidedNanos,
                p?.touch?.id ?: "", p?.touch?.action?.name ?: "", p?.touch?.atNanos ?: "", p?.handedNanos ?: "",
                p?.actualNanos ?: "", p?.fate?.name ?: "",
                r?.touch?.id ?: "", r?.touch?.atNanos ?: "", r?.handedNanos ?: "", r?.actualNanos ?: "", r?.fate?.name ?: "",
                row.earlyReleaseNanos ?: "",
            ).joinToString(",")
        }

        fun comboText(combo: ComboReading?): String = when (combo) {
            null -> ""
            ComboReading.NoLabel -> "no_label"
            ComboReading.Hidden -> "hidden"
            is ComboReading.Value -> combo.value.toString()
            is ComboReading.Unreadable -> "unreadable${combo.digits}"
        }

        /** Loại, mã cử chỉ và chi tiết (không có dấu phẩy) của một sự kiện bộ điều khiển. */
        fun describe(e: ControllerEvent): Triple<String, Long?, String> = when (e) {
            is ControllerEvent.Sent -> Triple(
                "sent", e.id,
                "accepted=${e.accepted} due=${e.dueNanos ?: ""} run=${e.newPressesInRun} break=${e.plan.breaksRun} " +
                    "held=${lanes(e.heldBefore)} changes=${changes(e.plan)}",
            )
            is ControllerEvent.Result -> Triple("result", e.id, e.outcome.name)
            is ControllerEvent.Reset -> Triple("reset", e.causeId, "lost=${lanes(e.lanesLost)}")
            is ControllerEvent.EarlyRelease -> Triple("early_release", null, "held_ms=${laneMap(e.heldMs)}")
            is ControllerEvent.Unavoidable -> Triple(
                "unavoidable", null,
                "pressed=${lanes(e.pressed)} fingers=${e.fingersInWindow} short_of_min_ms=${laneMap(e.shortOfMinMs)}",
            )
            is ControllerEvent.Risky -> Triple(
                "risky", null,
                "pressed=${lanes(e.pressed)} oldest_age_ms=${e.oldestAgeMs} short_of_min_ms=${laneMap(e.shortOfMinMs)}",
            )
            is ControllerEvent.NearEndRelease -> Triple("near_end_release", null, "ms_left=${laneMap(e.msLeft)}")
            is ControllerEvent.BreakSkipped -> Triple("break_skipped", null, "lane=${e.lane} held=${lanes(e.held)}")
            is ControllerEvent.Dropped -> Triple("dropped", null, "lanes=${lanes(e.lanes)} holds=${lanes(e.holds)}")
            is ControllerEvent.Delayed -> Triple("delayed", null, "delay_ms=${e.delayMs} short_of_min_ms=${laneMap(e.shortOfMinMs)}")
        }

        private fun lanes(set: Set<Int>) = set.sorted().joinToString("|")
        private fun laneMap(map: Map<Int, Long>) = map.entries.sortedBy { it.key }.joinToString("|") { "${it.key}:${it.value}" }

        /** Các lần đổi làn của cử chỉ: `+làn@ms` là nhấn, `-làn@ms` là nhả, ms tính từ lúc gửi cử chỉ. */
        private fun changes(plan: GesturePlan) =
            plan.changes().joinToString("|") { "${if (it.down) "+" else "-"}${it.lane}@${it.offsetMs}" }

        private fun Boolean.bit() = if (this) "1" else "0"
    }
}
