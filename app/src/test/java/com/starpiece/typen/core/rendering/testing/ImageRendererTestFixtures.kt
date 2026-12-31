package com.starpiece.typen.core.rendering.testing

import android.graphics.Bitmap
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginal
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import io.mockk.every
import io.mockk.mockk
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [bitmap] 을 원본 비트맵으로 돌려주는 캐시를 단 [ImageRendererImpl].
 *
 * 캐시는 mock 이다 — 그 자리 디코드([ImageBitmapCache.get])와 화면의 기다리지 않는 원본 조회
 * ([ImageBitmapCache.screenOriginal]) 모두 [bitmap] 을 돌려준다. [bitmap] 이 null 이면 그 자리 디코드는
 * null, 화면 원본 조회는 [ScreenOriginal.Undecodable](손상 · 미지원 형식으로 확정 — 대체 표시를 그린다)이다.
 * 렌더러는 dpi 를 받지 않는다 — 렌더 dpi 는 render 호출에 넘기는 매체 컨텍스트가 나른다.
 */
fun rendererWithBitmap(bitmap: Bitmap?): ImageRendererImpl {
    val cache = mockk<ImageBitmapCache>()
    every { cache.get(any(), any()) } returns bitmap
    every { cache.screenOriginal(any(), any(), any()) } returns (bitmap?.let { ScreenOriginal.Ready(it) } ?: ScreenOriginal.Undecodable)
    return ImageRendererImpl(imageBitmapCache = cache, cropGeometry = DefaultImageCropGeometry())
}
