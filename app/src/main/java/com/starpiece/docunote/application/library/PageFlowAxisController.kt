package com.starpiece.docunote.application.library

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

private const val LOG_TAG = "PageFlowAxisController"

/**
 * 항목별 페이지 배열 축(이 문서만의 방향)의 앱 수명 보유자다. [store] 로의 실제 영속은 [applicationScope] 에서
 * 비동기로 실행되며, 그 사이(기록이 아직 디스크에 닿지 않은 창)에도 [read] 가 최신값을 보게 하는 **영속 대기
 * 맵**을 이 클래스가 단독으로 소유한다.
 *
 * 이 클래스는 `EditorViewModel` 이나 `EditorCommand` 를 참조하지 않는다 — 방향 기록은 문서 편집 명령이 아니라
 * 항목의 부가 상태이며, Undo 이력이나 자동 저장 dirty 판정과 무관하다.
 *
 * # 영속 대기 맵과 순서 무관 최신값 기록
 *
 * [ViewportAnchorController] 와 같은 규칙이다. [record] 는 호출 즉시 맵에 목표값을 적고, [applicationScope] 에서
 * [mutex] 로 감싼 구간 안에서 **그 시점 맵의 최신값**을 읽어 [store] 에 반영한다 — 같은 항목의 기록이 어떤
 * 순서로 완료되든 마지막에 적힌 값이 최종 반영된다. 시도가 끝나면 그 시도가 읽어 반영한 값이 아직 맵의 최신값일
 * 때만 compare-and-remove 로 뺀다 — 맵은 영속 시도가 끝나지 않은 항목만 보유한다(앱 수명 상태의 크기 상한).
 *
 * [store] 쓰기가 협조적 취소가 아닌 예외로 실패하면 흡수하고 [logger] 에 남긴다 — 화면의 유효 축은 이미 바뀌었고,
 * 다음 진입에서 이전 값으로 열릴 수 있다.
 *
 * @param store 항목별 축 영속 포트.
 * @param applicationScope 앱 수명 스코프. [record] 의 영속 시도가 이 스코프에서 실행된다.
 * @param logger 흡수한 예외를 남기는 로거.
 */
class PageFlowAxisController(
    private val store: PageFlowAxisStore,
    private val applicationScope: CoroutineScope,
    private val logger: Logger,
) {

    /** 영속 시도가 아직 끝나지 않은 항목만 담는 맵. */
    private val pending = ConcurrentHashMap<String, PageFlowAxis>()

    /** [store] 로의 실제 영속 시도를 직렬화해, 항목별 최종 상태가 마지막 목표값으로 수렴하게 한다. */
    private val mutex = Mutex()

    /**
     * [itemId] 의 축을 [axis] 로 기록한다. 호출은 즉시 반환한다 — 실제 영속은 [applicationScope] 에서 비동기로
     * 진행된다.
     */
    fun record(itemId: String, axis: PageFlowAxis) {
        pending[itemId] = axis
        applicationScope.launch {
            // 이 시도가 맵에서 읽어 저장소에 반영하려 한 값 — 호출 시 적은 [axis] 와 다를 수 있다.
            var attempted: PageFlowAxis? = null
            try {
                mutex.withLock {
                    val latest = pending[itemId]
                    attempted = latest
                    if (latest != null) store.write(itemId, latest) // null = 더 앞선 시도가 이미 반영했다.
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(LOG_TAG, "항목 $itemId 페이지 배열 축 영속 실패", e)
            } finally {
                attempted?.let { pending.remove(itemId, it) }
            }
        }
    }

    /**
     * [itemId] 의 축을 조회한다 — 기록이 없으면 `null`(호출자가 앱 기본 축으로 연다).
     *
     * 영속 대기 맵에 적중하면 그 값을, 아니면 [store] 를 읽는다. 그 읽기가 협조적 취소가 아닌 예외로 실패하면
     * 흡수하고 로그를 남긴 뒤 `null` 로 강등한다.
     */
    suspend fun read(itemId: String): PageFlowAxis? = pending[itemId] ?: try {
        store.read(itemId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.error(LOG_TAG, "항목 $itemId 페이지 배열 축 조회 실패", e)
        null
    }
}
