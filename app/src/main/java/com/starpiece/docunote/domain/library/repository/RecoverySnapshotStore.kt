package com.starpiece.docunote.domain.library.repository

import com.starpiece.docunote.domain.document.body.BodyOrigins
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.library.model.SaveFailureReason

/**
 * 저장 실패 시점 편집 스냅샷의 격리 보존 포트.
 *
 * [SaveFailureStore] 가 실패 "사실"(시각 + 원인 분류)만 보유하는 것과 달리, 본 포트는
 * 실패 시점의 편집 문서 **본문 전체**를 별도 사이드카 위치에 보존한다 — 저장이 계속
 * 실패하는 동안에도 마지막으로 성공한 본 파일과 무관하게 그 시점 편집 내용을 되찾을 수
 * 있게 하기 위함이다. 두 포트는 서로 독립적으로 기록·소거되며, 한쪽의 실패가 다른 쪽의
 * 성패를 좌우하지 않는다.
 *
 * # 격리
 *
 * 본 포트가 다루는 사이드카는 본 `.dnote` 파일과 **완전히 분리된 위치**에 보존되고,
 * 사이드카에 기록되는 문서는 도메인 검증(관계 invariant)을 통과했다는 보장이 없는
 * 상태 그대로 담긴다 — 저장 실패 시점의 편집은 저장 게이트를 통과하지 못했을 수 있는
 * 일시적 상태를 포함할 수 있기 때문이다. 이 격리가 본 파일의 무결성에 어떤 영향도
 * 주지 않는다.
 *
 * # 제시 규칙 — 항목당 최대 1건, 계보가 끊기면 제시하지 않는다
 *
 * [record] 는 항목당 항상 최신 1세대만 남긴다 — 이전에 기록된 사이드카가 있으면
 * 그 세대를 교체한다. [findProposable] 은 사이드카 기록 시점의 본 파일 상태와 현재의
 * 본 파일 상태를 대조하여, 본 파일이 그 사이 다른 성공 저장으로 갱신됐거나 아예
 * 사라졌으면(계보가 끊겼으면) 제시 대상에서 제외하고 그 사이드카를 스스로 소거한다 —
 * 호출자는 판정 결과(제시 가능 여부)만 받는다.
 *
 * 다만 본 파일을 **편집 내용과 무관하게** 다시 쓰는 경로(이름 변경)는 [rewriteMainPreservingLineage] 로 쓴다 —
 * 그 쓰기는 사이드카의 내용을 승계하지 않으므로 계보를 끊지 않고 이월한다. 그러지 않으면 이름 변경 한 번에
 * 미선택 사이드카가 다음 조회에서 소거된다.
 *
 * # ISP
 *
 * 소비자는 세 갈래 — 저장 흐름 협력자(기록/소거), 재진입 표출 host(조회/읽기/폐기),
 * 라이브러리 저장소(항목 정리 소거 · orphan 일괄 소거 · 이름 변경의 비승계 재기록) — 이지만 전 연산이
 * "복구 스냅샷 1개의 수명"이라는 단일 응집이라 인터페이스를 분리하지 않는다.
 *
 * @see SaveFailureStore
 * @see RecoverySnapshotMeta
 */
interface RecoverySnapshotStore {

