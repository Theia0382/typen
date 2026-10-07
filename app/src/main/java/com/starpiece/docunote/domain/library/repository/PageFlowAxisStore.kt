package com.starpiece.docunote.domain.library.repository

import com.starpiece.docunote.domain.layout.PageFlowAxis

/**
 * 항목별 페이지 배열 축(이 문서만의 방향)의 영속 기록 포트.
 *
 * 문서마다 사용자가 고른 축을 앱 로컬(기기별)로 보존한다. `.dnote` 컨테이너 밖의 사이드카이며 wire 포맷·자동
 * 저장 dirty 판정·썸네일·수정일 어느 것과도 무관하다 — 화면 배치만 정할 뿐 문서 편집이 아니다. 기록이 없는
 * 문서는 앱 기본 축으로 열린다.
 *
 * # 세션 안 최신값과의 관계
 *
 * 이 포트는 디스크 저장소 접근만 담당한다. 진행 중인 기록을 다음 조회가 먼저 보게 하는 책임
 * ([com.starpiece.docunote.application.library.PageFlowAxisController] 가 쓰는
 * [com.starpiece.docunote.application.library.LatestValuePersister] 의 영속 대기 맵)은 이 포트의 소비자가 진다.
 *
 * @see ViewportAnchorStore [read] / [write] / [clear] / [purgeOrphans] 의 예외 계약이 그 포트와 같다.
 */
interface PageFlowAxisStore {

    /**
     * [itemId] 의 축을 조회한다 — 편집 진입 경로가 그 문서를 열 축을 정할 때 쓴다.
     *
     * 구현은 협조적 취소를 제외하면 **던지지 않는다**. 손상 · 모르는 값 · 부재는 모두 `null`(기록 없음 — 앱
     * 기본 축으로 연다)로 축약한다 — 사이드카 하나가 문서 진입을 막아서는 안 된다.
     */
    suspend fun read(itemId: String): PageFlowAxis?

    /** [itemId] 의 축을 [axis] 로 기록한다(교체). 구현은 I/O 실패로 던질 수 있고 호출자가 흡수한다. */
    suspend fun write(itemId: String, axis: PageFlowAxis)

    /** [itemId] 의 기록을 지운다(멱등) — 문서 삭제 · Missing reconcile 훅. 던질 수 있고 호출자가 흡수한다. */
    suspend fun clear(itemId: String)

    /**
     * 살아있는 항목 집합([liveItemIds]) 밖의 기록을 일괄 소거한다 — 항목별 훅이 놓친 잔존물을 라이브러리 로드
     * 경로마다 회수한다. 던질 수 있고 호출자가 흡수한다.
     */
    suspend fun purgeOrphans(liveItemIds: Set<String>)
}
