package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.vision.TemplateLibrary
import org.junit.Before
import org.junit.Test

/**
 * Các ảnh PNG trong `music/combo/` là phần cắt vùng combo (240x115, góc 1068,25) từ khung 2376x1080 của Lần A (đã che UID,
 * vùng cắt không chạm UID): xem `music/combo/SOURCES.md`. Test dán phần cắt vào khung 2376x1080 nền tối ở đúng chỗ.
 */
class ComboReaderTest {
    @Before fun setUp() = OpenCvTestSupport.ensureLoaded()

    companion object {
        fun comboCrop(name: String): SyntheticFrame =
            SyntheticFrame.fromPng(ComboReaderTest::class.java.classLoader.getResourceAsStream("music/combo/$name.png")!!)

        /** Dán phần cắt vào khung [width]x[height] nền tối, tại hình chữ nhật vùng combo của cỡ khung 2376x1080. */
        fun pasted(crop: SyntheticFrame, timestampNanos: Long = 0L): SyntheticFrame {
            val box = ComboReader.region(2376, 1080)
            val full = SyntheticFrame(2376, 1080).fill(20, 25, 30)
            for (y in 0 until crop.height) for (x in 0 until crop.width) {
                val i = y * crop.rowStride + x * 4
                full.set(box.x + x, box.y + y, crop.bytes[i].toInt() and 255, crop.bytes[i + 1].toInt() and 255, crop.bytes[i + 2].toInt() and 255)
            }
            return full
        }

        fun frameOf(name: String): RgbaFrame = pasted(comboCrop(name)).frame()
    }

    private val reader = ComboReader()

    @Test
    fun `reads zero at the countdown`() {
        assertThat(reader.read(frameOf("combo-0"))).isEqualTo(ComboReading.Value(0))
    }

    @Test
    fun `reads two digit combos including the pop animation`() {
        assertThat(reader.read(frameOf("combo-12"))).isEqualTo(ComboReading.Value(12))
        assertThat(reader.read(frameOf("combo-48"))).isEqualTo(ComboReading.Value(48))
        assertThat(reader.read(frameOf("combo-43"))).isEqualTo(ComboReading.Value(43))
    }

    @Test
    fun `reads a single digit combo`() {
        assertThat(reader.read(frameOf("combo-6"))).isEqualTo(ComboReading.Value(6))
    }

    @Test
    fun `reports hidden when only the label shows`() {
        assertThat(reader.read(frameOf("combo-hidden"))).isEqualTo(ComboReading.Hidden)
    }

    @Test
    fun `reports no label on a crop without the label`() {
        val f = pasted(comboCrop("combo-12"))
        val box = ComboReader.region(2376, 1080)
        // Che nhãn bằng nền tối: dải y 105..140 của khung.
        for (y in 105..140) for (x in box.x until box.right) f.set(x, y, 20, 25, 30)
        assertThat(reader.read(f.frame())).isEqualTo(ComboReading.NoLabel)
        assertThat(reader.read(SyntheticFrame(2376, 1080).fill(20, 25, 30).frame())).isEqualTo(ComboReading.NoLabel)
    }

    @Test
    fun `reports unreadable for a digit with no template`() {
        val noSix = TemplateLibrary { path ->
            if (path.endsWith("digit_6.png")) throw IllegalStateException("missing $path") else TemplateLibrary.loadClasspathResource(path)
        }
        assertThat(ComboReader(noSix).read(frameOf("combo-6"))).isEqualTo(ComboReading.Unreadable(1))
        // Chữ số còn mẫu vẫn đọc được: 12 không dùng mẫu 6.
        assertThat(ComboReader(noSix).read(frameOf("combo-12"))).isEqualTo(ComboReading.Value(12))
        // Một chữ số lạ trong số hai chữ số làm cả số không đọc được.
        val noEight = TemplateLibrary { path ->
            if (path.endsWith("digit_8.png")) throw IllegalStateException("missing $path") else TemplateLibrary.loadClasspathResource(path)
        }
        assertThat(ComboReader(noEight).read(frameOf("combo-48"))).isEqualTo(ComboReading.Unreadable(2))
    }

