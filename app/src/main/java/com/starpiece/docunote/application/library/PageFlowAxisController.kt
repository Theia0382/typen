package com.starpiece.docunote.application.library

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import kotlinx.coroutines.CoroutineScope

private const val LOG_TAG = "PageFlowAxisController"

/**
 * 항목별 페이지 배열 축(이 문서만의 방향)의 앱 수명 보유자다. [store] 로의 실제 영속은 [applicationScope] 에서
 * 비동기로 실행되며, 그 사이(기록이 아직 디스크에 닿지 않은 창)에도 [read] 가 최신값을 보게 하는 영속 대기 맵 ·
 * 순서 무관 최신값 기록 · 실패 흡수는 [LatestValuePersister] 가 맡는다.
 *
 * 이 클래스는 `EditorViewModel` 이나 `EditorCommand` 를 참조하지 않는다 — 방향 기록은 문서 편집 명령이 아니라
 * 항목의 부가 상태이며, Undo 이력이나 자동 저장 dirty 판정과 무관하다.
 *
 * [store] 쓰기가 실패하면(흡수 · 로그) 화면의 유효 축은 이미 바뀌었고, 다음 진입에서 이전 값으로 열릴 수 있다.
 *
 * @param store 항목별 축 영속 포트.
 * @param applicationScope 앱 수명 스코프. [record] 의 영속 시도가 이 스코프에서 실행된다.
 * @param logger 흡수한 예외를 남기는 로거.
 */
class PageFlowAxisController(
    private val store: PageFlowAxisStore,
    applicationScope: CoroutineScope,
    logger: Logger,
) {

    private val persister = LatestValuePersister(
        applicationScope = applicationScope,
        logger = logger,
        logTag = LOG_TAG,
        label = "페이지 배열 축",
        persist = store::write,
    )

    /**
     * [itemId] 의 축을 [axis] 로 기록한다. 호출은 즉시 반환한다 — 실제 영속은 [applicationScope] 에서 비동기로
     * 진행된다.
     */
    fun record(itemId: String, axis: PageFlowAxis) = persister.submit(itemId, axis)

    /**
     * [itemId] 의 축을 조회한다 — 기록이 없으면 `null`(호출자가 앱 기본 축으로 연다).
     *
     * 진행 중인 기록이 끝나지 않았으면 그 값을, 아니면 [store] 를 읽는다. 그 읽기가 협조적 취소가 아닌 예외로
     * 실패하면 흡수하고 로그를 남긴 뒤 `null` 로 강등한다.
     */
    suspend fun read(itemId: String): PageFlowAxis? = persister.read(itemId) { store.read(itemId) }
}
