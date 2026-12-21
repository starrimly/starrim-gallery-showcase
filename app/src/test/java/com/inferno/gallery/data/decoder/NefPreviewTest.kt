package com.inferno.gallery.data.decoder

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NefPreviewTest {
    @get:Rule val folder = TemporaryFolder()

    // Z30: IFD0 holds a tiny thumbnail. The JPEG SubIFD supplies offset and length
    // but no width or height. Dimensions must be taken from the SOF segment.
    private fun directory(order: ByteOrder, segmentLength: Int = 5, jpegOffset: Int = 160): ByteArray {
        val b = ByteBuffer.allocate(224).order(order)
        fun field(tag: Int, type: Int, count: Int, value: Int) {
            b.putShort(tag.toShort()).putShort(type.toShort()).putInt(count)
            if (type == 3) b.putShort(value.toShort()).putShort(0) else b.putInt(value)
        }
        b.putShort(if (order == ByteOrder.LITTLE_ENDIAN) 0x4949 else 0x4d4d).putShort(42).putInt(8)
        b.putShort(5)
        field(256,3,1,160)
        field(257,3,1,120)
        field(272,2,11,80)
        field(274,3,1,8)
        field(330,4,1,104)
        b.putInt(0)
        b.position(80)
        b.put("NIKON Z 30".toByteArray()).put(0)
        b.position(104)
        b.putShort(3)
        field(259,3,1,6)
        field(513,4,1,jpegOffset)
        field(514,4,1,24)
        b.putInt(0)
        b.position(160)
        b.order(ByteOrder.BIG_ENDIAN)
        b.putShort(0xffd8.toShort()).putShort(0xffe1.toShort()).putShort(segmentLength.toShort())
        b.put(byteArrayOf(0,1,2))
        b.putShort(0xffc0.toShort()).putShort(11).put(8).putShort(3712).putShort(5568)
        b.put(byteArrayOf(1,1,17,0)).putShort(0xffd9.toShort())
        return b.array()
    }

    @Test fun subIfdJpegDimensionsAndCameraOrientation() {
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            val file = folder.newFile()
            file.writeBytes(directory(order))
            file.inputStream().use {
                val channel = it.channel
                assertEquals(NefCapture("NIKON Z 30",8,""), DngPreviewReader.readNefCapture(channel))
                assertEquals(DngPreview(160,24,5568,3712), DngPreviewReader.findPreviews(channel).single())
            }
        }
    }

    @Test fun badOffsetsAndBrokenHeadersFallBackWithoutReadingPastPreview() {
        val order = ByteOrder.LITTLE_ENDIAN
        for (bytes in listOf(directory(order,0),directory(order,1000),
            directory(order, jpegOffset = Int.MAX_VALUE),directory(order).copyOf(165))) {
            val file = folder.newFile()
            file.writeBytes(bytes)
            file.inputStream().use { assertTrue(DngPreviewReader.findPreviews(it.channel).isEmpty()) }
        }
    }

    @Test fun rawHintDoesNotGuessUnknownProviders() {
        assertTrue(RawImageHelper.isNef("IMAGE/X-NIKON-NEF", null))
        assertTrue(RawImageHelper.isNef(null, "DSC_001.NEF?source=usb"))
        assertFalse(RawImageHelper.isNef(null, "DSC_001.nef.jpg"))
        assertEquals(true, RawImageHelper.indexedRawHint("/DCIM/DSC_001.NEF"))
        assertEquals(false, RawImageHelper.indexedRawHint("/DCIM/DSC_001.HEIC"))
        assertNull(RawImageHelper.indexedRawHint("content://media/217"))
        assertNull(RawImageHelper.indexedRawHint(""))
    }
}
