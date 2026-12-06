package com.android.purebilibili.feature.settings.update.bds

import com.android.purebilibili.core.nativebridge.NativeCore
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream

/**
 * BDS v2 差量补丁应用器（单文件模式，只读/无加密）。
 *
 * 支持服务端用 `bds.py diff old new patch.bds -c zlib`（或 raw）生成的补丁。
 * 加密补丁（cipher != 0）不在客户端支持范围——APK 本身是公开分发的，加密无实际意义，
 * 且 Android 端引入 scrypt/AEAD 会显著增加体积与兼容风险；遇到加密补丁直接拒绝并回退全量下载。
 *
 * 校验链（对应规范 §15）：
 *  1. magic / 版本 / 尺寸一致性
 *  2. Header CRC32
 *  3. Footer magic + total_size
 *  4. Body CRC32 + Body SHA-256
 *  5. 源 APK SHA-256 + 输出 APK SHA-256（来自 metadata TLV）
 */
object BdsPatchApplier {

    private val MAGIC = byteArrayOf(0x42, 0x44, 0x53, 0x1F, 0x90.toByte(), 0x0D, 0x0A, 0x1A)
    private val FOOTER_MAGIC = byteArrayOf(0x42, 0x44, 0x53, 0x45, 0x4E, 0x44, 0x1A, 0x00)

    private const val HEADER_SIZE = 128
    private const val FOOTER_SIZE = 64

    private const val CODEC_RAW = 0
    private const val CODEC_ZLIB = 1

    private const val OP_END = 0x00
    private const val OP_COPY_ABS = 0x01
    private const val OP_COPY_REL = 0x02
    private const val OP_ADD = 0x03
    private const val OP_ZERO = 0x04

    private const val FLAG_HAS_INDEX = 1 shl 1
    private const val FLAG_HAS_SHA256 = 1 shl 2
    private const val FLAG_CONTAINER = 1 shl 3
    private const val FLAG_COMPRESSED = 1 shl 4
    private const val FLAG_ENCRYPTED = 1 shl 5

    // metadata TLV tag
    private const val TAG_SOURCE_SHA256 = 0x0001
    private const val TAG_TARGET_SHA256 = 0x0002
    private const val TAG_TARGET_SIZE = 0x0003
    private const val TAG_SOURCE_SIZE = 0x0004

    class BdsException(message: String) : Exception(message)

    data class PatchInfo(
        val sourceSize: Long,
        val targetSize: Long,
        val recordCount: Int,
        val codec: Int,
        val sourceSha256: String?,
        val targetSha256: String?
    )

    /** 只读取头部/尾部做体检，不解压不合成。 */
    fun inspect(patchFile: File): PatchInfo {
        val len = patchFile.length()
        if (len < HEADER_SIZE + FOOTER_SIZE) throw BdsException("补丁文件过短")
        val raf = java.io.RandomAccessFile(patchFile, "r")
        raf.use {
            val header = ByteArray(HEADER_SIZE)
            it.readFully(header)
            validateHeaderMagicAndCrc(header)
            val bodyStored = u32(header, 60)
            if (HEADER_SIZE + bodyStored + FOOTER_SIZE != len) {
                throw BdsException("补丁尺寸不一致：期望 ${HEADER_SIZE + bodyStored + FOOTER_SIZE}，实际 $len")
            }
            val flags = u32(header, 12).toInt()
            if (flags and FLAG_CONTAINER != 0) throw BdsException("不支持目录容器补丁")
            if (flags and FLAG_ENCRYPTED != 0 || header[65].toInt() != 0) {
                throw BdsException("不支持加密补丁，请回退全量下载")
            }
            // metadata 位于压缩后的 body 内，inspect 阶段不解压，SHA 在 apply() 阶段校验
            return PatchInfo(
                sourceSize = u64(header, 20),
                targetSize = u64(header, 28),
                recordCount = u32(header, 36).toInt(),
                codec = header[64].toInt() and 0xFF,
                sourceSha256 = null,
                targetSha256 = null
            )
        }
    }

