package com.starpiece.typen.core.rendering.image.intake

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.format.MediaFormat
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.rendering.image.PixelSize
import com.starpiece.typen.core.testing.BaseTest
import java.io.ByteArrayOutputStream
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 단위 테스트 — [BitmapImageIntake] 가 바이트로 형식을 판별해 PNG · JPEG · WebP 는 그대로, 그 밖(BMP · GIF)은 PNG 로 다시
 * 부호화해 받아들이고, 판별할 수 없는 바이트는 받아들이지 않는다.
 *
 * 실제 코덱 판별 · 디코드 · 부호화가 필요해 NATIVE 그래픽에서 돈다. PNG · JPEG · WebP 표본은 코덱으로 부호화한 뒤 끝 표지를
 * 붙이고(그대로 받았는지를 표지까지 같은 바이트로 잰다), BMP · GIF 표본은 부호화기가 없어 형식 명세대로 손으로 쓴 바이트다.
 * 기대값은 리터럴이다 — 픽셀 크기와 PNG 서명 `89 50 4E 47 0D 0A 1A 0A`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BitmapImageIntakeTest : BaseTest() {

    private val intake = BitmapImageIntake()

    private fun encoded(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF336699.toInt())
        val out = ByteArrayOutputStream()
        bitmap.compress(format, 90, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /**
     * [encoded] 바이트 뒤에 끝 표지 [TRAILER] 를 붙인다 — 디코더는 이미지 끝 뒤의 바이트를 읽지 않아 형식 · 크기 판별은 그대로이고,
     * 다시 부호화하면 표지가 사라진다. 단색 4 × 4 를 같은 코덱 · 같은 품질로 다시 부호화하면 입력과 같은 바이트가 나오므로, 표지가
     * 없으면 "바이트 그대로 받았다" 와 "다시 부호화했다" 를 가르지 못한다.
     */
    private fun encodedWithTrailer(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray =
        encoded(width, height, format) + TRAILER

    /**
     * [width] × [height] 24 bit BMP — 파일 헤더 14 + 정보 헤더 40 + 픽셀 [height] 행 × ([width] × 3) 바이트. [width] × 3 이
     * 4 의 배수인 폭만 받는다(행 채움 없음).
     */
    private fun bmp(width: Int, height: Int): ByteArray {
        require(width * 3 % 4 == 0) { "row must be 4-byte aligned (width $width)" }
        val pixels = ByteArray(height * width * 3) { i -> if (i % 3 == 2) 0xCC.toByte() else 0x33 }
        val size = 14 + 40 + pixels.size
        fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
        fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
        return byteArrayOf(0x42, 0x4D) + le32(size) + le32(0) + le32(14 + 40) +
            le32(40) + le32(width) + le32(height) + le16(1) + le16(24) + le32(0) + le32(pixels.size) +
            le32(2835) + le32(2835) + le32(0) + le32(0) + pixels
    }

    /** 1 × 1 GIF89a — 전역 색표 2 색(빨강 · 검정), 투명색 없음, LZW 최소 부호 크기 2 의 한 픽셀. */
    private val gif1x1: ByteArray = intArrayOf(
        0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80, 0x00, 0x00,
        0xFF, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
        0x02, 0x02, 0x44, 0x01, 0x00, 0x3B
    ).map { it.toByte() }.toByteArray()

    private val pngSignature = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).map { it.toByte() }

    private companion object {
        /** 끝 표지 — 이미지 형식의 끝 뒤에 붙이는 임의의 4 바이트. */
        val TRAILER = byteArrayOf(0x44, 0x4E, 0x54, 0x45)
    }

    private fun startsWithPngSignature(bytes: MediaBytes): Boolean =
        bytes.openStream().use { it.readNBytes(8) }.toList() == pngSignature

    @Test
    fun `PNG 는 바이트 그대로 PNG 로 받아들인다`() {
        val input = MediaBytes(encodedWithTrailer(4, 4, Bitmap.CompressFormat.PNG))

        val accepted = intake.accept(input)!!

        assertThat(accepted.format).isEqualTo(MediaFormat.PNG)
        assertThat(accepted.bytes.contentEquals(input)).isTrue()
        assertThat(accepted.pixelSize).isEqualTo(PixelSize(4, 4))
    }

    @Test
    fun `JPEG 는 바이트 그대로 JPEG 로 받아들인다`() {
        val input = MediaBytes(encodedWithTrailer(4, 4, Bitmap.CompressFormat.JPEG))

        val accepted = intake.accept(input)!!

        assertThat(accepted.format).isEqualTo(MediaFormat.JPEG)
        assertThat(accepted.bytes.contentEquals(input)).isTrue()
        assertThat(accepted.pixelSize).isEqualTo(PixelSize(4, 4))
    }

    @Test
    fun `WebP 는 바이트 그대로 WEBP 로 받아들인다`() {
        val input = MediaBytes(encodedWithTrailer(4, 4, Bitmap.CompressFormat.WEBP_LOSSY))

        val accepted = intake.accept(input)!!

        assertThat(accepted.format).isEqualTo(MediaFormat.WEBP)
        assertThat(accepted.bytes.contentEquals(input)).isTrue()
        assertThat(accepted.pixelSize).isEqualTo(PixelSize(4, 4))
    }

    @Test
    fun `BMP 는 PNG 로 다시 부호화해 받아들인다`() {
        val accepted = intake.accept(MediaBytes(bmp(4, 4)))!!

        assertThat(accepted.format).isEqualTo(MediaFormat.PNG)
        assertThat(startsWithPngSignature(accepted.bytes)).isTrue()
        assertThat(accepted.pixelSize).isEqualTo(PixelSize(4, 4))
    }

    /**
     * 다시 부호화하는 해상도는 긴 변 2048 이 상한이다 — 4096 × 8 BMP 는 축척 2048 / 4096 = 0.5(정확)로 2048 × 4 가 되어 그 크기의
     * PNG 로 받아들여진다. 상한 안의 BMP(4 × 4)는 위 테스트대로 크기가 그대로다.
     */
    @Test
    fun `다시 부호화는 긴 변을 2048 로 줄인다`() {
        val accepted = intake.accept(MediaBytes(bmp(4096, 8)))!!

        assertThat(accepted.format).isEqualTo(MediaFormat.PNG)
        assertThat(accepted.pixelSize).isEqualTo(PixelSize(2048, 4))
        val decoded = accepted.bytes.openStream().use { BitmapFactory.decodeStream(it) }
        assertThat(decoded.width to decoded.height).isEqualTo(2048 to 4)
        decoded.recycle()
    }

    @Test
    fun `GIF 는 PNG 로 다시 부호화해 받아들인다`() {
        val accepted = intake.accept(MediaBytes(gif1x1))!!

        assertThat(accepted.format).isEqualTo(MediaFormat.PNG)
        assertThat(startsWithPngSignature(accepted.bytes)).isTrue()
        assertThat(accepted.pixelSize).isEqualTo(PixelSize(1, 1))
    }

    @Test
    fun `판별할 수 없는 바이트와 빈 바이트는 받아들이지 않는다`() {
        assertThat(intake.accept(MediaBytes(byteArrayOf(1, 2, 3)))).isNull()
        assertThat(intake.accept(MediaBytes(ByteArray(0)))).isNull()
    }
}
