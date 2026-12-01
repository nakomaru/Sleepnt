package app.sleepnt

import app.sleepnt.domain.CodeDecoder
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class CodeDecoderTest {
    /** Rasterize a bit matrix to 8-bit luma with a quiet border, [scale] pixels per module. */
    private fun render(m: BitMatrix, scale: Int = 6, border: Int = 4, invert: Boolean = false): Triple<ByteArray, Int, Int> {
        val w = (m.width + 2 * border) * scale
        val h = (m.height + 2 * border) * scale
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val mx = x / scale - border
            val my = y / scale - border
            val dark = mx in 0 until m.width && my in 0 until m.height && m[mx, my]
            out[y * w + x] = if (dark != invert) 0 else 255.toByte()
        }
        return Triple(out, w, h)
    }

    private fun encode(text: String, fmt: BarcodeFormat, w: Int = 0, h: Int = 0) =
        MultiFormatWriter().encode(text, fmt, w, h, mapOf(EncodeHintType.MARGIN to 0))

    @Test fun `decodes a QR code`() {
        val (img, w, h) = render(encode("sleepnt://bathroom-mirror", BarcodeFormat.QR_CODE))
        assertEquals("sleepnt://bathroom-mirror", CodeDecoder().decode(img, w, h))
    }

    @Test fun `decodes a QR code with light-on-dark colors`() {
        val (img, w, h) = render(encode("inverted", BarcodeFormat.QR_CODE), invert = true)
        assertEquals("inverted", CodeDecoder().decode(img, w, h))
    }

    @Test fun `decodes a retail EAN-13 barcode`() {
        val (img, w, h) = render(encode("5901234123457", BarcodeFormat.EAN_13, 95, 40), scale = 4)
        assertEquals("5901234123457", CodeDecoder().decode(img, w, h))
    }

    @Test fun `decodes a Code 128 barcode`() {
        val (img, w, h) = render(encode("WAKE-UP-42", BarcodeFormat.CODE_128, 200, 50), scale = 3)
        assertEquals("WAKE-UP-42", CodeDecoder().decode(img, w, h))
    }

    @Test fun `noise and blank frames yield null, not a crash`() {
        val r = Random(5)
        assertNull(CodeDecoder().decode(ByteArray(320 * 240) { r.nextInt().toByte() }, 320, 240))
        assertNull(CodeDecoder().decode(ByteArray(320 * 240), 320, 240))
    }

    @Test fun `one decoder instance can be reused across frames`() {
        val d = CodeDecoder()
        val (a, aw, ah) = render(encode("first", BarcodeFormat.QR_CODE))
        val (b, bw, bh) = render(encode("second", BarcodeFormat.QR_CODE))
        assertEquals("first", d.decode(a, aw, ah))
        assertNull(d.decode(ByteArray(100 * 100), 100, 100))
        assertEquals("second", d.decode(b, bw, bh))
    }
}
