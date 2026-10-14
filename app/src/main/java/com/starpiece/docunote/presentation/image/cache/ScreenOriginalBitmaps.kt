package com.starpiece.docunote.presentation.image.cache

import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import kotlinx.coroutines.flow.StateFlow

/**
 * 편집 화면이 화면 원본 비트맵에 대해 아는 면 — 준비 신호 · 보존 범위 · 준비 대기. 구현은 [ImageBitmapCache].
 *
 * 화면은 원본 비트맵을 그리기 밖 작업자에서 디코드한다. 그리기는 준비 전이면 LOD 를 그리고, 준비되면 [readyEpoch] 가 올라
 * 그 값을 그리기 단계에서 읽는 곳이 다시 그린다.
 */
interface ScreenOriginalBitmaps {

    /**
     * 화면 원본 비트맵 하나가 준비되거나 손상으로 확정될 때마다 1 오르는 값. 작업자 스레드에서 오르므로 메인 문맥에서 모은다.
     * 디코드 중 메모리 부족 · 요청 버림 · 편집 세션 해제는 올리지 않는다(올리면 다시 그리기가 같은 결말을 다시 요청한다).
     */
    val readyEpoch: StateFlow<Long>

    /**
     * 보존 범위 — 이 키들의 원본 비트맵은 LRU 가 밀어내지 않는다. 범위 밖이 된 비트맵은 LRU 로 돌아간다.
     * 같은 집합(원본 키 인스턴스 기준)이면 아무것도 하지 않는다. 작업자는 요청 뒤 범위가 바뀌어 밖이 된 키의 대기 요청을
     * 디코드하지 않고 버린다 — 요청 뒤 범위가 바뀌지 않았으면 버리지 않는다(범위 갱신이 그 요청을 낸 그리기보다 늦게 오는
     * 경우). 캐시는 키를 약한 참조로만 기억한다.
     */
    fun retain(keys: Set<MediaBodyKey>)

    /**
     * [bodies] 의 화면 원본 비트맵 디코드를 요청하고 요청마다 끝날 때까지(준비 · 손상 · 메모리 부족 · 버림 · 해제) 기다린다.
     * 준비 여부는 돌려주지 않는다 — 기다린 뒤 렌더러가 캐시를 다시 조회한다.
     *
     * @param session 요청을 내는 화면의 세션 표지 — 편집 ViewModel 의 원본 조회(화면 매체 문맥의 `bodies`). 그 세션이 해제되면
     *   요청이 버려지고 대기가 끝난다.
     */
    suspend fun awaitDecoded(bodies: Map<MediaBodyKey, MediaBody>, session: BodyLookup)
}
