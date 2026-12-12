package dev.batteryrelay.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FrameDecoderTest {
    private fun frame(type: Int, payload: ByteArray): ByteArray {
        val body = Protocol.FRAME_HEADER + byteArrayOf(type.toByte(), (payload.size shr 8).toByte(), payload.size.toByte()) + payload
        val crc = FrameDecoder.crc16Modbus(body)
        return body + byteArrayOf((crc and 0xFF).toByte(), (crc shr 8).toByte())
    }

    private fun decoder() = FrameDecoder(clock = { 1000L })

    @Test fun `decodes battery percent from a valid frame`() {
        val reading = decoder().feed(frame(0x53, byteArrayOf(78, 1, 2)))
        assertEquals(Reading(78, 1000L), reading)
    }

    @Test fun `reassembles a frame split across notifications`() {
        val bytes = frame(0x53, byteArrayOf(55, 9, 9, 9))
        val decoder = decoder()
        assertNull(decoder.feed(bytes.copyOfRange(0, 5)))
        assertNotNull(decoder.feed(bytes.copyOfRange(5, bytes.size)))
    }

    @Test fun `rejects a frame with a bad checksum`() {
        val bytes = frame(0x53, byteArrayOf(78))
        bytes[bytes.size - 1] = (bytes[bytes.size - 1] + 1).toByte()
        assertNull(decoder().feed(bytes))
    }

    @Test fun `ignores other frame types`() {
        assertNull(decoder().feed(frame(0x51, byteArrayOf(78))))
    }

    @Test fun `skips garbage before a frame`() {
        val reading = decoder().feed(byteArrayOf(1, 2, 3) + frame(0x53, byteArrayOf(42)))
        assertEquals(42, reading?.soc)
    }

    @Test fun `rejects impossible percentages`() {
        assertNull(decoder().feed(frame(0x53, byteArrayOf(200.toByte()))))
    }
}
