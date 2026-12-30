package org.hamconfig.radio.uv5r

internal object Uv5rProtocol {
    const val BAUD_RATE = 9600

    const val IDENT_SIZE = 8
    const val MAIN_SIZE = 0x1800
    const val MAIN_BLOCK_SIZE = 0x40
    const val AUX_START = 0x1EC0
    const val AUX_DROPPED_START = 0x1FC0
    const val AUX_END = 0x2000
    const val AUX_SIZE = AUX_END - AUX_START
    const val AUX_BLOCK_SIZE = 0x40
    const val AUX_DROPPED_BLOCK_SIZE = 0x10

    const val FIRMWARE_IMAGE_OFFSET = 0x1838
    const val FIRMWARE_LENGTH = 14
    const val IMAGE_SIZE = IDENT_SIZE + MAIN_SIZE + AUX_SIZE

    const val FIRMWARE_PROBE_DISCARD_ADDRESS = 0x1E80
    const val FIRMWARE_PROBE_BLOCK_ADDRESS = 0x1EC0
    const val FIRMWARE_PROBE_BLOCK_SIZE = 0x40
    const val FIRMWARE_PROBE_OFFSET_IN_BLOCK = 0x30
    const val DROPPED_BYTE_PROBE_BLOCK_ADDRESS = 0x1FC0
    const val DROPPED_BYTE_PROBE_OFFSET = 0x0F

    val IDENT_MAGICS: List<ByteArray> = listOf(
        bytes(0x50, 0xBB, 0xFF, 0x20, 0x12, 0x07, 0x25),
        bytes(0x50, 0xBB, 0xFF, 0x01, 0x25, 0x98, 0x4D),
        bytes(0x50, 0xBB, 0xFF, 0x20, 0x14, 0x04, 0x13),
    )

    val UV5R_BASE_TYPES: List<ByteArray> = listOf(
        bytes("BFS"),
        bytes("BFB"),
        bytes("N5R-2"),
        bytes("N5R2"),
        bytes("N5RV"),
        bytes("BTS"),
        bytes("D5R2"),
        bytes("B5R2"),
    )

    val OTHER_BASE_TYPES: List<Pair<ByteArray, String>> = listOf(
        bytes("USA") to "Baofeng F-11",
        bytes("US2S2") to "Baofeng UV-82",
        bytes("B82S") to "Baofeng UV-82",
        bytes("BF82") to "Baofeng UV-82",
        bytes("N82-2") to "Baofeng UV-82",
        bytes("N822") to "Baofeng UV-82",
        bytes("BJ55") to "Baojie UV-55",
        bytes("BF1") to "Baofeng UV-6",
        bytes("UV6") to "Baofeng UV-6",
        bytes("BFP3V3 B") to "Baofeng KT-980HP",
        bytes("BFP3V3 F") to "Baofeng BF-F8HP",
        bytes("N5R-3") to "Baofeng BF-F8HP",
        bytes("N5R3") to "Baofeng BF-F8HP",
        bytes("F5R3") to "Baofeng BF-F8HP",
        bytes("BFT") to "Baofeng BF-F8HP",
        bytes("N82-3") to "Baofeng UV-82HP",
        bytes("N823") to "Baofeng UV-82HP",
        bytes("HN5RV01") to "Baofeng UV-82X3 (Radioddity UV-82X3)",
    )

    /**
     * Classifies the firmware marker with explicit precedence for the known
     * HN5RV01 / HN5RV011 overlap.
     *
     * `HN5RV011` is the validated UV-5R-family firmware marker, while the
     * exact `HN5RV01` marker belongs to UV-82X3. Other `HN5RV01` prefixes are
     * rejected as ambiguous instead of silently matching the shorter N5RV
     * UV-5R marker.
     */
    fun classifyFirmware(firmware: ByteArray): FirmwareClassification {
        val label = firmwareLabel(firmware)
        if (label == UV5R_HN5RV011_MARKER) {
            return FirmwareClassification(acceptedBaseType = "N5RV")
        }
        if (label == UV82X3_MARKER) {
            return FirmwareClassification(rejectedModel = "Baofeng UV-82X3 (Radioddity UV-82X3)")
        }
        if (label.startsWith(UV82X3_MARKER)) {
            return FirmwareClassification(
                rejectedModel = "ambiguous HN5RV01-prefixed radio",
                detail = "Firmware '$label' matches the UV-82X3 marker prefix but is not the validated UV-5R-family HN5RV011 marker.",
            )
        }
        val other = OTHER_BASE_TYPES
            .sortedByDescending { (marker, _) -> marker.size }
            .firstOrNull { (marker, _) -> label.contains(marker.decodeToString()) }
        if (other != null) {
            return FirmwareClassification(rejectedModel = other.second)
        }
        val uv5r = UV5R_BASE_TYPES
            .sortedByDescending { it.size }
            .firstOrNull { marker -> label.contains(marker.decodeToString()) }
        if (uv5r != null) {
            return FirmwareClassification(acceptedBaseType = uv5r.decodeToString())
        }
        return FirmwareClassification()
    }

    fun firmwareLabel(firmware: ByteArray): String = buildString(firmware.size) {
        firmware.forEach { byte ->
            val value = byte.toInt() and 0xFF
            append(if (value in 0x20..0x7E) value.toChar() else ' ')
        }
    }.trim()

    data class FirmwareClassification(
        val acceptedBaseType: String? = null,
        val rejectedModel: String? = null,
        val detail: String? = null,
    )

    fun readBlockCommand(address: Int, size: Int): ByteArray = byteArrayOf(
        'S'.code.toByte(),
        ((address ushr 8) and 0xFF).toByte(),
        (address and 0xFF).toByte(),
        (size and 0xFF).toByte(),
    )

    fun parseBlockHeader(bytes: ByteArray): BlockHeader {
        require(bytes.size == 4) { "Block header must be 4 bytes" }
        require(bytes[0] == 'X'.code.toByte()) {
            "Unexpected block header command 0x${(bytes[0].toInt() and 0xFF).toString(16)}"
        }
        val address = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[2].toInt() and 0xFF)
        val length = bytes[3].toInt() and 0xFF
        return BlockHeader(address = address, length = length)
    }

    fun parseIdentResponse(raw: ByteArray): ByteArray = when (raw.size) {
        8 -> raw.copyOf()
        12 -> byteArrayOf(raw[0], raw[3], raw[5], raw[7], raw[8], raw[9], raw[10], raw[11])
        else -> throw IllegalArgumentException("Unexpected ident response length ${raw.size}")
    }

    fun firmwareVersionFromImage(image: ByteArray): ByteArray {
        require(image.size >= FIRMWARE_IMAGE_OFFSET + FIRMWARE_LENGTH) {
            "Image is too small to contain firmware version"
        }
        return image.copyOfRange(
            FIRMWARE_IMAGE_OFFSET,
            FIRMWARE_IMAGE_OFFSET + FIRMWARE_LENGTH,
        )
    }

    data class BlockHeader(
        val address: Int,
        val length: Int,
    )

    private const val UV5R_HN5RV011_MARKER = "HN5RV011"
    private const val UV82X3_MARKER = "HN5RV01"

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { index ->
        values[index].toByte()
    }

    private fun bytes(text: String): ByteArray = text.encodeToByteArray()
}
