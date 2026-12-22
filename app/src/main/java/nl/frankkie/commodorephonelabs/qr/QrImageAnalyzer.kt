package nl.frankkie.commodorephonelabs.qr

import android.graphics.ImageFormat
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.util.concurrent.atomic.AtomicBoolean

class QrImageAnalyzer(
    private val onQrCodeDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val decoder = QrCodeDecoder()
    private val isPaused = AtomicBoolean(false)
    private var lumaBuffer: ByteArray? = null

    fun setPaused(paused: Boolean) {
        isPaused.set(paused)
    }

    override fun analyze(imageProxy: ImageProxy) {
        try {
            if (isPaused.get()) return
            if (imageProxy.format != ImageFormat.YUV_420_888) return

            val yPlane = imageProxy.planes.firstOrNull() ?: return
            val width = imageProxy.width
            val height = imageProxy.height

            val luma = QrCodeDecoder.extractPackedLuma(
                buffer = yPlane.buffer,
                width = width,
                height = height,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride,
                reuseBuffer = lumaBuffer
            )
            lumaBuffer = luma

            val decodedText = decoder.decodeLuma(luma, width, height)
            if (!decodedText.isNullOrEmpty() && isPaused.compareAndSet(false, true)) {
                onQrCodeDetected(decodedText)
            }
        } finally {
            imageProxy.close()
        }
    }
}
