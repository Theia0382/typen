package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap

/**
 * 화면 원본 비트맵 조회([ImageBitmapCache.screenOriginal])의 결과 — 조회는 기다리지 않는다.
 *
 * 디코드 중 메모리가 모자랐던 원본은 따로 값이 없다. 작업자가 진행 중 표시만 지우므로 다음 조회가 [Pending] 으로 다시
 * 요청한다 — 그 사이 화면은 LOD 를 그린다.
 */
sealed interface ScreenOriginal {

    /** 원본 비트맵이 캐시에 있다 — 원본을 그린다. */
    class Ready(val bitmap: Bitmap) : ScreenOriginal

    /** 디코드를 요청했고 아직 비트맵이 없다 — LOD 를 그리고, 준비되면 준비 신호로 다시 그린다. */
    data object Pending : ScreenOriginal

    /** 원본이 손상됐거나 지원하지 않는 형식으로 확정됐다 — 대체 표시를 그리고, 같은 편집 세션에서 다시 디코드하지 않는다. */
    data object Undecodable : ScreenOriginal
}
