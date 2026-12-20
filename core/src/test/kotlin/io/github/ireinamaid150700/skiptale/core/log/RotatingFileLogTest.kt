package io.github.ireinamaid150700.skiptale.core.log

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RotatingFileLogTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun log(max: Long) = RotatingFileLog(File(tmp.root, "a.log"), max, clock = { 0L }, zone = ZoneOffset.UTC)
    private fun line(msg: String) = "1970-01-01 00:00:00.000 I/T: $msg\n"

    @Test fun `writes formatted line`() {
        RotatingFileLog(File(tmp.root, "a.log"), 1_000, { 0L }, ZoneOffset.UTC).write('I', "Test", "hello")
        assertThat(File(tmp.root, "a.log").readText()).isEqualTo("1970-01-01 00:00:00.000 I/Test: hello\n")
    }

    @Test fun `rotates to backup when max size exceeded`() {
        val l = log(80) // mỗi dòng 50 byte
        l.write('I', "T", "first".padEnd(20, '.')); l.write('I', "T", "second".padEnd(20, '.'))
        assertThat(File(tmp.root, "a.log.1").readText()).isEqualTo(line("first".padEnd(20, '.')))
        assertThat(File(tmp.root, "a.log").readText()).isEqualTo(line("second".padEnd(20, '.')))
    }

    @Test fun `keeps a single backup`() {
        val l = log(80); repeat(5) { l.write('I', "T", "m$it".padEnd(20, '.')) }
        assertThat(tmp.root.list()!!.toList()).containsExactly("a.log", "a.log.1")
        assertThat(File(tmp.root, "a.log.1").readText()).isEqualTo(line("m3".padEnd(20, '.')))
    }

    @Test fun `files lists backup before current`() {
        val l = log(80); repeat(2) { l.write('I', "T", "m$it".padEnd(20, '.')) }
        assertThat(l.files().map { it.name }).containsExactly("a.log.1", "a.log").inOrder()
    }
}
