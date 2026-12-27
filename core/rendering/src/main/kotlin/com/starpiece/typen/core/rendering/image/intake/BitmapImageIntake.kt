package com.starpiece.typen.core.rendering.image.intake

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.starpiece.typen.core.document.format.MediaFormat
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.rendering.image.AcceptedImage
import com.starpiece.typen.core.rendering.image.ImageDownscale
import com.starpiece.typen.core.rendering.image.ImageIntake
import com.starpiece.typen.core.rendering.image.PixelSize
import com.starpiece.typen.core.rendering.image.cache.DownscaleDecoder
import com.starpiece.typen.core.rendering.image.cache.ImageDecodeOutOfMemoryException
import com.starpiece.typen.platform.logging.android.AndroidLogger
import java.io.ByteArrayOutputStream

/**
 * [ImageIntake] 의 Android 구현 — 플랫폼 디코더로 바이트의 형식을 판별하고, [MediaFormat] 밖의 형식은 다시 부호화한다.
 *
 * 1. bounds 만 디코드해 픽셀 크기와 디코더가 판별한 MIME(`BitmapFactory.Options.outMimeType`)을 읽는다. 읽지 못하면
 *    받아들이지 않는다.
 * 2. 판별 MIME 이 [MediaFormat] 셋 중 하나면 바이트를 그대로 받는다 — 해상도 상한을 두지 않는다.
 * 3. 그 밖(GIF · BMP · HEIF · AVIF · ICO 등)은 이미지 비트맵 캐시와 같은 산식([DownscaleDecoder])으로 긴 변
 *    [ImageDownscale.MAX_DIMENSION] 이하로 디코드해 다시 부호화한다. 앱의 원본 디코드(화면 · PDF · 썸네일)가 모두 이 상한으로
 *    디코드하므로 그보다 큰 해상도는 쓰이지 않는다. 대상 형식은 비트맵에 알파가 있거나 무손실 원천([LOSSLESS_SOURCE_MIME_TYPES])
 *    이면 PNG, 아니면 JPEG(품질 [JPEG_QUALITY])이다 — 그래픽은 무손실로, 사진은 작게.
 *
 * 디코드 · 부호화가 실패하거나 메모리가 모자라면 null 이다 — 예외를 던지지 않는다. 다시 부호화한 바이트는 기기 코덱에 따라
 * 다를 수 있다 — 결정론은 입력(원본 · 긴 변 상한 · 대상 형식 규칙 · 품질)에만 걸린다.
 */
class BitmapImageIntake : ImageIntake {

    override fun accept(bytes: MediaBytes): AcceptedImage? {
        if (bytes.size == 0) {
            AndroidLogger.warning(TAG, "accept: empty bytes")
            return null
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        bytes.openStream().use { stream -> BitmapFactory.decodeStream(stream, null, bounds) }
        val sourceMimeType = bounds.outMimeType
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || sourceMimeType == null) {
            AndroidLogger.warning(TAG, "accept: undecodable bounds ${bounds.outWidth}x${bounds.outHeight}, mime=$sourceMimeType")
            return null
        }

        MediaFormat.ofMimeType(sourceMimeType)?.let { format ->
            return AcceptedImage(bytes, format, PixelSize(bounds.outWidth, bounds.outHeight))
        }
        return reencode(bytes, sourceMimeType)
    }

    /** [MediaFormat] 밖의 [sourceMimeType] 바이트를 긴 변 상한 안에서 PNG 또는 JPEG 로 다시 부호화한다. */
    private fun reencode(bytes: MediaBytes, sourceMimeType: String): AcceptedImage? {
        val decoded = try {
            DownscaleDecoder.decode(bytes, ImageDownscale.MAX_DIMENSION, label = "intake $sourceMimeType")
        } catch (e: ImageDecodeOutOfMemoryException) {
            null
        } ?: return null
        val bitmap = decoded.bitmap
        return try {
            val (format, compressFormat) =
                if (bitmap.hasAlpha() || sourceMimeType in LOSSLESS_SOURCE_MIME_TYPES) {
                    MediaFormat.PNG to Bitmap.CompressFormat.PNG
                } else {
                    MediaFormat.JPEG to Bitmap.CompressFormat.JPEG
                }
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(compressFormat, JPEG_QUALITY, out)) {
                AndroidLogger.warning(TAG, "reencode: compress returned false ($sourceMimeType → ${format.mimeType})")
                return null
            }
            AcceptedImage(MediaBytes(out.toByteArray()), format, PixelSize(bitmap.width, bitmap.height))
        } catch (e: OutOfMemoryError) {
            AndroidLogger.error(TAG, "reencode: Out of memory encoding $sourceMimeType", e)
            null
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        private const val TAG = "BitmapImageIntake"

        /** 다시 부호화하는 JPEG 의 품질 — 고정. PNG 는 무손실이라 품질 인자를 쓰지 않는다. */
        private const val JPEG_QUALITY = 90

        /** 무손실 그래픽 원천의 디코더 MIME — 알파가 없어도 PNG 로 다시 부호화한다. */
        private val LOSSLESS_SOURCE_MIME_TYPES = setOf("image/gif", "image/bmp", "image/x-ico", "image/vnd.wap.wbmp")
    }
}