    /**
     * 应用补丁：oldApk + patch -> outApk。
     * @param verifySourceSha256 是否校验旧包 SHA-256（推荐 true，用已安装 APK 摘要）
     */
    fun apply(
        oldApk: File,
        patchFile: File,
        outApk: File,
        verifySourceSha256: Boolean = true
    ): File {
        if (!oldApk.exists() || !oldApk.isFile) throw BdsException("旧 APK 不存在")
        val info = inspect(patchFile)

        // 源/目标尺寸校验
        if (oldApk.length() != info.sourceSize) {
            throw BdsException("旧 APK 尺寸不符：期望 ${info.sourceSize}，实际 ${oldApk.length()}")
        }
        if (info.codec != CODEC_RAW && info.codec != CODEC_ZLIB) {
            throw BdsException("不支持的压缩算法 codec=${info.codec}，请回退全量下载")
        }

        // 读取 body
        val raf = java.io.RandomAccessFile(patchFile, "r")
        val header = ByteArray(HEADER_SIZE)
        raf.seek(0)
        raf.readFully(header)
        validateHeaderMagicAndCrc(header)
        val bodyStoredSize = u32(header, 60)
        if (bodyStoredSize > Int.MAX_VALUE) throw BdsException("补丁 body 过大")
        val body = ByteArray(bodyStoredSize.toInt())
        raf.seek(HEADER_SIZE.toLong())
        raf.readFully(body)
        val footer = ByteArray(FOOTER_SIZE)
        raf.readFully(footer)
        raf.close()

        // Footer 校验
        if (!footer.copyOfRange(0, 8).contentEquals(FOOTER_MAGIC)) throw BdsException("Footer 魔数错误")
        if (u64(footer, 16) != patchFile.length()) throw BdsException("Footer total_size 不符")

        // Body CRC32 + SHA-256（body 是压缩后/明文存储的内容）
        val bodyCrc = CRC32().apply { update(body, 0, body.size) }.value
        if (bodyCrc != u32(footer, 8)) throw BdsException("Body CRC32 校验失败")
        val bodySha = sha256Hex(body)
        val footerSha = footer.copyOfRange(24, 56).toHex()
        if (bodySha != footerSha) throw BdsException("Body SHA-256 校验失败")

        // 解压得到 plain = meta ‖ instr ‖ literal ‖ index
        val plain: ByteArray = if (info.codec == CODEC_ZLIB) {
            inflate(body)
        } else {
            body
        }
        val metaSize = u32(header, 48).toInt()
        val instrSize = u32(header, 40).toInt()
        val literalSize = u32(header, 44).toInt()
        val indexSize = u32(header, 52).toInt()
        val expectedPlain = metaSize.toLong() + instrSize + literalSize + indexSize
        if (plain.size.toLong() != expectedPlain) {
            throw BdsException("解压后尺寸不符：期望 $expectedPlain，实际 ${plain.size}")
        }
        val metaBytes = plain.copyOfRange(0, metaSize)
        val instr = plain.copyOfRange(metaSize, metaSize + instrSize)
        val literal = plain.copyOfRange(metaSize + instrSize, metaSize + instrSize + literalSize)
        val metaMap = parseMetaTlv(metaBytes)
        val sourceSha256 = metaMap[TAG_SOURCE_SHA256] ?: info.sourceSha256
        val targetSha256 = metaMap[TAG_TARGET_SHA256] ?: info.targetSha256

        // 源 SHA-256 校验
        if (verifySourceSha256 && sourceSha256 != null) {
            val actual = sha256Hex(oldApk)
            if (!actual.equals(sourceSha256, ignoreCase = true)) {
                throw BdsException("旧 APK SHA-256 不符：期望 $sourceSha256，实际 $actual")
            }
        }

        // 执行指令流
        val sourceData = oldApk.readBytes()
        val target = ByteArrayOutputStreamCompat(info.targetSize)
        var literalPos = 0
        var base = 0L
        var records = 0
        var ip = 0
        while (ip < instr.size) {
            val op = instr[ip].toInt() and 0xFF
            ip++
            when (op) {
                OP_END -> {
                    if (ip != instr.size) throw BdsException("END 指令后仍有数据")
                    break
                }
                OP_COPY_ABS -> {
                    val (offset, ip1) = readVarint(instr, ip)
                    val (length, ip2) = readVarint(instr, ip1)
                    ip = ip2
                    copyRange(sourceData, target, offset, length, info.sourceSize)
                    base = offset + length
                    records++
                }
                OP_COPY_REL -> {
                    val (delta, ip1) = readZigzagVarint(instr, ip)
                    val (length, ip2) = readVarint(instr, ip1)
                    ip = ip2
                    val offset = base + delta
                    if (offset < 0) throw BdsException("COPY_REL 负偏移")
                    copyRange(sourceData, target, offset, length, info.sourceSize)
                    base = offset + length
                    records++
                }
                OP_ADD -> {
                    val (len, nextIp) = readVarint(instr, ip)
                    ip = nextIp
                    val length = len.toInt()
                    if (length < 0 || literalPos + length > literal.size) throw BdsException("字面量越界")
                    target.write(literal, literalPos, length)
                    literalPos += length
                    records++
                }
                OP_ZERO -> {
                    val (len, nextIp) = readVarint(instr, ip)
                    ip = nextIp
                    val length = len.toInt()
                    if (length < 0) throw BdsException("ZERO 长度非法")
                    repeat(length) { target.write(0) }
                    records++
                }
                else -> throw BdsException("未知指令 0x${op.toString(16)}")
            }
        }
        if (ip != instr.size) throw BdsException("指令流未耗尽")
        if (literalPos != literal.size) throw BdsException("字面量未耗尽：$literalPos/${literal.size}")
        if (records != info.recordCount) throw BdsException("记录数不符：$records/${info.recordCount}")
        if (target.size().toLong() != info.targetSize) {
            throw BdsException("输出尺寸不符：${target.size()}/${info.targetSize}")
        }

        val result = target.toByteArray()
        // 目标 SHA-256 校验
        if (targetSha256 != null) {
            val actual = sha256Hex(result)
            if (!actual.equals(targetSha256, ignoreCase = true)) {
                throw BdsException("合成包 SHA-256 不符：期望 $targetSha256，实际 $actual")
            }
        }

        outApk.parentFile?.mkdirs()
        FileOutputStream(outApk).use { it.write(result) }
        return outApk
    }

