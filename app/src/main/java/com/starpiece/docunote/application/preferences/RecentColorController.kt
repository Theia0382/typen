package com.starpiece.docunote.application.preferences

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.preferences.RecentColorRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val LOG_TAG = "RecentColorController"

/**
 * 최근 사용 색 목록의 앱 수명 보유자다. [repository] 의 관찰·기록 예외를 전량 흡수하는
 * 단일 소유자로서, 팔레트 UI 는 이 클래스가 노출하는 [recentColors] 값과 [record] 콜백만
 * 쓰고 저장소·예외 처리를 직접 다루지 않는다.
 *
 * 이 클래스는 `EditorViewModel` 이나 `EditorCommand` 를 참조하지 않는다 — 최근 사용 색
 * 기록은 문서 편집 명령이 아니라 앱 전역 설정이며, Undo·자동 저장 dirty 판정과 무관하다.
 *
 * @param repository 최근 사용 색 포트. 관찰·기록 모두 I/O 실패로 예외를 던질 수 있다.
 * @param applicationScope 앱 수명 스코프. [repository] 의 flow 구독과 [record] 기록 모두
 * 이 스코프에서 실행돼, 호출자(Compose 컴포지션)의 수명보다 오래 산다.
 * @param logger 흡수한 예외를 남기는 로거.
 */
class RecentColorController(
    private val repository: RecentColorRepository,
    private val applicationScope: CoroutineScope,
    private val logger: Logger,
) {

    /**
     * 최신 사용 우선 RGB 목록. [repository] 관찰이 I/O 실패로 예외를 던지면 오류를 남기고
     * 빈 목록으로 대체한다 — 그 프로세스 동안 다시 구독하지 않는다.
     */
    val recentColors: StateFlow<List<Int>> = repository.recentColors
        .catch { throwable ->
            logger.error(LOG_TAG, "최근 사용 색 관찰 실패 — 빈 목록으로 대체", throwable)
            emit(emptyList())
        }
        .stateIn(applicationScope, SharingStarted.Eagerly, emptyList())

    /**
     * [rgb] 를 최근 사용 색 목록 맨 앞에 기록한다. [applicationScope] 에서 비동기로
     * 실행되며, 취소를 제외한 모든 예외를 흡수해 로그만 남긴다 — 호출자는 결과를 기다리지
     * 않는다.
     */
    fun record(rgb: Int) {
        applicationScope.launch {
            try {
                repository.record(rgb)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(LOG_TAG, "최근 사용 색 기록 실패", e)
            }
        }
    }
}
