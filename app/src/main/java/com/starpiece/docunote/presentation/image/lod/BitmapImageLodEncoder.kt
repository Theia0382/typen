package com.starpiece.docunote.presentation.image.lod

import android.graphics.Bitmap
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.ImageLodEncoder
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.presentation.image.cache.DownscaleDecoder
import com.starpiece.docunote.presentation.image.cache.ImageDecodeOutOfMemoryException
import com.starpiece.docunote.presentation.logging.AndroidLogger
import java.io.ByteArrayOutputStream

/**
 * [ImageLodEncoder] 의 Android 구현 — 원본을 긴 변 [ImageLod.MAX_DIMENSION] 이하로 디코드해 WebP lossy 로 인코딩한다.
 *
 * 디코드 · 축소는 이미지 비트맵 캐시와 같은 산식([DownscaleDecoder] — 목표 크기는
 * [com.starpiece.docunote.domain.image.ImageDownscale.targetSize] 에 LOD 긴 변을 넘긴 값)이다. 인코딩 형식 · 품질은
 * 고정이라 같은 기기 · 같은 원본이면 같은 바이트지만, 기기 코덱이 다르면 바이트가 다를 수 있다. 투명 픽셀은 WebP 가
 * 보존한다.
 *
 * 디코드할 수 없거나(손상 · 미지원 형식) 메모리가 모자라면 [ImageLod.Undecodable] 을 돌려준다 — 예외를 던지지 않는다.
 */
class BitmapImageLodEncoder : ImageLodEncoder {

    override fun encode(body: MediaBody): ImageLod {
        // 디코드 중 메모리 부족도 디코드 실패처럼 Undecodable 로 둔다 — LOD 생성은 출력물이 아니라 문서를 막지 않는다.
        val decoded = try {
            DownscaleDecoder.decode(body.bytes, ImageLod.MAX_DIMENSION, label = "lod")
        } catch (e: ImageDecodeOutOfMemoryException) {
            null
        } ?: return ImageLod.Undecodable
        val bitmap = decoded.bitmap
        return try {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, out)) {
                AndroidLogger.warning(TAG, "encode: compress returned false (${bitmap.width}x${bitmap.height})")
                return ImageLod.Undecodable
            }
            ImageLod.Encoded(MediaBytes(out.toByteArray()), bitmap.width, bitmap.height)
        } catch (e: OutOfMemoryError) {
            AndroidLogger.error(TAG, "encode: Out of memory encoding LOD", e)
            ImageLod.Undecodable
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        private const val TAG = "BitmapImageLodEncoder"

        /** WebP lossy 품질 — 고정. */
        private const val WEBP_QUALITY = 80
    }
}
