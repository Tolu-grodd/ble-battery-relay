package dev.batteryrelay.hub

/** One decoded battery reading. */
data class Reading(val soc: Int, val timestampSeconds: Long)

/**
 * Decodes frames shaped like:  HEADER | type(1) | length(2, big-endian) | payload | CRC16-Modbus (low byte first)
 * Reassembles frames that arrive split across several Bluetooth notifications.
 * Adapt [Protocol] (or replace this class) for a device with a different layout.
 */
class FrameDecoder(
    private val header: ByteArray = Protocol.FRAME_HEADER,
    private val socType: Int = Protocol.SOC_FRAME_TYPE,
    private val socOffset: Int = Protocol.SOC_PAYLOAD_OFFSET,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private var buffer = ByteArray(0)

    /** Feed raw notification bytes; returns a reading when a complete, valid battery frame has arrived. */
    fun feed(bytes: ByteArray): Reading? {
        buffer += bytes
        var result: Reading? = null
        while (true) {
            val start = indexOfHeader()
            if (start < 0) { buffer = buffer.takeLast(header.size - 1).toByteArray(); break }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)

            val lengthAt = header.size + 1
            if (buffer.size < lengthAt + 2) break
            val payloadLength = ((buffer[lengthAt].toInt() and 0xFF) shl 8) or (buffer[lengthAt + 1].toInt() and 0xFF)
            val frameLength = lengthAt + 2 + payloadLength + 2
            if (frameLength > MAX_FRAME) { buffer = buffer.copyOfRange(1, buffer.size); continue }
            if (buffer.size < frameLength) break

            val frame = buffer.copyOfRange(0, frameLength)
            buffer = buffer.copyOfRange(frameLength, buffer.size)
            if (!crcMatches(frame)) continue
            parse(frame)?.let { result = it }
        }
        return result
    }

    private fun parse(frame: ByteArray): Reading? {
        if ((frame[header.size].toInt() and 0xFF) != socType) return null
        val at = header.size + 3 + socOffset
        val soc = frame[at].toInt() and 0xFF
        return if (soc in 0..100) Reading(soc, clock()) else null
    }

    private fun indexOfHeader(): Int {
        outer@ for (i in 0..buffer.size - header.size) {
            for (j in header.indices) if (buffer[i + j] != header[j]) continue@outer
            return i
        }
        return -1
    }

    private fun crcMatches(frame: ByteArray): Boolean {
        val body = frame.copyOfRange(0, frame.size - 2)
        val crc = crc16Modbus(body)
        return (frame[frame.size - 2].toInt() and 0xFF) == (crc and 0xFF) &&
            (frame[frame.size - 1].toInt() and 0xFF) == (crc shr 8 and 0xFF)
    }

    companion object {
        private const val MAX_FRAME = 512

        fun crc16Modbus(data: ByteArray): Int {
            var crc = 0xFFFF
            for (b in data) {
                crc = crc xor (b.toInt() and 0xFF)
                repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
            }
            return crc and 0xFFFF
        }
    }
}
