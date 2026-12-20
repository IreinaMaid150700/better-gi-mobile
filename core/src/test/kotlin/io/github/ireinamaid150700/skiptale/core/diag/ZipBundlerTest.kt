package io.github.ireinamaid150700.skiptale.core.diag

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.zip.ZipFile
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZipBundlerTest {
    @get:Rule val tmp = TemporaryFolder()
    @Test fun `bundles files under given names`() {
        val a = tmp.newFile("a.txt").apply { writeText("A") }; val b = tmp.newFile("b.txt").apply { writeText("B") }
        val out = File(tmp.root, "out/x.zip")
        assertThat(ZipBundler.bundle(listOf(a to "logs/a.txt", b to "samples/b.txt"), out)).isEqualTo(2)
        ZipFile(out).use { z ->
            assertThat(z.entries().toList().map { it.name }).containsExactly("logs/a.txt", "samples/b.txt")
            assertThat(z.getInputStream(z.getEntry("logs/a.txt")).readBytes().decodeToString()).isEqualTo("A")
        }
    }
    @Test fun `skips missing files`() {
        val a = tmp.newFile("a.txt")
        assertThat(ZipBundler.bundle(listOf(a to "a.txt", File(tmp.root, "nope") to "nope"), File(tmp.root, "x.zip"))).isEqualTo(1)
    }
}
