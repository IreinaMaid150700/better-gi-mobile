package io.github.ireinamaid150700.skiptale.music

import io.github.ireinamaid150700.skiptale.core.diag.UidMask
import io.github.ireinamaid150700.skiptale.core.music.ColumnPlan
import io.github.ireinamaid150700.skiptale.core.music.FrameSample
import io.github.ireinamaid150700.skiptale.core.music.ImageBudget
import io.github.ireinamaid150700.skiptale.core.music.LaneGeometry
import io.github.ireinamaid150700.skiptale.core.music.MeasurePhase
import io.github.ireinamaid150700.skiptale.core.music.MeasureSummary
import io.github.ireinamaid150700.skiptale.core.music.ProbeResult
import io.github.ireinamaid150700.skiptale.core.music.RgbaFrame
import io.github.ireinamaid150700.skiptale.log.AppLog
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.BufferedWriter
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.Properties
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicIntegerArray
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPOutputStream

/**
 * Ghi log của một lần đo vào [dir] (định dạng chốt với Tech lead ngày 2026-12-22):
 * - `lanes.properties`: vị trí làn, cỡ khung, hình học các vùng đọc.
 * - `frames.csv`: mỗi khung một dòng: mốc của khung, lúc nhận, thời gian xử lý, giai đoạn, RGB tâm chấm và hai vòng
 *   của từng làn.
 * - `profile.bin.gz` (mô tả trong `profile.txt`): hồ sơ cột của từng khung.
 * - `columns/`: cột thô của 6 làn ghép ngang, PNG không mất dữ liệu.
 * - `full/`: khung đầy đủ đã che UID, PNG lúc tìm làn, JPEG chất lượng 90 cho các khung định kỳ.
 * - `probes.csv`: lần chạm thử gửi đi, kết quả cử chỉ, và từng làn đã sáng sau bao lâu. Cột `aborted` ghi lý do
 *   ([io.github.ireinamaid150700.skiptale.core.music.ProbeSkipReason]) khi lần chạm bị cắt ngang vì chạm thử kết thúc
 *   sớm, để trống khi lần chạm chạy hết.
 * - `readings.csv`, `events.csv`, `summary.properties` (`columns.sparse.min_met`: cửa sổ nào đã chạy cũng đủ
 *   [ImageBudget.SPARSE_MIN_PER_WINDOW] khung thưa, `columns.windows.run`: số cửa sổ bài đã chạy tới;
 *   `columns.over_budget` chỉ đếm khung tới lượt lưu mà hết chỗ; `probes.end.reason` và `probes.sent`: chạm thử kết
 *   thúc thế nào, xem [io.github.ireinamaid150700.skiptale.core.music.ProbingEnd]).
 *
 * Luồng khung chỉ chép dữ liệu cần ghi rồi giao việc: một luồng ghi tuần tự cho CSV, hồ sơ cột và khung đầy đủ, hai luồng
 * nén cột thô với hàng chờ có giới hạn. Hàng chờ đầy thì bỏ khung cột đó và đếm vào `columns.dropped`, để bộ nhớ không
 * phình khi máy chậm.
 *
 * Gói Xuất log phải dưới 150 MB. Ảnh theo [ImageBudget]: khung đầy đủ tối đa [ImageBudget.FULL_LIMIT_BYTES], cột thô
 * tối đa [ImageBudget.COLUMNS_LIMIT_BYTES] chia đều cho các cửa sổ, và trong mỗi cửa sổ khung nào được lưu theo
 * [columnPlan]; chỗ của ảnh đang chờ ghi đã được tính. Dòng khung (CSV và hồ sơ cột) được ghi tới khi cả ảnh lẫn các file
 * ghi liên tục chạm [TOTAL_LIMIT_BYTES]. Mọi thứ bị bỏ vì ngân sách được đếm trong `summary.properties`, cùng số khung đợt
 * và khung thưa của từng cửa sổ và tổng dung lượng thư mục (`dir.bytes`). Mọi ảnh rời máy đều không có vùng UID: khung
 * đầy đủ qua [UidMask.apply], cột thô bị tô đen phần nào nằm trong vùng UID.
 *
 * @param columnPlan cách chọn khung cột trong mỗi cửa sổ
 *   ([io.github.ireinamaid150700.skiptale.core.music.MeasureSession.columnPlan]).
 */
