package com.starpiece.docunote.application.library

import com.starpiece.docunote.domain.common.logging.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * 키별 최신값을 앱 수명 스코프에서 비동기로 영속하는 구성요소다. 영속 시도가 아직 디스크에 닿지 않은 창에도
 * [read] 가 최신값을 보게 하는 **영속 대기 맵**을 단독으로 소유한다. 뷰포트 앵커([ViewportAnchorController])와
 * 페이지 배열 축([PageFlowAxisController]) 보유자가 함께 쓴다 — 두 보유자는 값 타입과 [persist] 동작만 정한다.
 *
 * # 영속 대기 맵과 순서 무관 최신값 기록
 *
 * [submit] 은 호출 즉시(코루틴 디스패치 이전) 그 키의 목표값을 맵에 동기로 적어 둔 뒤, [applicationScope] 에서
 * [mutex] 로 감싼 구간 안에서 **그 시점에 맵이 들고 있는 최신값**을 읽어 [persist] 한다 — 자신이 직접 넣은 값이
 * 아니다. 같은 키에 대한 여러 [submit] 호출이 서로 다른 순서로 완료되더라도, 실제 영속 시도는 항상 mutex 로
 * 직렬화돼 마지막에 적힌 목표값이 최종적으로 반영된다 — 디스패처가 어떤 순서로 각 시도를 완료시키는지와 무관하다.
 *
 * 한 시도가 끝나면(성공하든, 흡수된 실패든) [ConcurrentHashMap.remove] 의 2-인자 compare-and-remove 로 **그
 * 시도가 읽었던 값이 아직 맵의 최신값일 때만** 키를 맵에서 뺀다 — 그 사이 더 최신 [submit] 호출이 값을 갈아
 * 끼웠다면 제거하지 않는다(그 최신값은 뒤이은 시도가 읽어 반영한 뒤 뺀다). 제거 기준은 그 [submit] 호출이 적은
 * 값이 아니라 시도가 읽어 반영한 값이다 — 반영 도중 앞서 적었던 것과 같은 값이 다시 제출되면, 적은 값 기준
 * 제거는 아직 저장소에 닿지 않은 그 재제출을 맵에서 지워 뒤이은 시도가 아무것도 반영하지 않게 만든다. 반영한 값
 * 기준이면 맵의 최신값이 그와 같을 때 저장소도 (반영이 성공했다면) 이미 그 값이다. 이 규칙 덕에 맵은 **영속
 * 시도가 아직 끝나지 않은 키만** 보유한다 — 거쳐 간 모든 문서의 항목이 프로세스 수명 동안 쌓이지 않는다(앱 수명
 * 상태의 크기 상한 — 참고: foundation Spec §4.2).
 *
 * [persist] 와 [read] 의 `load` 가 협조적 취소가 아닌 예외로 실패하면 흡수하고 [logger] 에 남긴다 — 부가 상태
 * 기록의 실패가 편집·저장 흐름을 깨뜨려서는 안 된다.
 *
 * @param applicationScope 앱 수명 스코프. [submit] 의 영속 시도가 이 스코프에서 실행돼, 호출자(Compose
 *   컴포지션)의 수명보다 오래 산다.
 * @param logger 흡수한 예외를 남기는 로거.
 * @param logTag 로그 태그(보유자의 태그).
 * @param label 로그 문구의 값 이름(예: `"뷰포트 앵커"`).
 * @param persist 키의 값을 저장소에 반영한다. I/O 실패로 던질 수 있다.
 */
class LatestValuePersister<V : Any>(
    private val applicationScope: CoroutineScope,
    private val logger: Logger,
    private val logTag: String,
    private val label: String,
    private val persist: suspend (key: String, value: V) -> Unit,
) {

    /**
     * 영속 시도가 아직 끝나지 않은 키만 담는 맵. 시도가 끝나면 그 시도가 읽어 반영한 값을
     * [ConcurrentHashMap.remove] 의 2-인자 compare-and-remove 로 뺀다.
     */
    private val pending = ConcurrentHashMap<String, V>()

    /** 실제 영속 시도를 직렬화해, 키별 최종 상태가 마지막 목표값으로 수렴하게 한다. */
    private val mutex = Mutex()

    /**
     * [key] 의 목표값을 [value] 로 제출한다. 호출은 즉시 반환한다 — 실제 영속은 [applicationScope] 에서 비동기로
     * 진행된다.
     */
    fun submit(key: String, value: V) {
        pending[key] = value
        applicationScope.launch {
            // 이 시도가 맵에서 읽어 반영하려 한 값 — 호출 시 적은 [value] 와 다를 수 있다.
            var attempted: V? = null
            try {
                mutex.withLock {
                    val latest = pending[key]
                    attempted = latest
                    if (latest != null) persist(key, latest) // null = 더 앞선 시도가 이미 반영했다.
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(logTag, "항목 $key $label 영속 실패", e)
            } finally {
                attempted?.let { pending.remove(key, it) }
            }
        }
    }

    /**
     * [key] 의 값을 조회한다.
     *
     * 영속 대기 맵에 적중하면(진행 중인 [submit] 시도가 아직 끝나지 않았으면) 그 값을 그대로 돌려주고 [load] 를
     * 부르지 않는다 — 시도가 끝난 뒤에는 맵에서 빠지므로, 맵 미적중 시점의 저장소는 이미 완결된 최신 상태다. 맵
     * 미적중이면 [load] 를 부르며, 그것이 협조적 취소가 아닌 예외로 실패하면 흡수하고 로그를 남긴 뒤 `null` 로
     * 강등한다.
     *
     * @param load 맵 미적중 시 저장소에서 값을 읽는다.
     */
    suspend fun read(key: String, load: suspend () -> V?): V? = pending[key] ?: try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.error(logTag, "항목 $key $label 조회 실패", e)
        null
    }
}
