package app.sleepnt.domain

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * Reads QR codes and common barcodes from an 8-bit luminance (grayscale) image using ZXing,
 * which is Apache-licensed and fully on-device (no Google Play services, no network).
 *
 * Not thread-safe: use one instance per analysis thread.
 */
class CodeDecoder {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(
                    BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC,
                    BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
                    BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.ITF,
                ),
                DecodeHintType.TRY_HARDER to true, // also tries 90°-rotated 1D barcodes
            ),
        )
    }

    /** @param luma row-major, [width] bytes per row, [height] rows. @return the code's text, or null if none found. */
    fun decode(luma: ByteArray, width: Int, height: Int): String? {
        require(luma.size >= width * height) { "luma buffer too small" }
        val source = PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false)
        return tryDecode(source) ?: tryDecode(source.invert()) // light-on-dark codes
    }

    private fun tryDecode(source: com.google.zxing.LuminanceSource): String? = try {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: NotFoundException) {
        null
    } catch (_: com.google.zxing.ChecksumException) {
        null
    } catch (_: com.google.zxing.FormatException) {
        null
    } finally {
        reader.reset()
    }
}