class MeasureRecorder(
    private val dir: File,
    private val frameWidth: Int,
    private val frameHeight: Int,
    columnPlan: ColumnPlan,
) {
    private val columnWindows = columnPlan.windowsMs.size

    private val writer: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "measure-writer") }
    private val columnsSaved = AtomicInteger()
    private val columnsDropped = AtomicInteger()
    private val columnsOverBudget = AtomicIntegerArray(columnWindows)
    private val fullOverBudget = AtomicInteger()
    private val rowsOverBudget = AtomicInteger()
    private val budget = ImageBudget(ImageBudget.FULL_LIMIT_BYTES, ImageBudget.COLUMNS_LIMIT_BYTES, columnPlan)

    /** Dung lượng các file ghi liên tục (CSV, hồ sơ cột), đo lại mỗi [STREAM_CHECK_ROWS] dòng khung trên luồng ghi. */
    private val streamBytes = AtomicLong()
    private var rowsSinceCheck = 0

    /** Hàng chờ đầy (hoặc đã dừng) thì `execute` ném [RejectedExecutionException]: bỏ khung cột đó và đếm. */
    private val encoder = ThreadPoolExecutor(
        COLUMN_THREADS, COLUMN_THREADS, 0, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(COLUMN_QUEUE),
        { Thread(it, "measure-columns") },
    )
    private val fullFramesSaved = AtomicInteger()
    private val writeErrors = AtomicInteger()

    private val columnsDir = File(dir, "columns")
    private val fullDir = File(dir, "full")

    // Chỉ dùng trên luồng ghi.
    private lateinit var frames: BufferedWriter
    private lateinit var probes: BufferedWriter
    private lateinit var readings: BufferedWriter
    private lateinit var events: BufferedWriter
    private lateinit var profile: DataOutputStream

    init {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create $dir")
        columnsDir.mkdirs()
        fullDir.mkdirs()
        io {
            frames = File(dir, "frames.csv").bufferedWriter()
            frames.appendLine(framesHeader())
            probes = File(dir, "probes.csv").bufferedWriter()
            probes.appendLine("kind,probe_id,lanes,hold_ms,t_ns,accepted,round_trip_ms,aborted")
            readings = File(dir, "readings.csv").bufferedWriter()
            readings.appendLine("t_ns,refresh_hz,temperature_c")
            events = File(dir, "events.csv").bufferedWriter()
            events.appendLine("t_ns,event")
            profile = DataOutputStream(GZIPOutputStream(File(dir, "profile.bin.gz").outputStream().buffered(), 1 shl 16))
        }
    }

    fun event(atNanos: Long, text: String) = io { events.appendLine("$atNanos,$text") }

    /** Ghi vị trí làn và chép khung lúc tìm thấy làn (PNG, đã che UID). Gọi trên luồng khung. */
    fun lanesFound(geometry: LaneGeometry, frame: RgbaFrame) {
        val layout = geometry.layout
        val props = Properties().apply {
            setProperty("lanes.xs", layout.xs.joinToString(","))
            setProperty("lanes.y", layout.y.toString())
            setProperty("lanes.spacing", String.format(Locale.ROOT, "%.2f", layout.spacing))
            setProperty("frame.size", "${frame.width}x${frame.height}")
            setProperty("found.t_ns", frame.timestampNanos.toString())
            setProperty("column.top", geometry.columnTop.toString())
            setProperty("column.bottom", geometry.columnBottom.toString())
            setProperty("column.width", geometry.columnWidth.toString())
            setProperty("column.core_width", geometry.coreWidth.toString())
            setProperty("column.left", layout.xs.indices.joinToString(",") { geometry.columnLeft(it).toString() })
            setProperty("profile.blocks", LaneGeometry.PROFILE_BLOCKS.toString())
            setProperty("dot.half", geometry.dotHalf.toString())
            setProperty("ring.inner_radius", geometry.ringInner.toString())
            setProperty("ring.outer_radius", geometry.ringOuter.toString())
            setProperty("ring.points", LaneGeometry.RING_POINTS.toString())
        }
        io {
            File(dir, "lanes.properties").outputStream().use { props.store(it, null) }
            File(dir, "profile.txt").writeText(profileDescription(layout.xs.size))
        }
        fullFrame(frame, LANES_TAG, png = true)
    }

    /** Một cử chỉ chạm thử vừa gửi ([dispatched] = hệ thống nhận) hoặc vừa có kết quả. */
    fun tap(probeId: Int, lanes: List<Int>, holdMs: Long, atNanos: Long, dispatched: Boolean) =
        io { probes.appendLine("sent,$probeId,${lanes.joinToString(" ")},$holdMs,$atNanos,$dispatched,,") }

    fun tapResult(probeId: Int, atNanos: Long, completed: Boolean) =
        io { probes.appendLine("result,$probeId,,,$atNanos,$completed,,") }

    fun probeDone(probeId: Int, results: List<ProbeResult>) = io {
        results.forEach {
            val rt = it.roundTripMs?.let { ms -> String.format(Locale.ROOT, "%.3f", ms) }.orEmpty()
            probes.appendLine("lane,$probeId,${it.lane},${it.holdMs},,${it.accepted},$rt,${it.abortedBy?.name.orEmpty()}")
        }
    }

    fun reading(atNanos: Long, refreshHz: Float?, temperatureC: Float?) =
        io { readings.appendLine("$atNanos,${refreshHz ?: ""},${temperatureC ?: ""}") }

    /** Một dòng của `frames.csv` và một bản ghi hồ sơ cột. Gọi trên luồng khung, sau khi xử lý xong khung. */
    fun frameRow(index: Int, sample: FrameSample, receivedNanos: Long, processingNanos: Long, phase: MeasurePhase) = io {
        if (++rowsSinceCheck >= STREAM_CHECK_ROWS) {
            rowsSinceCheck = 0
            streamBytes.set(STREAM_FILES.sumOf { File(dir, it).length() })
        }
        if (usedBytes() >= TOTAL_LIMIT_BYTES) {
            rowsOverBudget.incrementAndGet()
            return@io
        }
        val line = StringBuilder(320)
        line.append(index).append(',').append(sample.timestampNanos).append(',').append(receivedNanos).append(',')
            .append(processingNanos).append(',').append(phase.name)
        for (values in listOf(sample.dot, sample.ringInner, sample.ringOuter)) values.forEach { line.append(',').append(it) }
        frames.appendLine(line)
        profile.writeLong(sample.timestampNanos)
        profile.write(sample.profile)
    }

    /**
     * Đưa khung này cho ngân sách cột; được nhận thì chép cột thô của 6 làn rồi giao cho luồng nén. [window], [offsetMs]
     * và [burst] như [io.github.ireinamaid150700.skiptale.core.music.MeasureAction.OfferColumns]. Gọi trên luồng khung.
     */
    fun columns(frame: RgbaFrame, geometry: LaneGeometry, frameIndex: Int, window: Int, offsetMs: Long, burst: Boolean) {
        val lanes = geometry.layout.xs.size
        val cw = geometry.columnWidth
        val width = cw * lanes
        val height = geometry.columnHeight
        val reservation = when (val offer = budget.offerColumns(window, offsetMs, burst, firstGuess = width.toLong() * height * 3 / 2)) {
            is ImageBudget.ColumnOffer.Take -> offer.reservation
            ImageBudget.ColumnOffer.NotDue -> return
            ImageBudget.ColumnOffer.OverBudget -> {
                columnsOverBudget.incrementAndGet(window)
                return
            }
        }
        val name = String.format(Locale.ROOT, "c%06d-%d%s.png", frameIndex, frame.timestampNanos / NS_PER_MS, if (burst) "-b" else "")
        val file = File(columnsDir, name)
        try {
            submitImage(reservation, columnsSaved, { task -> encoder.execute { task() } }) {
                val bytes = ByteArray(width * height * 4)
                val view = frame.pixels.duplicate()
                for (row in 0 until height) {
                    val y = geometry.columnTop + row
                    for (lane in 0 until lanes) {
                        view.position(y * frame.rowStride + geometry.columnLeft(lane) * 4)
                        view.get(bytes, (row * width + lane * cw) * 4, cw * 4)
                    }
                }
                maskUidInColumns(bytes, geometry, width)
                ImageJob(bytes, width, height, file, png = true, maskUid = false)
            }
        } catch (e: RejectedExecutionException) {
            columnsDropped.incrementAndGet()
        }
    }

    /**
     * Chép cả khung rồi ghi (đã che UID) dưới tên [tag]. Gọi trên luồng khung. Khung lúc tìm làn (gọi từ [lanesFound])
     * luôn được ghi; các khung định kỳ tuân theo ngân sách.
     */
    fun fullFrame(frame: RgbaFrame, tag: String, png: Boolean) {
        val guess = frame.width.toLong() * frame.height * 3 / (if (png) 2 else FULL_JPEG_GUESS_RATIO)
        val reservation = budget.reserveFull(guess, always = tag == LANES_TAG)
        if (reservation == null) {
            fullOverBudget.incrementAndGet()
            return
        }
        val file = File(fullDir, "$tag.${if (png) "png" else "jpg"}")
        submitImage(reservation, fullFramesSaved, ::io) {
            val bytes = ByteArray(frame.width * frame.height * 4)
            val view = frame.pixels.duplicate()
            for (y in 0 until frame.height) {
                view.position(y * frame.rowStride)
                view.get(bytes, y * frame.width * 4, frame.width * 4)
            }
            ImageJob(bytes, frame.width, frame.height, file, png, maskUid = true)
        }
    }

    /** Một ảnh đã chép xong, chờ ghi. */
    private class ImageJob(val bytes: ByteArray, val width: Int, val height: Int, val file: File, val png: Boolean, val maskUid: Boolean)

    /**
     * Chép ảnh bằng [copy] trên luồng gọi, rồi giao việc ghi cho [run]. Ghi xong thì trả chỗ [reservation] bằng dung
     * lượng thật và tăng [saved]. Nếu [copy] hay [run] ném lỗi trước khi việc ghi được nhận, chỗ được trả ngay (0 byte)
     * rồi lỗi được ném tiếp.
     */
    private fun submitImage(reservation: ImageBudget.Reservation, saved: AtomicInteger, run: (() -> Unit) -> Unit, copy: () -> ImageJob) {
        try {
            val job = copy()
            run {
                var written = 0L
                try {
                    if (writeRgba(job.bytes, job.width, job.height, job.file, job.png, job.maskUid)) {
                        saved.incrementAndGet()
                        written = job.file.length()
                    }
                } finally {
                    budget.settle(reservation, written)
                }
            }
        } catch (e: Exception) {
            budget.settle(reservation, 0)
            throw e
        }
    }

    /**
     * Ghi tổng kết, đóng mọi file và dừng các luồng. Chặn tới khi ghi xong (tối đa vài giây), nên không gọi trên luồng
     * chính.
     */
    fun finish(summary: MeasureSummary, extra: Map<String, String>) {
        encoder.shutdown()
        encoder.awaitTermination(FINISH_TIMEOUT_S, TimeUnit.SECONDS)
        io {
            listOf(frames, probes, readings, events).forEach { it.close() }
            profile.close()
            val props = summaryProperties(summary, extra)
            props.setProperty("dir.bytes", dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }.toString())
            File(dir, "summary.properties").outputStream().use { props.store(it, null) }
        }
        writer.shutdown()
        if (!writer.awaitTermination(FINISH_TIMEOUT_S, TimeUnit.SECONDS)) AppLog.w("measure writer did not finish in time")
    }

    private fun summaryProperties(summary: MeasureSummary, extra: Map<String, String>) = Properties().apply {
        fun put(key: String, value: Any?) = setProperty(key, value?.toString() ?: "")
        put("started.millis", summary.startedAtMillis)
        put("stop.reason", summary.stopReason)
        put("lanes.xs", summary.lanes?.xs?.joinToString(","))
        put("lanes.y", summary.lanes?.y)
        summary.timing.let { t ->
            put("frames", t?.frames)
            put("duration.ms", t?.durationMs?.let(::fmt))
            put("fps", t?.fps?.let(::fmt))
            put("interval.p50.ms", t?.intervalP50Ms?.let(::fmt))
            put("interval.p99.ms", t?.intervalP99Ms?.let(::fmt))
            put("processing.p95.ms", t?.processingP95Ms?.let(::fmt))
        }
        put("refresh.hz.start_middle_end", summary.refreshHz.joinToString(",") { it?.toString().orEmpty() })
        put("temperature.c.start_end", summary.temperatureC.joinToString(",") { it?.toString().orEmpty() })
        put("fall.speed.px_per_ms", summary.fallSpeedPxPerMs?.let(::fmt))
        summary.distinctTiming.let { d ->
            put("distinct.intervals", d?.intervals)
            put("distinct.intervals.excluded", d?.excludedIntervals)
            put("distinct.fps", d?.fps?.let(::fmt))
            put("distinct.interval.p50.ms", d?.intervalP50Ms?.let(::fmt))
            put("distinct.interval.p99.ms", d?.intervalP99Ms?.let(::fmt))
        }
        put("probes.total", summary.probes.size)
        put("probes.lit", summary.probes.count { it.roundTripMs != null })
        put("probes.accepted", summary.probes.count { it.accepted })
        listOf(20L, 30L, 50L).forEach { hold ->
            val lit = summary.probes.filter { it.holdMs == hold }
            put("probes.hold$hold.lit", "${lit.count { it.roundTripMs != null }}/${lit.size}")
        }
        put("probes.end.reason", summary.probingEnd?.label)
        put("probes.sent", summary.probingEnd?.let { "${it.sent}/${it.planned}" })
        put("touch.pattern", summary.touchPattern ?: "chưa tính: cần luật nhận nốt")
        put("columns.saved", columnsSaved.get())
        put("columns.dropped", columnsDropped.get())
        val overByWindow = (0 until columnWindows).map { columnsOverBudget.get(it) }
        put("columns.over_budget", overByWindow.sum())
        put("columns.over_budget.by_window", overByWindow.joinToString(","))
        put("columns.bytes.by_window", budget.columnsWrittenByWindow().joinToString(","))
        put("columns.burst.by_window", budget.burstSavedByWindow().joinToString(","))
        put("columns.sparse.by_window", budget.sparseSavedByWindow().joinToString(","))
        put("columns.sparse.min_met", budget.sparseMinMet())
        put("columns.windows.run", budget.windowsRun())
        put("full.over_budget", fullOverBudget.get())
        put("frames.rows_over_budget", rowsOverBudget.get())
        put("images.bytes", budget.writtenBytes())
        put("budget.full_limit_bytes", ImageBudget.FULL_LIMIT_BYTES)
        put("budget.columns_limit_bytes", ImageBudget.COLUMNS_LIMIT_BYTES)
        put("budget.total_limit_bytes", TOTAL_LIMIT_BYTES)
        put("full.saved", fullFramesSaved.get())
        put("write.errors", writeErrors.get())
        extra.forEach { (k, v) -> setProperty(k, v) }
    }

    /** Ghi ảnh RGBA [bytes] ([width] × [height], không đệm) ra [file]; chạy trên luồng ghi hoặc luồng nén. */
    private fun writeRgba(bytes: ByteArray, width: Int, height: Int, file: File, png: Boolean, maskUid: Boolean): Boolean {
        val rgba = Mat(height, width, CvType.CV_8UC4)
        val bgr = Mat()
        try {
            rgba.put(0, 0, bytes)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            if (maskUid) UidMask.apply(bgr)
            val params = if (png) {
                MatOfInt(Imgcodecs.IMWRITE_PNG_COMPRESSION, PNG_LEVEL)
            } else {
                MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, JPEG_QUALITY)
            }
            val ok = Imgcodecs.imwrite(file.absolutePath, bgr, params)
            params.release()
            if (!ok) writeErrors.incrementAndGet()
            return ok
        } catch (e: Exception) {
            writeErrors.incrementAndGet()
            runCatching { AppLog.e("measure image write failed ${file.name}", e) }
            return false
        } finally {
            rgba.release()
            bgr.release()
        }
    }

    /** Tô đen phần cột thô nằm trong vùng UID của khung (thường không có, vì cột nằm xa góc dưới phải). */
    private fun maskUidInColumns(bytes: ByteArray, geometry: LaneGeometry, width: Int) {
        val uid = UidMask.region(frameWidth, frameHeight)
        if (uid.isEmpty) return
        val cw = geometry.columnWidth
        for (lane in geometry.layout.xs.indices) {
            val left = geometry.columnLeft(lane)
            val x0 = maxOf(left, uid.x)
            val x1 = minOf(left + cw, uid.right)
            val y0 = maxOf(geometry.columnTop, uid.y)
            val y1 = minOf(geometry.columnBottom, uid.bottom)
            if (x0 >= x1 || y0 >= y1) continue
            for (y in y0 until y1) for (x in x0 until x1) {
                val i = ((y - geometry.columnTop) * width + lane * cw + (x - left)) * 4
                bytes[i] = 0
                bytes[i + 1] = 0
                bytes[i + 2] = 0
            }
        }
    }

    private fun framesHeader(): String = buildString {
        append("frame,t_ns,received_ns,processing_ns,phase")
        for (part in listOf("dot", "ring35", "ring60")) for (lane in 0 until LANES_IN_HEADER) for (c in "rgb") {
            append(',').append(part).append(lane).append('_').append(c)
        }
    }

    private fun profileDescription(lanes: Int) = """
        |profile.bin.gz: gzip, lặp lại cho mỗi khung (cùng thứ tự với frames.csv):
        |  8 byte: mốc thời gian của khung, ns, big-endian
        |  ${lanes * LaneGeometry.PROFILE_BLOCKS * 2 * 3} byte: hồ sơ cột, chỉ số ((làn * ${LaneGeometry.PROFILE_BLOCKS} + khối) * 2 + bề rộng) * 3 + kênh
        |    khối 0..${LaneGeometry.PROFILE_BLOCKS - 1} từ trên xuống, xem column.top / column.bottom trong lanes.properties
        |    bề rộng 0 = cả cột (column.width), 1 = dải giữa (column.core_width); kênh 0 = R, 1 = G, 2 = B; giá trị 0..255
        |
    """.trimMargin()

    /** Chạy [block] trên luồng ghi; lỗi được đếm và log, không làm dừng lần đo. */
    private fun io(block: () -> Unit) {
        writer.execute {
            try {
                block()
            } catch (e: Exception) {
                writeErrors.incrementAndGet()
                runCatching { AppLog.e("measure write failed", e) }
            }
        }
    }

    private fun fmt(v: Double) = String.format(Locale.ROOT, "%.3f", v)

    private fun usedBytes() = budget.usedBytes() + streamBytes.get()

    private companion object {
        const val NS_PER_MS = 1_000_000L
        const val COLUMN_THREADS = 2
        const val COLUMN_QUEUE = 48

        /** Ước lượng JPEG chất lượng 90 khi chưa ghi khung nào: dung lượng thô RGB chia số này. */
        const val FULL_JPEG_GUESS_RATIO = 8

        /** Trần của cả thư mục; phần trên ngân sách ảnh dành cho CSV và hồ sơ cột (10 phút cần khoảng 40 MB). */
        const val TOTAL_LIMIT_BYTES = MeasureFiles.EXPORT_LIMIT_BYTES
        const val STREAM_CHECK_ROWS = 120
        val STREAM_FILES = listOf("frames.csv", "profile.bin.gz", "probes.csv", "readings.csv", "events.csv")
        const val LANES_TAG = "lanes"
        const val PNG_LEVEL = 1
        const val JPEG_QUALITY = 90
        const val FINISH_TIMEOUT_S = 20L
        const val LANES_IN_HEADER = 6
    }
}
