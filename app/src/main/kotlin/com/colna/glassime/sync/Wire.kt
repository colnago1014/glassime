package com.colna.glassime.sync

import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * 极简二进制帧：u32 长度 + u8 类型 + 负载。
 * 握手阶段的 HELLO 是明文（就一个设备名和公钥），之后的剪贴板内容全部走 AES-GCM。
 */
object Wire {

    const val HELLO = 1
    const val CLIP = 2
    const val PING = 3
    const val BYE = 4

    private const val MAX_FRAME = 256 * 1024

    fun writeFrame(out: DataOutputStream, type: Int, payload: ByteArray) {
        out.writeInt(payload.size + 1)
        out.writeByte(type)
        out.write(payload)
        out.flush()
    }

    /** 读一帧；流结束返回 null。 */
    fun readFrame(input: DataInputStream): Frame? {
        val length = try {
            input.readInt()
        } catch (_: Throwable) {
            return null
        }
        if (length <= 0 || length > MAX_FRAME) {
            throw IllegalStateException("bad frame length: $length")
        }
        val type = input.readUnsignedByte()
        val payload = ByteArray(length - 1)
        input.readFully(payload)
        return Frame(type, payload)
    }

    fun helloPayload(deviceName: String, publicKey: ByteArray): ByteArray {
        val nameBytes = deviceName.toByteArray(Charsets.UTF_8)
        val buffer = java.io.ByteArrayOutputStream()
        val out = DataOutputStream(buffer)
        out.writeShort(nameBytes.size)
        out.write(nameBytes)
        out.writeShort(publicKey.size)
        out.write(publicKey)
        out.flush()
        return buffer.toByteArray()
    }

    fun parseHello(payload: ByteArray): Pair<String, ByteArray> {
        val input = DataInputStream(payload.inputStream())
        val nameLength = input.readUnsignedShort()
        val name = String(ByteArray(nameLength).also { input.readFully(it) }, Charsets.UTF_8)
        val keyLength = input.readUnsignedShort()
        val key = ByteArray(keyLength).also { input.readFully(it) }
        return name to key
    }

    class Frame(val type: Int, val payload: ByteArray)
}
