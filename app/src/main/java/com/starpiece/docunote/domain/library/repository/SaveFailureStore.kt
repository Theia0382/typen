package com.starpiece.docunote.domain.library.repository

/**
 * 문서 저장 실패 "사실"의 영속 기록 포트.
 *
 * 문서 스냅샷 보존이 아니다 — 실패 시각과 원인 한 줄만 보유하며 문서 본문은 담지 않는다.
 * 실패 스냅샷 보존(복구 UX)은 이 포트의 책임 밖이며 별도 기능으로 다뤄진다.
 *
 * 세션 내 지속 상태([com.starpiece.docunote.application.autosave.SavingState])와 역할이
 * 다르다 — 저 상태는 프로세스 생존 중 관측이고, 본 포트는 세션(프로세스) 경계를 넘는 관측
 * (재진입 시 "지난 세션에서 저장이 실패했다"는 사실 표출)을 담당한다.
 *
 * @see SaveFailureRecord
 */
interface SaveFailureStore {

    /**
     * 저장 실패 직후 실패 사실을 기록한다.
     *
     * 동일 실패가 지속되는 동안 반복 호출하지 않는 것(재write 방지)은 호출자 책임이다 —
     * 이 인터페이스 자체는 멱등성이나 빈도 제약을 강제하지 않는다.
     *
     * # 예외 계약
     *
     * 구현은 I/O 실패(디스크 풀 등)로 **던질 수 있다** — 호출자가 흡수한다. 이 포트는 저장
     * 실패를 "관측 가능하게" 만드는 보조 경로이므로, 기록 실패가 호출자의 주 흐름(저장 실패
     * 비전파 계약)을 깨뜨려서는 안 된다.
     *
     * @param itemId 저장 대상 항목 ID
     * @param record 실패 시각 + 원인 1줄
     */
    suspend fun record(itemId: String, record: SaveFailureRecord)

    /**
     * 다음 저장 성공 시 또는 문서 삭제 시 호출 — 기록을 해소한다.
     *
     * 기록이 없는 상태에서 호출해도 안전하다 (멱등).
     *
     * # 예외 계약
     *
     * [record] 와 동형이다 — 구현은 I/O 실패로 **던질 수 있고, 호출자가 흡수한다**. 다만
     * 흡수의 이유가 [record] 와 다르다: `clear` 는 저장이 **성공한 뒤**의 정리 단계이므로,
     * 그 실패가 저장 성공 판정을 뒤집거나 실패 마커 기록을 유발해서는 안 된다. 호출자는
     * 성공 확정 이후의 독립 블록에서 이 호출을 감싼다.
     *
     * @param itemId 대상 항목 ID
     */
    suspend fun clear(itemId: String)

    /**
     * 세션 밖 표출(재진입 시 조회)에 사용한다.
     *
     * 조회는 기록을 소거하지 않는다 — 해소는 오직 다음 저장 성공 또는 [clear] 명시 호출로만
     * 일어난다.
     *
     * # 예외 계약
     *
     * [record] / [clear] 와 **반대**다 — 구현은 협조적 취소를 제외하면 **던지지 않는다**.
     * 읽기 실패·손상 payload 는 예외가 아니라 `null`(기록 없음)로 축약한다. 소비처가 Editor
     * 진입 시점의 표출 경로라 호출자가 예외 처리 없이 호출하며, 여기서 던지면 손상된 마커
     * 하나가 문서 진입 자체를 막는 크래시로 번지기 때문이다 — 실패 사실을 잃는 쪽이
     * 문서 접근을 잃는 쪽보다 낫다는 것이 이 비대칭의 근거다.
     *
     * @param itemId 대상 항목 ID
     * @return 기록이 있으면 [SaveFailureRecord], 없거나 읽을 수 없으면 `null`
     */
    suspend fun get(itemId: String): SaveFailureRecord?
}

/**
 * 저장 실패 사실의 최소 기록.
 *
 * @property failedAt 실패 시각 (epoch millis)
 * @property reason 실패 원인 한 줄 (message 우선, 없으면 예외 클래스명). 개행 없는 단일 행에
 *   길이 상한이 적용된 형태여야 한다 — 정규화 책임은 생산자에게 있다
 *   ([com.starpiece.docunote.application.autosave.AutoSaveController] 의 `normalizeReason`).
 */
data class SaveFailureRecord(val failedAt: Long, val reason: String)
