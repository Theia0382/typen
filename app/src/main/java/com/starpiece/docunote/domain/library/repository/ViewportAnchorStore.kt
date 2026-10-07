package com.starpiece.docunote.domain.library.repository

import com.starpiece.docunote.domain.layout.ViewportAnchor

/**
 * 항목별 마지막 뷰포트 앵커의 영속 기록 포트.
 *
 * 문서를 마지막으로 보던 화면 지점([ViewportAnchor] — 페이지 식별자·평탄 순번·page-local EMU
 * 점, 배율 없음)을 앱 로컬(기기별)로 보존한다. `.dnote` 컨테이너 밖의 사이드카이며 wire
 * 포맷·자동 저장 dirty 판정·썸네일·수정일 어느 것과도 무관하다 — 뷰포트 위치만 스칠 뿐
 * 문서 편집이 아니다.
 *
 * # 세션 안 최신값과의 관계
 *
 * 이 포트는 디스크 저장소 접근만 담당한다. 프로세스 생존 중 진행 중인 기록을 다음 조회가
 * 먼저 보게 하는 책임([com.starpiece.docunote.application.library.ViewportAnchorController]
 * 가 쓰는 [com.starpiece.docunote.application.library.LatestValuePersister] 의 영속 대기 맵)은
 * 이 포트의 소비자가 진다 — 포트 자체는 호출 순서·최신성을 보장하지 않는다.
 *
 * @see SaveFailureStore [read] / [write] / [clear] 의 예외 계약 비대칭이 그 포트의
 *   [SaveFailureStore.get] / [SaveFailureStore.record] / [SaveFailureStore.clear] 와 동형이다.
 */
interface ViewportAnchorStore {

    /**
     * [itemId] 의 마지막 뷰포트 앵커를 조회한다.
     *
     * 재열기·재생성 시 초기 배치의 입력으로 쓰인다.
     *
     * # 예외 계약
     *
     * 구현은 협조적 취소를 제외하면 **던지지 않는다**. 손상된 payload·해석 불가·부재는
     * 모두 예외가 아니라 `null`(앵커 없음)로 축약한다. 소비처가 문서 진입 경로라 예외
     * 처리 없이 호출하며, 여기서 던지면 손상된 사이드카 하나가 문서 진입 자체를 막는
     * 크래시로 번진다 — 앵커를 잃는 쪽(fit-whole 진입으로 강등)이 문서 접근을 잃는
     * 쪽보다 낫다는 것이 이 비대칭의 근거다.
     *
     * @param itemId 대상 항목 ID
     * @return 앵커가 있으면 [ViewportAnchor], 없거나 읽을 수 없으면 `null`
     */
    suspend fun read(itemId: String): ViewportAnchor?

    /**
     * [itemId] 의 마지막 뷰포트 앵커를 기록한다 — 항상 최신 1건으로 이전 기록을 교체한다.
     *
     * # 예외 계약
     *
     * 구현은 I/O 실패로 **던질 수 있다** — 호출자
     * ([com.starpiece.docunote.application.library.ViewportAnchorController])가 흡수한다.
     * 뷰포트 위치 기록의 실패가 편집·저장 흐름을 깨뜨려서는 안 된다.
     *
     * @param itemId 대상 항목 ID
     * @param anchor 기록할 앵커
     */
    suspend fun write(itemId: String, anchor: ViewportAnchor)

    /**
     * [itemId] 의 기록을 지운다 (멱등).
     *
     * 사용자가 뷰포트를 옮기지 않은 채(무기록) 이탈한 세션의 정리, 손상 사이드카 정리,
     * 문서 삭제 훅과 Missing reconcile(디스크에서 사라진 항목 제거) 훅이 함께 쓴다.
     *
     * # 예외 계약
     *
     * [write] 와 동형이다 — 구현은 I/O 실패로 던질 수 있고 호출자가 흡수한다.
     *
     * @param itemId 대상 항목 ID
     */
    suspend fun clear(itemId: String)

    /**
     * 현재 살아있는 항목 집합([liveItemIds]) 밖의 사이드카를 일괄 소거한다.
     *
     * [RecoverySnapshotStore.purgeOrphans] 와 동형의 정리 sweep — 항목별 훅(삭제 · Missing
     * reconcile)이 놓친 잔존물(예: 비동기 기록이 삭제보다 늦게 착지한 경우)을 라이브러리
     * 로드 경로마다 회수한다. 이름 변경은 항목 ID 를 바꾸지 않으므로 사이드카를 건드리지 않는다.
     *
     * # 예외 계약
     *
     * 구현은 던질 수 있고 호출자(라이브러리 로드 경로)가 흡수한다.
     *
     * @param liveItemIds 현재 인덱스에 존재하는 항목 ID 전체
     */
    suspend fun purgeOrphans(liveItemIds: Set<String>)
}
