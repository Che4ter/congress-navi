package app.congressnavi.core.positioning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WifiTest {
    private fun beacon(vararg head: Int, name: String) = ByteArray(head.size) { head[it].toByte() } + name.encodeToByteArray()

    @Test
    fun arubaName_beaconWithName_isRead() = assertEquals("ap-hall-h-07", arubaName(beacon(0x00, 0x0b, 0x86, 0x01, 0x03, 0x00, name = "ap-hall-h-07")))

    @Test
    fun arubaName_otherVendor_isNull() = assertNull(arubaName(beacon(0x00, 0x50, 0xf2, 0x01, 0x03, 0x00, name = "ap")))

    @Test
    fun arubaName_otherContent_isNull() = assertNull(arubaName(beacon(0x00, 0x0b, 0x86, 0x01, 0x04, 0x00, name = "ap")))

    @Test
    fun arubaName_cutOrBlank_isNull() {
        assertNull(arubaName(beacon(0x00, 0x0b, name = "")))
        assertNull(arubaName(beacon(0x00, 0x0b, 0x86, 0x01, 0x03, 0x00, name = " ")))
    }
}
