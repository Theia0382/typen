package com.starpiece.docunote.application.preferences

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.preferences.RotationSnapPolicy
import com.starpiece.docunote.domain.preferences.RotationSnapRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val LOG_TAG = "RotationSnapController"

/**
 * 회전 스냅 켬 · 끔 설정의 앱 수명 보유자다. [repository] 의 관찰·기록 예외를 전량 흡수하는 단일 소유자로서,
 * 편집 화면 호스트는 이 클래스가 노출하는 [enabled] · [set] 만 쓰고 저장소·예외 처리를 직접 다루지 않는다.
 *
 * 이 클래스는 `EditorViewModel` 이나 `EditorCommand` 를 참조하지 않는다 — 회전 스냅 설정은 문서 편집 명령이
 * 아니라 앱 전역 설정이며, Undo·자동 저장 dirty 판정과 무관하다.
 *
 * @param repository 회전 스냅 설정 포트. 관찰·기록 모두 I/O 실패로 예외를 던질 수 있다.
 * @param applicationScope 앱 수명 스코프. 관찰 구독과 [set] 기록이 이 스코프에서 실행돼, 호출자(Compose
 *   컴포지션)의 수명보다 오래 산다.
 * @param logger 흡수한 예외를 남기는 로거.
 */
class RotationSnapController(
    private val repository: RotationSnapRepository,
    private val applicationScope: CoroutineScope,
    private val logger: Logger,
) {

    /**
     * 회전 스냅이 켜져 있는가 — 편집 화면의 회전 입력과 앱 바 더보기 메뉴의 체크 표시가 읽는다. 첫 값이 오기
     * 전과 관찰이 I/O 실패로 끝난 뒤에는 [RotationSnapPolicy.INITIAL] 이다(실패는 로그를 남기고, 그 프로세스
     * 동안 다시 구독하지 않는다).
     */
    val enabled: StateFlow<Boolean> = repository.enabled
        .catch { throwable ->
            logger.error(LOG_TAG, "회전 스냅 설정 관찰 실패 — ${RotationSnapPolicy.INITIAL} 로 대체", throwable)
            emit(RotationSnapPolicy.INITIAL)
        }
        .stateIn(applicationScope, SharingStarted.Eagerly, RotationSnapPolicy.INITIAL)

    /**
     * 회전 스냅 설정을 [enabled] 로 기록한다. [applicationScope] 에서 비동기로 실행되며, 취소를 제외한 모든
     * 예외를 흡수해 로그만 남긴다 — 호출자는 결과를 기다리지 않는다.
     */
    fun set(enabled: Boolean) {
        applicationScope.launch {
            try {
                repository.set(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(LOG_TAG, "회전 스냅 설정 기록 실패", e)
            }
        }
    }
}
