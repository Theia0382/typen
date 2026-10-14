package com.starpiece.docunote.domain.document.body

import com.starpiece.docunote.domain.image.model.MediaBytes

/**
 * 이미지 LOD — 이미지 원본([MediaBody])에서 [ImageLodEncoder] 가 만든 저용량 상세판. 원본이 메모리에 없거나
 * 원본 비트맵이 준비되기 전에 화면이 원본 대신 그린다.
 */
sealed interface ImageLod {

    /**
     * 긴 변을 [MAX_DIMENSION] 이하로 줄인 WebP lossy 인코딩.
     *
     * @property bytes 인코딩 바이트.
     * @property widthPx 픽셀 폭(1 이상).
     * @property heightPx 픽셀 높이(1 이상).
     */
    class Encoded(val bytes: MediaBytes, val widthPx: Int, val heightPx: Int) : ImageLod {
        init {
            require(widthPx >= 1 && heightPx >= 1) { "ImageLod size must be positive (got ${widthPx}x$heightPx)" }
        }
    }

    /** 원본을 디코드할 수 없다 — 화면은 원본 디코드 실패와 같은 대체 표시를 그린다. 문서는 그대로 열린다. */
    data object Undecodable : ImageLod

    companion object {
        /**
         * LOD 의 긴 변 상한 (px).
         *
         * 기준: 원본 긴 변 상한([com.starpiece.docunote.domain.image.ImageDownscale.MAX_DIMENSION])이 최저 배율
         * ([com.starpiece.docunote.domain.layout.TransformState.MIN_SCALE])에서 화면에 차지하는 px 이상이고(그 배율에서
         * LOD 의 해상도가 원본이 표시되는 해상도 이상), LOD 바이트가 원본의 5 % 이하인 값 가운데 가장 작은 값이다.
         * 두 상수 가운데 하나가 바뀌면 이 값을 다시 정한다.
         */
        const val MAX_DIMENSION: Int = 512
    }
}
