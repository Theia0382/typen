package com.starpiece.typen.core.rendering.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.rendering.image.ImageDownscale
import com.starpiece.typen.core.rendering.image.PixelSize
import com.starpiece.typen.platform.logging.android.AndroidLogger

/**
 * 인코딩 바이트를 긴 변 상한 안의 비트맵으로 디코드한다 — 이미지 비트맵 캐시와 이미지 LOD 인코더가 같이 쓰는 산식.
 *
 * 원본 크기를 bounds 만 읽어 구하고, 목표 크기([ImageDownscale.targetSize])와 표본 배율([ImageDownscale.sampleSize])로
 * 먼저 읽은 뒤 목표 크기로 정확히 줄인다. 원본 크기를 읽지 못하면 표본 1 · 축소 없이 디코드한다.
 */
internal object DownscaleDecoder {

    private const val TAG = "DownscaleDecoder"

    /**
     * 디코드 결과.
     *
     * @property bitmap 목표 크기의 ARGB_8888 비트맵.
     * @property source 원본 픽셀 크기 — 읽지 못했으면 `null`.
     * @property target 목표 픽셀 크기 — 원본 크기를 읽지 못했으면 `null`.
     * @property sampleSize 표본 배율.
     */
    class Decoded(val bitmap: Bitmap, val source: PixelSize?, val target: PixelSize?, val sampleSize: Int)

    /**
     * [bytes] 를 긴 변 [maxDimension] 이하로 디코드한다. 디코드 · 축소가 실패하면(빈 바이트 · 손상 · 미지원 형식 ·
     * 그 밖의 예외) `null` 이다.
     *
     * @param label 로그에 남길 식별자(참조 키 등).
     * @throws ImageDecodeOutOfMemoryException 디코드 · 축소 중 메모리가 모자란 경우 — 원본 손상이 아니라 기기 상태라
     *   실패와 구별해 알린다. 이미 디코딩한 표본 비트맵은 놓은 뒤 던진다.
     */
    fun decode(bytes: MediaBytes, maxDimension: Int, label: String): Decoded? {
        if (bytes.size == 0) {
            AndroidLogger.warning(TAG, "decode: empty bytes for $label")
            return null
        }
        var decoded: Bitmap? = null
        return try {
            val source = readSourceSize(bytes)
            val target = source?.let { ImageDownscale.targetSize(it, maxDimension) }
            val sampleSize = if (source != null && target != null) ImageDownscale.sampleSize(source, target) else 1
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            decoded = bytes.openStream().use { stream -> BitmapFactory.decodeStream(stream, null, options) }
            if (decoded == null) {
                AndroidLogger.warning(TAG, "decode: BitmapFactory returned null for $label")
                return null
            }
            Decoded(scaleToTarget(decoded, target), source, target, sampleSize)
        } catch (e: OutOfMemoryError) {
            // 축소 단계에서 났으면 이미 디코딩한 표본 비트맵을 놓는다.
            decoded?.recycle()
            AndroidLogger.error(TAG, "decode: Out of memory decoding bitmap for $label", e)
            throw ImageDecodeOutOfMemoryException(label, e)
        } catch (e: Exception) {
            decoded?.recycle()
            AndroidLogger.error(TAG, "decode: Failed to decode bitmap for $label", e)
            null
        }
    }

    /** 원본 픽셀 크기 — bounds 만 디코딩한다. 크기를 읽지 못하면 `null`. */
    private fun readSourceSize(bytes: MediaBytes): PixelSize? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        bytes.openStream().use { stream -> BitmapFactory.decodeStream(stream, null, boundsOptions) }

        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight
        return if (width > 0 && height > 0) PixelSize(width, height) else null
    }

    /**
     * [decoded] 를 [target] 크기로 정확히 줄인다. [target] 이 없거나 이미 같은 크기면 [decoded] 그대로.
     *
     * [Bitmap.createScaledBitmap] 은 요청 크기가 원본과 같으면 원본 인스턴스를 돌려주므로, 다른 인스턴스가 나왔을 때만
     * 표본 비트맵을 놓는다 — 같은 인스턴스를 놓으면 돌려줄 비트맵을 해제하게 된다.
     */
    private fun scaleToTarget(decoded: Bitmap, target: PixelSize?): Bitmap {
        if (target == null || (decoded.width == target.width && decoded.height == target.height)) {
            return decoded
        }
        val scaled = Bitmap.createScaledBitmap(decoded, target.width, target.height, true)
        if (scaled !== decoded) {
            decoded.recycle()
        }
        return scaled
    }
}
