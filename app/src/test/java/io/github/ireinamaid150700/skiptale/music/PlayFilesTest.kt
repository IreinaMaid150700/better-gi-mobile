package io.github.ireinamaid150700.skiptale.music

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime
import java.util.Properties

class PlayFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val root by lazy { tmp.newFolder("music-play") }

    private fun at(minute: Int, second: Int) = LocalDateTime.of(2026, 12, 24, 15, minute, second)

    private fun run(name: String): File = File(root, name).apply {
        mkdirs()
        File(this, "summary.properties").writeText("x=1\n")
    }

    @Test fun `run dir name has the level and the break suffix`() {
        assertThat(PlayFiles.newRunDir(root, 0, false, at(30, 0)).name).isEqualTo("20261224-153000-off+0")
        assertThat(PlayFiles.newRunDir(root, -30, true, at(30, 10)).name).isEqualTo("20261224-153010-off-30-break")
        assertThat(PlayFiles.newRunDir(root, 45, false, at(30, 20)).name).isEqualTo("20261224-153020-off+45")
    }

    @Test fun `result frame name has the signed level`() {
        assertThat(PlayFiles.resultFrameName(30)).isEqualTo("result-off+30.png")
        assertThat(PlayFiles.resultFrameName(0)).isEqualTo("result-off+0.png")
        assertThat(PlayFiles.resultFrameName(-15)).isEqualTo("result-off-15.png")
    }

    @Test fun `two runs in the same second do not overwrite each other and the later one is newer`() {
        val first = PlayFiles.newRunDir(root, -30, false, at(30, 0)).also { it.mkdirs() }
        val second = PlayFiles.newRunDir(root, -30, false, at(30, 0)).also { it.mkdirs() }
        val third = PlayFiles.newRunDir(root, -30, false, at(30, 0)).also { it.mkdirs() }

        assertThat(listOf(first.name, second.name, third.name))
            .containsExactly("20261224-153000-off-30", "20261224-153000-off-30-2", "20261224-153000-off-30-3").inOrder()
        assertThat(PlayFiles.runs(root).map { it.name }).containsExactly(third.name, second.name, first.name).inOrder()
    }

    @Test fun `with 12 runs on the phone only the 9 newest stay and the new run makes 10`() {
        val names = (0 until 12).map { "20261224-1530%02d-off+0".format(it) }
        names.forEach { run(it) }

        val dir = PlayFiles.newRunDir(root, 0, false, at(40, 0)).also { it.mkdirs() }

        val left = PlayFiles.runs(root).map { it.name }
        assertThat(left).hasSize(PlayFiles.KEEP_RUNS)
        assertThat(left).isEqualTo(listOf(dir.name) + names.takeLast(9).reversed())
    }

    @Test fun `files and folders that are not runs are left alone`() {
        (0 until 12).forEach { run("20261224-1530%02d-off+0".format(it)) }
        val stray = File(root, "notes.txt").apply { writeText("x") }
        val strayDir = File(root, "backup").apply { mkdirs() }
        File(strayDir, "a.txt").writeText("y")

        PlayFiles.newRunDir(root, 0, false, at(40, 0))

        assertThat(stray.exists()).isTrue()
        assertThat(File(strayDir, "a.txt").exists()).isTrue()
        assertThat(PlayFiles.runs(root)).hasSize(9)
    }

    @Test fun `export entries send every file of every run with zip paths and an index`() {
        val older = run("20261224-153000-off+0")
        val newer = run("20261224-153010-off-30-break")
        File(newer, "frames").mkdirs()
        File(newer, "frames/result-off-30.png").writeBytes(ByteArray(7))
        val outTmp = tmp.newFolder("out")

        val entries = PlayFiles.exportEntries(root, outTmp)

        assertThat(entries.map { it.second }).containsExactly(
            "music-play/${newer.name}/frames/result-off-30.png",
            "music-play/${newer.name}/summary.properties",
            "music-play/${older.name}/summary.properties",
            "music-play/index.properties",
        ).inOrder()
        val index = Properties().apply { entries.last().first.inputStream().use { load(it) } }
        assertThat(index.getProperty("${newer.name}.files")).isEqualTo("2")
        assertThat(index.getProperty("${newer.name}.bytes")).isEqualTo("11")
        assertThat(index.getProperty("${older.name}.files")).isEqualTo("1")
    }

    @Test fun `export entries are empty when nothing was played`() {
        assertThat(PlayFiles.exportEntries(root, tmp.newFolder("out"))).isEmpty()
    }
}
