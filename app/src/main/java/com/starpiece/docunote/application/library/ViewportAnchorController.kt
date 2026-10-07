package com.starpiece.docunote.application.library

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
import kotlinx.coroutines.CoroutineScope

private const val LOG_TAG = "ViewportAnchorController"

/**
 * 항목별 마지막 뷰포트 앵커의 앱 수명 보유자다. [store] 로의 실제 영속은 [applicationScope]
 * 에서 비동기로 실행되며, 그 사이(진행 중인 기록이 아직 디스크에 닿지 않은 창)에도 [read] 가
 * 최신값을 보게 하는 영속 대기 맵 · 순서 무관 최신값 기록 · 실패 흡수는 [LatestValuePersister]
 * 가 맡는다 — 이 클래스는 목표 상태(앵커 기록 또는 지움)와 그 영속 동작만 정한다.
 *
 * 이 클래스는 `EditorViewModel` 이나 `EditorCommand` 를 참조하지 않는다 — 뷰포트 위치 기록은
 * 문서 편집 명령이 아니라 항목의 부가 상태이며, Undo 이력이나 자동 저장 dirty 판정과 무관하다.
 *
 * @param store 항목별 앵커 영속 포트.
 * @param applicationScope 앱 수명 스코프. [record] 의 영속 시도가 이 스코프에서 실행돼, 호출자
 *   (Compose 컴포지션)의 수명보다 오래 산다.
 * @param logger 흡수한 예외를 남기는 로거.
 */
class ViewportAnchorController(
    private val store: ViewportAnchorStore,
    applicationScope: CoroutineScope,
    logger: Logger,
) {

    /** [record] 의 목표 상태 — 앵커 기록 또는 지움. */
    private sealed class PendingTarget {
        data class Record(val anchor: ViewportAnchor) : PendingTarget()
        data object Clear : PendingTarget()
    }

    private val persister = LatestValuePersister<PendingTarget>(
        applicationScope = applicationScope,
        logger = logger,
        logTag = LOG_TAG,
        label = "뷰포트 앵커",
        persist = { itemId, target ->
            when (target) {
                is PendingTarget.Record -> store.write(itemId, target.anchor)
                PendingTarget.Clear -> store.clear(itemId)
            }
        },
    )

    /**
     * [itemId] 의 뷰포트 앵커를 [anchor] 로 갱신한다 — `null` 은 지움(순수 fit-whole 세션 ·
     * 손상 사이드카 정리)을 뜻한다.
     *
     * 호출은 즉시 반환한다 — 실제 영속은 [applicationScope] 에서 비동기로 진행된다.
     *
     * @param itemId 대상 항목 ID
     * @param anchor 기록할 앵커, 또는 지우려면 `null`
     */
    fun record(itemId: String, anchor: ViewportAnchor?) {
        persister.submit(itemId, if (anchor != null) PendingTarget.Record(anchor) else PendingTarget.Clear)
    }

    /**
     * [itemId] 의 뷰포트 앵커를 조회한다.
     *
     * 진행 중인 [record] 시도가 아직 끝나지 않았으면 그 목표 상태를(지움 목표면 `null`), 아니면 [store] 를
     * 읽는다. 그 읽기가 협조적 취소가 아닌 예외로 실패하면 흡수하고 로그를 남긴 뒤 `null` 로 강등한다.
     *
     * @param itemId 대상 항목 ID
     * @return 해상된 앵커, 또는 없거나 읽을 수 없으면 `null`
     */
    suspend fun read(itemId: String): ViewportAnchor? =
        when (val target = persister.read(itemId) { store.read(itemId)?.let { PendingTarget.Record(it) } }) {
            is PendingTarget.Record -> target.anchor
            PendingTarget.Clear, null -> null
        }
}
