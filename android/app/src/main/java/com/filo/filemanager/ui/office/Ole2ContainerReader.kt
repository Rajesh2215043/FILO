package com.filo.filemanager.ui.office

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Lightweight pure-Kotlin reader for Microsoft Compound File Binary (OLE2 / CFB)
 * containers used by legacy .ppt and .xls documents.
 */
object Ole2ContainerReader {
    private val MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    private const val END_OF_CHAIN = -2 // 0xFFFFFFFE
    private const val FREE_SECT = -1    // 0xFFFFFFFF
    private const val MAX_STREAM_BYTES = 64 * 1024 * 1024

    data class Ole2Entry(
        val name: String,
        val type: Int,
        val startSector: Int,
        val size: Long
    )

    class Container(private val raf: RandomAccessFile) : AutoCloseable {
        private val sectorSize: Int
        private val miniSectorSize: Int
        private val miniStreamCutoff: Int
        private val fat: IntArray
        private val entries: List<Ole2Entry>
        private val miniFat: IntArray
        private val miniStreamBytes: ByteArray?

        init {
            val header = ByteArray(512)
            raf.seek(0)
            raf.readFully(header)
            for (i in MAGIC.indices) {
                if (header[i] != MAGIC[i]) {
                    throw IllegalArgumentException("Not a valid legacy Office (OLE2) file")
                }
            }
            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val sectorShift = bb.getShort(30).toInt() and 0xFFFF
            val miniSectorShift = bb.getShort(32).toInt() and 0xFFFF
            sectorSize = 1 shl sectorShift.coerceIn(7, 16)
            miniSectorSize = 1 shl miniSectorShift.coerceIn(4, 12)

            val numFatSectors = bb.getInt(44)
            val firstDirSector = bb.getInt(48)
            miniStreamCutoff = bb.getInt(56).coerceAtLeast(0)
            val firstMiniFatSector = bb.getInt(60)
            val numMiniFatSectors = bb.getInt(64)
            val firstDifatSector = bb.getInt(68)
            val numDifatSectors = bb.getInt(72)

            val difat = ArrayList<Int>(numFatSectors.coerceIn(1, 4096))
            for (i in 0 until 109) {
                val sec = bb.getInt(76 + i * 4)
                if (sec >= 0) difat.add(sec)
            }
            var difatSec = firstDifatSector
            var difatCount = 0
            val intsPerSector = sectorSize / 4
            val visitedDifat = HashSet<Int>()
            while (difatSec >= 0 && difatCount < numDifatSectors.coerceAtMost(1024) && visitedDifat.add(difatSec)) {
                val buf = readSector(difatSec) ?: break
                val sbb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until intsPerSector - 1) {
                    val s = sbb.getInt(i * 4)
                    if (s >= 0) difat.add(s)
                }
                difatSec = sbb.getInt((intsPerSector - 1) * 4)
                difatCount++
            }

            val fatList = IntArray(difat.size * intsPerSector)
            var fatIdx = 0
            for (sec in difat) {
                val buf = readSector(sec)
                if (buf == null) {
                    for (i in 0 until intsPerSector) {
                        fatList[fatIdx++] = FREE_SECT
                    }
                    continue
                }
                val sbb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until intsPerSector) {
                    fatList[fatIdx++] = sbb.getInt(i * 4)
                }
            }
            fat = fatList.copyOf(fatIdx)

            // Read directory stream
            val dirBytes = readChainBytes(firstDirSector, -1L)
            entries = parseDirectory(dirBytes)

            // Read miniFAT
            miniFat = if (firstMiniFatSector >= 0 && numMiniFatSectors > 0) {
                val mfBytes = readChainBytes(firstMiniFatSector, (numMiniFatSectors.toLong() * sectorSize))
                val mbb = ByteBuffer.wrap(mfBytes).order(ByteOrder.LITTLE_ENDIAN)
                IntArray(mfBytes.size / 4) { idx -> mbb.getInt(idx * 4) }
            } else {
                IntArray(0)
            }

