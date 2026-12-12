package dev.first2d.export

import dev.first2d.projects.GameConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Populate the two reserved UTF-16 slots in First2D's own AAPT2 output. All chunk sizes and offsets
 * stay fixed. An unexpected player build (including a changed string-pool encoding) fails closed.
 * See AOSP ResourceTypes.h: ResXMLTree_header, ResStringPool_header and ResTable_package.
 */
internal object PlayerResources {
    private val idSlot = "dev.first2d.generated." + "p".repeat(80)
    private val titleSlot = "First2DGame_" + "n".repeat(48)
    private const val BAD_TEMPLATE = "Incompatible First2D player resources. Rebuild the editor."

    fun manifest(bytes: ByteArray, config: GameConfig) {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        check(buffer.getShort(0).toInt() == 3 && buffer.getInt(4) == bytes.size) { BAD_TEMPLATE }
        val pool = buffer.getShort(2).toInt()
        check(buffer.getShort(pool).toInt() == 1 && buffer.getInt(pool + 16) and 0x100 == 0) { BAD_TEMPLATE }
        val offsets = pool + buffer.getShort(pool + 2)
        val data = pool + buffer.getInt(pool + 20)
        val slots = mutableMapOf(idSlot to config.packageId, titleSlot to config.title)
        repeat(buffer.getInt(pool + 8)) { index ->
            val at = data + buffer.getInt(offsets + index * 4)
            val length = buffer.getShort(at).toInt()
            val original = String(bytes, at + 2, length * 2, Charsets.UTF_16LE)
            val value = slots.remove(original) ?: return@repeat
            require(value.length <= length) { "Value exceeds player slot capacity." }
            buffer.putShort(at, value.length.toShort())
            bytes.fill(0, at + 2, at + 2 + length * 2)
            value.toByteArray(Charsets.UTF_16LE).copyInto(bytes, at + 2)
        }
        check(slots.isEmpty()) { BAD_TEMPLATE }
    }

    fun table(bytes: ByteArray, packageId: String) {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        check(buffer.getShort(0).toInt() == 2 && buffer.getInt(8) == 1) { BAD_TEMPLATE }
        var offset = buffer.getShort(2).toInt()
        while (offset < bytes.size) {
            val size = buffer.getInt(offset + 4)
            check(size >= 8 && size <= bytes.size - offset) { BAD_TEMPLATE }
            if (buffer.getShort(offset).toInt() == 0x0200) {
                val start = offset + 12 // header and package ID, followed by char16_t name[128]
                val name = String(bytes, start, 256, Charsets.UTF_16LE).trimEnd('\u0000')
                check(name == idSlot || name == "dev.first2d.player") { BAD_TEMPLATE }
                require(packageId.length < 128)
                bytes.fill(0, start, start + 256)
                packageId.toByteArray(Charsets.UTF_16LE).copyInto(bytes, start)
                return
            }
            offset += size
        }
        error(BAD_TEMPLATE)
    }
}