    @Test
    fun `a digit absent from the templates is not guessed as another digit`() {
        // Khoảng cách tới mẫu gần nhất của mọi chữ số đã biết phải rất nhỏ, còn chữ số ngoài mẫu (dựng bằng nửa trên của
        // chữ 8, tức hình không thuộc mẫu nào) phải ra Unreadable chứ không thành chữ số khác.
        val crop = comboCrop("combo-48")
        val f = pasted(crop)
        val box = ComboReader.region(2376, 1080)
        // Xóa nửa dưới của chữ số thứ hai (x 1194..1249 của khung gốc, y 70..105): còn nửa trên.
        for (y in 70..105) for (x in 1190..1252) f.set(x, y, 20, 25, 30)
        assertThat(box.contains(io.github.ireinamaid150700.skiptale.core.geometry.FramePoint(1200, 80))).isTrue()
        assertThat(reader.read(f.frame())).isEqualTo(ComboReading.Unreadable(2))
    }

    @Test
    fun `reads the same combo on a smaller frame`() {
        val src = pasted(comboCrop("combo-48"))
        val s = 720.0 / 1080
        val small = SyntheticFrame((2376 * s).toInt(), 720)
        for (y in 0 until small.height) for (x in 0 until small.width) {
            val sx = (x / s).toInt().coerceAtMost(2375)
            val sy = (y / s).toInt().coerceAtMost(1079)
            val i = sy * src.rowStride + sx * 4
            small.set(x, y, src.bytes[i].toInt() and 255, src.bytes[i + 1].toInt() and 255, src.bytes[i + 2].toInt() and 255)
        }
        assertThat(reader.read(small.frame())).isEqualTo(ComboReading.Value(48))
    }

    @Test
    fun `region scales with the frame and centres on the frame width`() {
        val full = ComboReader.region(2376, 1080)
        assertThat(full.x + full.w / 2).isEqualTo(1188)
        assertThat(full.y).isEqualTo(25)
        assertThat(full.w).isEqualTo(240)
        val small = ComboReader.region(1584, 720)
        assertThat(small.x + small.w / 2).isEqualTo(792)
        assertThat(small.h).isEqualTo(76)
    }

    @Test
    fun `distances of the real digits stay under the maximum and the next best stays above maximum plus margin`() {
        val expected = mapOf("combo-0" to listOf(0), "combo-12" to listOf(1, 2), "combo-6" to listOf(6), "combo-48" to listOf(4, 8), "combo-43" to listOf(4, 3))
        var worstBest = 0f
        var closestSecond = Float.MAX_VALUE
        for ((name, digits) in expected) {
            val scores = reader.digitScores(frameOf(name))
            assertThat(scores.map { it[0].toInt() }).isEqualTo(digits)
            for (s in scores) {
                worstBest = maxOf(worstBest, s[1])
                closestSecond = minOf(closestSecond, s[2])
            }
        }
        println("digit distances: worst best %.3f, closest second %.3f".format(worstBest, closestSecond))
        assertThat(worstBest).isLessThan(ComboReader.MAX_DISTANCE)
        assertThat(closestSecond).isGreaterThan(ComboReader.MAX_DISTANCE + ComboReader.MIN_MARGIN)
    }

    /**
     * Combo "1" đứng một mình **không có trong Lần A**, nên đây là mẫu ghép: nền và nhãn của `combo-hidden` (t20s), chữ số 1
     * thật cắt từ `combo-12` (t10s, chữ đầu của "12") dời vào giữa. Không phải ảnh chụp một lần đọc combo 1.
     */
    @Test
    fun `reads a composite single digit one built from the real digit one`() {
        val base = comboCrop("combo-hidden")
        val twelve = comboCrop("combo-12")
        // Chữ 1 của "12" ở x 84..105, y 16..72 trong phần cắt (góc 1068,25); tâm 94 dời tới tâm hộp (x 120).
        val shift = 120 - 94
        for (y in 10 until 78) for (x in 78..110) {
            val i = y * twelve.rowStride + x * 4
            base.set(x + shift, y, twelve.bytes[i].toInt() and 255, twelve.bytes[i + 1].toInt() and 255, twelve.bytes[i + 2].toInt() and 255)
        }
        assertThat(reader.read(pasted(base).frame())).isEqualTo(ComboReading.Value(1))
    }
}
