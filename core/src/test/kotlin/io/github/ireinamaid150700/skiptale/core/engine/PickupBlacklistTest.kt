package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PickupBlacklistTest {
    @Test
    fun `blocks default non-pickup prompts even without Vietnamese diacritics`() {
        assertThat(PickupBlacklist.isBlocked("Đặt lại nguồn nhiệt")).isTrue()
        assertThat(PickupBlacklist.isBlocked("Dat lai nguon nhiet")).isTrue()
        assertThat(PickupBlacklist.isBlocked("Nấu nướng")).isTrue()
        assertThat(PickupBlacklist.isBlocked("Đài Ghép")).isTrue()
        assertThat(PickupBlacklist.isBlocked("Điểm Dịch Chuyển")).isTrue()
        assertThat(PickupBlacklist.isBlocked("Khiêu chiến")).isTrue()
    }

    @Test
    fun `allows normal pickups, chests and investigate`() {
        assertThat(PickupBlacklist.isBlocked("Bạc Hà")).isFalse()
        assertThat(PickupBlacklist.isBlocked("Hoa Tuyết Cầu")).isFalse()
        assertThat(PickupBlacklist.isBlocked("Vòng Bạc May Mắn")).isFalse()
        assertThat(PickupBlacklist.isBlocked("EXP Nhà Mạo Hiểm")).isFalse()
        assertThat(PickupBlacklist.isBlocked("Điều tra")).isFalse()
        assertThat(PickupBlacklist.isBlocked("Mở Rương Thường")).isFalse()
    }

    @Test
    fun `applies custom user blacklist lines`() {
        val custom = "Cà rốt\n  Hạt thông  \n"
        assertThat(PickupBlacklist.isBlocked("Cà Rốt", custom)).isTrue()
        assertThat(PickupBlacklist.isBlocked("Hạt Thông", custom)).isTrue()
        assertThat(PickupBlacklist.isBlocked("Bạc Hà", custom)).isFalse()
    }

    @Test
    fun `whitelist mode only allows matching items`() {
        val whitelist = "Bạc Hà\nRương\nĐiều tra"
        assertThat(PickupBlacklist.shouldSkip("Bạc Hà", PickupFilterMode.WHITELIST, customWhitelist = whitelist)).isFalse()
        assertThat(PickupBlacklist.shouldSkip("Mở Rương Thường", PickupFilterMode.WHITELIST, customWhitelist = whitelist)).isFalse()
        assertThat(PickupBlacklist.shouldSkip("Điều tra", PickupFilterMode.WHITELIST, customWhitelist = whitelist)).isFalse()
        assertThat(PickupBlacklist.shouldSkip("Hoa Ngọt", PickupFilterMode.WHITELIST, customWhitelist = whitelist)).isTrue()
        assertThat(PickupBlacklist.shouldSkip("", PickupFilterMode.WHITELIST, customWhitelist = whitelist)).isTrue()
    }
}
