package com.filo.filemanager.ui.office

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object Ole2TestBuilder {
    private val MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    fun writeCompoundFile(dest: File, streams: List<Pair<String, ByteArray>>) {
        val sectorSize = 512
        val paddedStreams = streams.map { (name, bytes) ->
            val sectors = maxOf(1, (bytes.size + sectorSize - 1) / sectorSize)
            name to Triple(bytes, bytes.size, sectors)
        }

        // Layout:
        // Sector 0: FAT
        // Sector 1: Directory (up to 4 entries: Root + 3 streams)
        // Sector 2..N: Stream payloads sequentially
        val totalStreamSectors = paddedStreams.sumOf { it.second.third }
        val totalSectors = 2 + totalStreamSectors
        val fatSectorsNeeded = maxOf(1, (totalSectors + 127) / 128)
        // Recompute layout cleanly with 1 FAT sector (supports up to 128 total sectors = 64KB, plenty for unit tests)
        require(totalSectors <= 128) { "Ole2TestBuilder supports up to 128 sectors per test file" }
        require(paddedStreams.size <= 3) { "Ole2TestBuilder supports up to 3 streams per test file" }

        val header = ByteArray(512)
        System.arraycopy(MAGIC, 0, header, 0, MAGIC.size)
        val hbb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        hbb.putShort(24, 0x003E.toShort()) // minor version
        hbb.putShort(26, 0x0003.toShort()) // major version 3 (512B sectors)
        hbb.putShort(28, 0xFFFE.toShort()) // byte order little-endian
        hbb.putShort(30, 9.toShort())      // sector shift = 512
        hbb.putShort(32, 6.toShort())      // mini sector shift = 64
        hbb.putInt(44, fatSectorsNeeded)   // num FAT sectors = 1
        hbb.putInt(48, 1)                  // first directory sector = 1
        hbb.putInt(56, 0)                  // miniStreamCutoff = 0 (always read from FAT)
        hbb.putInt(60, -2)                 // first miniFAT sector = END_OF_CHAIN
        hbb.putInt(64, 0)                  // num miniFAT sectors = 0
        hbb.putInt(68, -2)                 // first DIFAT sector = END_OF_CHAIN
        hbb.putInt(72, 0)                  // num DIFAT sectors = 0
        hbb.putInt(76, 0)                  // DIFAT[0] = sector 0 (FAT)
        for (i in 1 until 109) {
            hbb.putInt(76 + i * 4, -1)
        }

        val fat = ByteArray(512)
        val fbb = ByteBuffer.wrap(fat).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 128) fbb.putInt(i * 4, -1) // FREE_SECT
        fbb.putInt(0 * 4, -3) // FATSECT for sector 0
        fbb.putInt(1 * 4, -2) // END_OF_CHAIN for directory sector 1

        val dir = ByteArray(512)
        writeDirEntry(dir, 0, "Root Entry", type = 5, startSector = -2, size = 0)

        val payloadOut = ByteArrayOutputStream()
        var nextSec = 2
        paddedStreams.forEachIndexed { idx, (name, info) ->
            val (raw, realSize, secCount) = info
            val startSec = nextSec
            for (s in 0 until secCount) {
                val cur = nextSec++
                fbb.putInt(cur * 4, if (s == secCount - 1) -2 else cur + 1)
            }
            writeDirEntry(dir, idx + 1, name, type = 2, startSector = startSec, size = realSize)
            payloadOut.write(raw)
            val rem = secCount * sectorSize - raw.size
            if (rem > 0) payloadOut.write(ByteArray(rem))
        }

        val fileBytes = ByteArrayOutputStream()
        fileBytes.write(header)
        fileBytes.write(fat)
        fileBytes.write(dir)
        fileBytes.write(payloadOut.toByteArray())
        dest.writeBytes(fileBytes.toByteArray())
    }

    private fun writeDirEntry(
        dir: ByteArray,
        index: Int,
        name: String,
        type: Int,
        startSector: Int,
        size: Int
    ) {
        val base = index * 128
        val bb = ByteBuffer.wrap(dir, base, 128).slice().order(ByteOrder.LITTLE_ENDIAN)
        val utf16 = name.toByteArray(Charsets.UTF_16LE)
        val copyLen = minOf(utf16.size, 62)
        System.arraycopy(utf16, 0, dir, base, copyLen)
        bb.putShort(64, (copyLen + 2).toShort())
        bb.put(66, type.toByte())
        bb.put(67, 1.toByte())
        bb.putInt(68, -1)
        bb.putInt(72, -1)
        bb.putInt(76, if (index == 0) 1 else -1)
        bb.putInt(116, startSector)
        bb.putInt(120, size)
    }
}
