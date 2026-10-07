package com.starpiece.docunote.application.preferences

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisPolicy
import com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val LOG_TAG = "DefaultPageFlowAxisController"

/**
 * 앱 기본 페이지 배열 축의 앱 수명 보유자다. [repository] 의 관찰·기록 예외를 전량 흡수하는 단일 소유자로서,
 * 편집 화면 호스트는 이 클래스가 노출하는 [defaultAxis] · [current] · [set] 만 쓰고 저장소·예외 처리를 직접
 * 다루지 않는다.
 *
 * 이 클래스는 `EditorViewModel` 이나 `EditorCommand` 를 참조하지 않는다 — 방향 기본값은 문서 편집 명령이
 * 아니라 앱 전역 설정이며, Undo·자동 저장 dirty 판정과 무관하다.
 *
 * @param repository 앱 기본 축 포트. 관찰·기록 모두 I/O 실패로 예외를 던질 수 있다.
 * @param applicationScope 앱 수명 스코프. 관찰 구독과 [set] 기록이 이 스코프에서 실행돼, 호출자(Compose
 *   컴포지션)의 수명보다 오래 산다.
 * @param logger 흡수한 예외를 남기는 로거.
 */
class DefaultPageFlowAxisController(
    private val repository: DefaultPageFlowAxisRepository,
    private val applicationScope: CoroutineScope,
    private val logger: Logger,
) {

    /**
     * 앱 기본 축 관찰값 — 편집 화면 메뉴의 "기본값으로" 항목 활성 판정이 읽는다. 첫 값이 오기 전과 관찰이 I/O
     * 실패로 끝난 뒤에는 [DefaultPageFlowAxisPolicy.INITIAL] 이다(실패는 로그를 남기고, 그 프로세스 동안 다시
     * 구독하지 않는다).
     */
    val defaultAxis: StateFlow<PageFlowAxis> = repository.defaultAxis
        .catch { throwable ->
            logger.error(LOG_TAG, "기본 페이지 배열 축 관찰 실패 — ${DefaultPageFlowAxisPolicy.INITIAL} 로 대체", throwable)
            emit(DefaultPageFlowAxisPolicy.INITIAL)
        }
        .stateIn(applicationScope, SharingStarted.Eagerly, DefaultPageFlowAxisPolicy.INITIAL)

    /**
     * 저장된 앱 기본 축을 읽는다 — 첫 값을 기다린다(편집 진입 경로가 문서별 값이 없는 문서의 축을 정할 때).
     * 협조적 취소가 아닌 예외로 실패하면 로그를 남기고 [DefaultPageFlowAxisPolicy.INITIAL] 을 돌려준다 — 기본값
     * 하나를 못 읽어 문서 진입이 막혀서는 안 된다.
     */
    suspend fun current(): PageFlowAxis = try {
        repository.defaultAxis.first()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.error(LOG_TAG, "기본 페이지 배열 축 조회 실패 — ${DefaultPageFlowAxisPolicy.INITIAL} 로 대체", e)
        DefaultPageFlowAxisPolicy.INITIAL
    }

    /**
     * 앱 기본 축을 [axis] 로 기록한다. [applicationScope] 에서 비동기로 실행되며, 취소를 제외한 모든 예외를
     * 흡수해 로그만 남긴다 — 호출자는 결과를 기다리지 않는다.
     */
    fun set(axis: PageFlowAxis) {
        applicationScope.launch {
            try {
                repository.set(axis)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(LOG_TAG, "기본 페이지 배열 축 기록 실패", e)
            }
        }
    }
}