            // Root entry holds the miniStream container
            val rootEntry = entries.firstOrNull { it.type == 5 }
            miniStreamBytes = if (rootEntry != null && rootEntry.startSector >= 0 && rootEntry.size > 0) {
                readChainBytes(rootEntry.startSector, rootEntry.size)
            } else {
                null
            }
        }

        private fun readSector(sectorIndex: Int): ByteArray? {
            if (sectorIndex < 0) return null
            val offset = (sectorIndex.toLong() + 1L) * sectorSize.toLong()
            if (offset < 0 || offset >= raf.length()) return null
            val avail = min(sectorSize.toLong(), raf.length() - offset).toInt()
            if (avail <= 0) return null
            val buf = ByteArray(sectorSize)
            raf.seek(offset)
            raf.readFully(buf, 0, avail)
            return buf
        }

        private fun readChainBytes(startSector: Int, expectedSize: Long): ByteArray {
            if (startSector < 0) return ByteArray(0)
            val limit = if (expectedSize > 0) min(expectedSize, MAX_STREAM_BYTES.toLong()).toInt() else MAX_STREAM_BYTES
            val out = ByteArrayOutputStream(min(limit, 65536))
            val visited = HashSet<Int>()
            var sec = startSector
            while (sec >= 0 && sec != END_OF_CHAIN && sec != FREE_SECT && visited.add(sec)) {
                val buf = readSector(sec) ?: break
                val toWrite = if (expectedSize > 0) {
                    min(buf.size, (limit - out.size()).coerceAtLeast(0))
                } else {
                    buf.size
                }
                if (toWrite <= 0) break
                out.write(buf, 0, toWrite)
                if (expectedSize > 0 && out.size() >= limit) break
                sec = if (sec < fat.size) fat[sec] else END_OF_CHAIN
            }
            return out.toByteArray()
        }

        private fun readMiniChainBytes(startSector: Int, expectedSize: Long): ByteArray {
            val container = miniStreamBytes ?: return ByteArray(0)
            if (startSector < 0 || expectedSize <= 0) return ByteArray(0)
            val limit = min(expectedSize, MAX_STREAM_BYTES.toLong()).toInt()
            val out = ByteArrayOutputStream(min(limit, 16384))
            val visited = HashSet<Int>()
            var sec = startSector
            while (sec >= 0 && sec != END_OF_CHAIN && sec != FREE_SECT && visited.add(sec)) {
                val off = sec * miniSectorSize
                if (off < 0 || off >= container.size) break
                val avail = min(miniSectorSize, container.size - off)
                val toWrite = min(avail, (limit - out.size()).coerceAtLeast(0))
                if (toWrite <= 0) break
                out.write(container, off, toWrite)
                if (out.size() >= limit) break
                sec = if (sec < miniFat.size) miniFat[sec] else END_OF_CHAIN
            }
            return out.toByteArray()
        }

        private fun parseDirectory(dirBytes: ByteArray): List<Ole2Entry> {
            val list = ArrayList<Ole2Entry>()
            val count = dirBytes.size / 128
            for (i in 0 until count) {
                val base = i * 128
                val bb = ByteBuffer.wrap(dirBytes, base, 128).slice().order(ByteOrder.LITTLE_ENDIAN)
                val nameLenBytes = bb.getShort(64).toInt() and 0xFFFF
                val type = bb.get(66).toInt() and 0xFF
                if (type == 0 || nameLenBytes < 2 || nameLenBytes > 64) continue
                val charLen = (nameLenBytes - 2) / 2
                val sb = StringBuilder(charLen)
                for (c in 0 until charLen) {
                    sb.append(bb.getShort(c * 2).toInt().toChar())
                }
                val cleanName = sb.toString().trimEnd('\u0000')
                val startSector = bb.getInt(116)
                val lowSize = bb.getInt(120).toLong() and 0xFFFFFFFFL
                val highSize = if (sectorSize > 512) bb.getInt(124).toLong() and 0xFFFFFFFFL else 0L
                val fullSize = (highSize shl 32) or lowSize
                list.add(Ole2Entry(cleanName, type, startSector, fullSize))
            }
            return list
        }

        fun hasEntry(name: String): Boolean =
            entries.any { it.name.equals(name, ignoreCase = true) }

        fun listStreamNames(): List<String> =
            entries.filter { it.type == 2 }.map { it.name }

        fun readStream(name: String): ByteArray? {
            val entry = entries.firstOrNull { it.type == 2 && it.name.equals(name, ignoreCase = true) }
                ?: entries.firstOrNull {
                    it.type == 2 && it.name.filter { ch -> ch >= ' ' }.equals(name, ignoreCase = true)
                }
                ?: return null
            if (entry.size <= 0L) return ByteArray(0)
            return if (entry.size < miniStreamCutoff && miniStreamBytes != null) {
                readMiniChainBytes(entry.startSector, entry.size)
            } else {
                readChainBytes(entry.startSector, entry.size)
            }
        }

        override fun close() {
            raf.close()
        }
    }

    fun open(file: File): Container {
        return Container(RandomAccessFile(file, "r"))
    }

    fun isOle2Header(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val buf = ByteArray(8)
            val n = input.read(buf)
            n == 8 && buf.contentEquals(MAGIC)
        }
    }.getOrDefault(false)
}
