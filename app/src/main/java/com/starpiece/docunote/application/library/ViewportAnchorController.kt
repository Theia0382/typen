package com.starpiece.docunote.application.library

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

private const val LOG_TAG = "ViewportAnchorController"

/**
 * 항목별 마지막 뷰포트 앵커의 앱 수명 보유자다. [store] 로의 실제 영속은 [applicationScope]
 * 에서 비동기로 실행되며, 그 사이(진행 중인 기록이 아직 디스크에 닿지 않은 창)에도 [read] 가
 * 최신값을 보게 하는 **영속 대기 맵**을 이 클래스가 단독으로 소유한다.
 *
 * 이 클래스는 `EditorViewModel` 이나 `EditorCommand` 를 참조하지 않는다 — 뷰포트 위치 기록은
 * 문서 편집 명령이 아니라 항목의 부가 상태이며, Undo 이력이나 자동 저장 dirty 판정과 무관하다.
 *
 * # 영속 대기 맵과 순서 무관 최신값 기록
 *
 * [record] 는 호출 즉시(코루틴 디스패치 이전) 그 항목의 목표 상태(앵커 있음 또는 지움)를
 * 맵에 동기로 적어 둔 뒤, [applicationScope] 에서 [mutex] 로 감싼 구간 안에서 **그 시점에
 * 맵이 들고 있는 최신값**을 읽어 [store] 에 반영한다 — 자신이 직접 넣은 값이 아니다. 같은
 * 항목에 대한 여러 [record] 호출이 서로 다른 순서로 완료되더라도, 실제 영속 시도는 항상
 * mutex 로 직렬화돼 마지막에 적힌 목표 상태가 최종적으로 [store] 에 반영된다 — 디스패처가
 * 어떤 순서로 각 시도를 완료시키는지와 무관하다.
 *
 * 한 시도가 끝나면(성공하든, 흡수된 실패든) [ConcurrentHashMap.remove] 의 2-인자
 * compare-and-remove 로 **그 시도가 읽었던 값이 아직 맵의 최신값일 때만** 항목을 맵에서
 * 뺀다 — 그 사이 더 최신 [record] 호출이 값을 갈아 끼웠다면 제거하지 않는다(그 최신값은
 * 뒤이은 시도가 읽어 반영한 뒤 뺀다). 제거 기준은 그 [record] 호출이 적은 값이 아니라 시도가
 * 읽어 반영한 값이다 — 반영 도중 앞서 적었던 것과 같은 값이 다시 기록되면, 적은 값 기준 제거는
 * 아직 저장소에 닿지 않은 그 재기록을 맵에서 지워 뒤이은 시도가 아무것도 반영하지 않게 만든다.
 * 반영한 값 기준이면 맵의 최신값이 그와 같을 때 저장소도 (반영이 성공했다면) 이미 그 값이다.
 * 이 규칙 덕에 맵은 **영속 시도가 아직 끝나지 않은 항목만** 보유한다 — 거쳐 간 모든 문서의
 * 항목이 프로세스 수명 동안 쌓이지 않는다(앱 수명 상태의 크기 상한 — 참고: foundation Spec §4.2).
 *
 * [store] 로의 쓰기·삭제가 협조적 취소가 아닌 예외로 실패하면 흡수하고 [logger] 에 남긴다 —
 * 뷰포트 위치 기록의 실패가 편집·저장 흐름을 깨뜨려서는 안 된다.
 *
 * @param store 항목별 앵커 영속 포트.
 * @param applicationScope 앱 수명 스코프. [record] 의 영속 시도가 이 스코프에서 실행돼, 호출자
 *   (Compose 컴포지션)의 수명보다 오래 산다.
 * @param logger 흡수한 예외를 남기는 로거.
 */
class ViewportAnchorController(
    private val store: ViewportAnchorStore,
    private val applicationScope: CoroutineScope,
    private val logger: Logger,
) {

    /** [record] 의 목표 상태 — 앵커 기록 또는 지움. */
    private sealed class PendingTarget {
        data class Record(val anchor: ViewportAnchor) : PendingTarget()
        data object Clear : PendingTarget()
    }

    /**
     * 영속 시도가 아직 끝나지 않은 항목만 담는 맵. 시도가 끝나면 그 시도가 읽어 반영한 값을
     * [ConcurrentHashMap.remove] 의 2-인자 compare-and-remove 로 뺀다.
     */
    private val pending = ConcurrentHashMap<String, PendingTarget>()

    /** [store] 로의 실제 영속 시도를 직렬화해, 항목별 최종 상태가 마지막 목표값으로 수렴하게 한다. */
    private val mutex = Mutex()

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
        val target: PendingTarget = if (anchor != null) PendingTarget.Record(anchor) else PendingTarget.Clear
        pending[itemId] = target
        applicationScope.launch {
            // 이 시도가 맵에서 읽어 저장소에 반영하려 한 값 — 호출 시 적은 [target] 과 다를 수 있다.
            var attempted: PendingTarget? = null
            try {
                mutex.withLock {
                    val latest = pending[itemId]
                    attempted = latest
                    when (latest) {
                        is PendingTarget.Record -> store.write(itemId, latest.anchor)
                        PendingTarget.Clear -> store.clear(itemId)
                        null -> Unit // 더 앞선 시도가 이미 반영했다.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(LOG_TAG, "항목 $itemId 뷰포트 앵커 영속 실패", e)
            } finally {
                attempted?.let { pending.remove(itemId, it) }
            }
        }
    }

    /**
     * [itemId] 의 뷰포트 앵커를 조회한다.
     *
     * 영속 대기 맵에 적중하면(진행 중인 [record] 시도가 아직 끝나지 않았으면) 그 값을
     * 그대로 돌려준다(지움 목표면 `null`) — 시도가 끝난 뒤에는 맵에서 빠지므로, 맵 미적중
     * 시점의 [store] 는 이미 완결된 최신 상태다. 맵 미적중이면 [store] 를 읽으며, 그 읽기가
     * 협조적 취소가 아닌 예외로 실패하면 흡수하고 로그를 남긴 뒤 `null` 로 강등한다.
     *
     * @param itemId 대상 항목 ID
     * @return 해상된 앵커, 또는 없거나 읽을 수 없으면 `null`
     */
    suspend fun read(itemId: String): ViewportAnchor? {
        return when (val target = pending[itemId]) {
            is PendingTarget.Record -> target.anchor
            PendingTarget.Clear -> null
            null -> try {
                store.read(itemId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(LOG_TAG, "항목 $itemId 뷰포트 앵커 조회 실패", e)
                null
            }
        }
    }
}
