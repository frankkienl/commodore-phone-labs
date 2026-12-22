package nl.frankkie.commodorephonelabs.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer

class QrCodeDecoder {

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8"
            )
        )
    }

    fun decodeLuma(yData: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || yData.size < width * height) {
            return null
        }

        val source = PlanarYUVLuminanceSource(
            yData,
            width,
            height,
            0,
            0,
            width,
            height,
            false
        )

        return decodeSource(source) ?: decodeSource(source.invert())
    }

    private fun decodeSource(source: LuminanceSource): String? {
        return try {
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            reader.decodeWithState(bitmap).text
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }

    companion object {
        fun extractPackedLuma(
            buffer: ByteBuffer,
            width: Int,
            height: Int,
            rowStride: Int,
            pixelStride: Int,
            reuseBuffer: ByteArray? = null
        ): ByteArray {
            val targetSize = width * height
            val output = if (reuseBuffer != null && reuseBuffer.size == targetSize) {
                reuseBuffer
            } else {
                ByteArray(targetSize)
            }

            if (width <= 0 || height <= 0) return output

            val duplicate = buffer.duplicate()
            duplicate.rewind()
            val limit = duplicate.limit()

            if (pixelStride == 1 && rowStride == width && limit >= targetSize) {
                duplicate.get(output, 0, targetSize)
                return output
            }

            var dstOffset = 0
            for (row in 0 until height) {
                val rowStart = row * rowStride
                if (rowStart >= limit) break

                if (pixelStride == 1) {
                    val available = (limit - rowStart).coerceAtMost(width)
                    duplicate.position(rowStart)
                    duplicate.get(output, dstOffset, available)
                    dstOffset += width
                } else {
                    var srcPos = rowStart
                    for (col in 0 until width) {
                        if (srcPos >= limit) break
                        output[dstOffset + col] = duplicate.get(srcPos)
                        srcPos += pixelStride
                    }
                    dstOffset += width
                }
            }

            return output
        }
    }
}