    /**
     * 저장 실패 시점의 [document] 를 기록한다 — 항상 최신 1세대만 유지한다. 기록 도중
     * 중단되면 구·신 어느 세대도 제시되지 않고 다음 조회에서 소거된다(불완전 쌍 축약) —
     * "이전 세대를 원자적으로 교체"하는 것이 아니라 "구 세대를 먼저 무효화한 뒤 신 세대를
     * 쓴다"에 가깝다.
     *
     * # 예외 계약
     *
     * 구현은 I/O 실패로 **던질 수 있다** — 호출자가 개별 흡수한다. 스냅샷 보존은 저장
     * 실패의 보조 방어선이므로, 보존 자체의 실패가 호출자의 주 흐름(저장 실패 비전파
     * 계약)을 깨뜨려서는 안 된다.
     *
     * @param itemId 저장 대상 항목 ID
     * @param document 실패 시점의 편집 문서 (도메인 관계 invariant 미검증 상태일 수 있음)
     * @param origins [document] 의 획 · 이미지 원본 출처 — [document] 와 한 쌍인 저장소(메모리 원본은 부호화, 옛 컨테이너
     *   원본은 옮겨 쓰기)
     * @param failedAt 실패 시각 (epoch millis)
     * @param reason 실패 원인 — 분류와 진단 코드 (실패 마커와 같은 값)
     */
    suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason)

    /**
     * [itemId] 에 제시 가능한 복구 스냅샷이 있는지 조회한다.
     *
     * 본 파일이 존재하고 그 상태가 사이드카 기록 시점과 일치할 때만 [RecoverySnapshotMeta]
     * 를 반환한다 — 본 파일이 없거나(계보 없음) 그 사이 다른 저장으로 상태가 바뀌었으면
     * (계보 단절) 제시하지 않고 그 사이드카를 소거한 뒤 `null` 을 반환한다. 판정 산식은
     * 구현 내부에 봉인되며 호출자는 결과만 소비한다.
     *
     * # 예외 계약
     *
     * [SaveFailureStore.get] 과 동형이다 — 구현은 협조적 취소를 제외하면 **던지지
     * 않는다**. 손상되어 읽을 수 없는 사이드카는 예외가 아니라 `null`(제시 없음)로
     * 축약한다.
     *
     * @param itemId 대상 항목 ID
     * @return 제시 가능하면 [RecoverySnapshotMeta], 아니면 `null`
     */
    suspend fun findProposable(itemId: String): RecoverySnapshotMeta?

    /**
     * [itemId] 의 본 파일을 내용 승계 없이 다시 쓴다([write]) — 이름 변경처럼 편집 내용과 무관한 재기록.
     *
     * 쓰기 직전 본 파일이 사이드카 기록 당시와 같은 상태였으면(제시 가능한 계보), 쓰기 뒤 상태로 그 계보를
     * 옮긴다 — 다음 [findProposable] 이 그 사이드카를 계속 제시한다. 이미 계보가 끊긴 사이드카 · 사이드카가
     * 없는 항목은 그대로 둔다(끊긴 사이드카는 다음 판정이 소거한다). 판정 산식은 구현 내부에 봉인된다.
     *
     * 구현은 [write] 를 정확히 한 번 부른다 — 부르지 않으면 호출자의 재기록이 조용히 빠진다.
     *
     * # 예외 계약
     *
     * [write] 의 예외 · 취소는 그대로 전파되며, 그때는 아무것도 옮기지 않는다. 계보 기록 자체의 실패는
     * 흡수한다 — 재기록 성공을 뒤집지 않는다(옮기지 못한 사이드카는 다음 판정이 계보 단절로 소거한다).
     *
     * @param itemId 대상 항목 ID
     * @param write 본 파일을 다시 쓰는 동작
     * @return [write] 의 반환값
     */
    suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T

    /**
     * 사용자가 복구를 선택했을 때 사이드카 문서 본문을 읽는다.
     *
     * 도메인 검증을 우회하는 read 표면을 경유한다 — 반환되는 문서 값은 관계
     * invariant 를 만족한다는 보장이 없다. 문서 값과 그 원본 본문 저장소를 한 쌍으로 돌려주며, 닫는 책임은
     * 받은 쪽에 있다. 원본은 본문 항목까지 읽어 검증하되 메모리에 올리지 않고 돌려준다 — 원본을 읽을 수 없는 payload 도 손상이고,
     * 무엇을 메모리에 둘지는 받는 쪽이 정한다.
     *
     * # 예외 계약
     *
     * [findProposable] 과 동형이다 — 협조적 취소를 제외하면 던지지 않는다. 다만 읽기
     * 실패(손상된 payload)는 저장소가 **그 사이드카 양 파일을 소거한 뒤** `null` 을
     * 반환한다 — 읽을 수 없는 사이드카는 복구 수단이 없고, 잔존시키면 재진입마다 다시
     * 제시되는 상태가 되기 때문이다. 처분 판정은 저장소 내부에 봉인되고, 호출자는
     * 실패 사실 표출만 담당한다.
     *
     * @param itemId 대상 항목 ID
     * @return 정상 읽기 시 [OpenedDocument], 사이드카가 없거나 손상됐으면 `null`
     */
    suspend fun readDocument(itemId: String): OpenedDocument?

    /**
     * [itemId] 의 사이드카를 소거한다 (멱등) — 저장 성공, 사용자의 복구 폐기 선택,
     * 문서 삭제 훅에서 호출한다.
     *
     * # 예외 계약
     *
     * [record] 와 동형이다 — 구현은 I/O 실패로 던질 수 있고 호출자가 흡수한다. 다만
     * 이 호출이 저장 **성공 확정 이후**의 정리 단계로 쓰이는 경로에서는, 그 실패가
     * 저장 성공 판정을 뒤집어서는 안 된다 — 호출자가 독립 블록으로 감싼다.
     *
     * @param itemId 대상 항목 ID
     */
    suspend fun clear(itemId: String)

    /**
     * 현재 살아있는 항목 집합([liveItemIds]) 밖의 사이드카를 일괄 소거한다.
     *
     * 항목별 훅(저장 성공 소거·삭제 훅·복구 폐기)이 놓친 사이드카(예: 소거 호출이 흡수된
     * I/O 실패로 남은 잔존물)를 라이브러리 로드 경로마다 회수하는 정리 sweep 이다 — 열람용
     * 열거가 아니라 처분 전용이므로 조회 표면(itemId 단건 유지)의 경계를 침범하지 않는다.
     *
     * # 예외 계약
     *
     * 구현은 던질 수 있고 호출자(라이브러리 로드 경로)가 흡수한다.
     *
     * @param liveItemIds 현재 인덱스에 존재하는 항목 ID 전체
     */
    suspend fun purgeOrphans(liveItemIds: Set<String>)
}

/**
 * 복구 제안 표출에 필요한 최소 메타.
 *
 * 사이드카 기록 시점의 본 파일 상태(세대 식별자)는 여기 포함되지 않는다 — 그 값은
 * [RecoverySnapshotStore] 구현 내부 wire 필드로만 존재하며, 대조 판정 자체가 저장소
 * 내부에 봉인되어 domain 소비자에게 노출되지 않는다.
 *
 * @property failedAt 실패 시각 (epoch millis)
 * @property reason 실패 원인 — 분류와 진단 코드([SaveFailureReason])
 */
data class RecoverySnapshotMeta(val failedAt: Long, val reason: SaveFailureReason)
