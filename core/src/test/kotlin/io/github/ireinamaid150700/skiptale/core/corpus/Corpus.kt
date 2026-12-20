package io.github.ireinamaid150700.skiptale.core.corpus

import io.github.ireinamaid150700.skiptale.core.diag.SampleMeta
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import java.io.File
import java.util.Properties

/** Nhãn gắn tay, định nghĩa trong `corpus/README.md`. */
data class CorpusLabel(
    val talk: Boolean,
    val bubbles: Int,
    val exclamation: Boolean,
    val orange: Int,
    val black: Boolean,
)

data class CorpusSample(val id: String, val image: File, val label: CorpusLabel, val meta: SampleMeta?) {
    fun loadBgr(): Mat = Imgcodecs.imread(image.absolutePath, Imgcodecs.IMREAD_COLOR)

    override fun toString() = id
}

/** Duyệt `src/test/resources/corpus`: mọi `*.png` có `*.label.properties` đi kèm. */
object Corpus {
    fun all(): List<CorpusSample> {
        val root = File(Corpus::class.java.getResource("/corpus")!!.toURI())
        return root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".png") }
            .filter { labelFile(it).isFile }
            .map { load(root, it) }
            .sortedBy { it.id }
            .toList()
    }

    private fun labelFile(png: File): File = File(png.parentFile, png.name.removeSuffix(".png") + ".label.properties")

    private fun load(root: File, png: File): CorpusSample {
        val stem = png.name.removeSuffix(".png")
        val slug = png.parentFile.relativeTo(root).invariantSeparatorsPath
        val id = "$slug/$stem"
        val label = readLabel(id, props(labelFile(png)))
        val metaFile = File(png.parentFile, "$stem.meta.properties")
        val meta = if (metaFile.isFile) SampleMeta.fromProperties(props(metaFile)) else null
        return CorpusSample(id, png, label, meta)
    }

    private fun props(file: File): Properties = Properties().apply { file.inputStream().use { load(it) } }

    private fun readLabel(id: String, p: Properties): CorpusLabel = CorpusLabel(
        talk = readBool(id, p, "talk"),
        bubbles = readInt(id, p, "bubbles"),
        exclamation = readBool(id, p, "exclamation"),
        orange = readInt(id, p, "orange"),
        black = readBool(id, p, "black"),
    )

    private fun readStr(id: String, p: Properties, key: String): String =
        p.getProperty(key)?.trim() ?: throw IllegalStateException("$id: missing $key")

    private fun readBool(id: String, p: Properties, key: String): Boolean = when (val v = readStr(id, p, key)) {
        "true" -> true
        "false" -> false
        else -> throw IllegalStateException("$id: $key must be true or false, was $v")
    }

    private fun readInt(id: String, p: Properties, key: String): Int = readStr(id, p, key).toInt()
}