    // ---------- 内部工具 ----------

    private fun validateHeaderMagicAndCrc(header: ByteArray) {
        if (!header.copyOfRange(0, 8).contentEquals(MAGIC)) throw BdsException("补丁魔数错误")
        val version = u16(header, 8)
        if (version != 2) throw BdsException("不支持的 BDS 版本：$version")
        if (u16(header, 10) != HEADER_SIZE) throw BdsException("header_size 错误")
        val crc = CRC32().apply { update(header, 0, 124) }.value
        if (crc != u32(header, 124)) throw BdsException("Header CRC32 校验失败")
    }

    /** 从解压后的 plain 中解析 metadata TLV（<u16 tag + u32 len>），返回 tag->hex 字符串。 */
    private fun parseMetaTlv(meta: ByteArray): Map<Int, String> {
        val out = mutableMapOf<Int, String>()
        var p = 0
        while (p + 6 <= meta.size) {
            val tag = u16(meta, p)
            val len = u32(meta, p + 2).toInt()
            p += 6
            if (tag == 0xFFFF) break // META_END
            if (len < 0 || p + len > meta.size) break
            val value = meta.copyOfRange(p, p + len)
            p += len
            when (tag) {
                TAG_SOURCE_SHA256, TAG_TARGET_SHA256 -> if (len >= 32) out[tag] = value.copyOfRange(0, 32).toHex()
                TAG_SOURCE_SIZE, TAG_TARGET_SIZE -> if (len >= 8) out[tag] = u64(value, 0).toString()
            }
        }
        return out
    }

    private fun copyRange(
        source: ByteArray,
        target: ByteArrayOutputStreamCompat,
        offset: Long,
        length: Long,
        sourceSize: Long
    ) {
        if (offset < 0 || length < 0 || offset + length > sourceSize) {
            throw BdsException("COPY 区间越界：$offset+$length > $sourceSize")
        }
        target.write(source, offset.toInt(), length.toInt())
    }

    /** 返回 (value, 新的游标位置)。 */
    private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int> {
        var p = start
        var result = 0L
        var shift = 0
        while (p < bytes.size && shift < 63) {
            val b = bytes[p].toInt() and 0xFF
            p++
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result to p
            shift += 7
        }
        throw BdsException("varint 解析失败")
    }

    /** 返回 (zigzag 解码后的值, 新的游标位置)。 */
    private fun readZigzagVarint(bytes: ByteArray, start: Int): Pair<Long, Int> {
        val (n, p) = readVarint(bytes, start)
        return ((n ushr 1) xor -(n and 1)) to p
    }

    private fun inflate(data: ByteArray): ByteArray {
        return try {
            InflaterInputStream(java.io.ByteArrayInputStream(data)).use { it.readBytes() }
        } catch (e: Exception) {
            throw BdsException("解压失败：${e.message}")
        }
    }

    private fun u16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or
            ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or
            ((b[off + 3].toLong() and 0xFF) shl 24)

    private fun u64(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = v or ((b[off + i].toLong() and 0xFF) shl (8 * i))
        return v
    }

    private fun sha256Hex(data: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(data).toHex()

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        java.io.BufferedInputStream(java.io.FileInputStream(file)).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    private fun ByteArray.toHex(): String {
        // String.format("%02x") 逐字节分配极慢；native 查表法快一个数量级，兜底保留原实现。
        NativeCore.bytesToHex(this)?.let { return it }
        val sb = StringBuilder(size * 2)
        for (b in this) sb.append(String.format("%02x", b.toInt() and 0xFF))
        return sb.toString()
    }

    /** 轻量 ByteArrayOutputStream，避免 data class 拷贝开销。 */
    private class ByteArrayOutputStreamCompat(initialCapacity: Long) {
        private var buf = ByteArray(initialCapacity.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        private var count = 0

        fun write(b: Int) {
            ensure(1)
            buf[count++] = b.toByte()
        }

        fun write(bytes: ByteArray, off: Int, len: Int) {
            ensure(len)
            System.arraycopy(bytes, off, buf, count, len)
            count += len
        }

        fun size(): Int = count

        fun toByteArray(): ByteArray = buf.copyOfRange(0, count)

        private fun ensure(extra: Int) {
            if (count + extra > buf.size) {
                val newSize = maxOf(buf.size * 2, count + extra)
                buf = buf.copyOf(newSize)
            }
        }
    }
}
