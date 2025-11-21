package com.starpiece.docunote.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.presentation.events.EditorEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Editor ViewModel의 Base 클래스 (DOCUNOTE-73 Phase 1 Stage 1)
 *
 * 모든 Editor ViewModel이 상속해야 할 기반 클래스입니다.
 * 공통 이벤트 발행 메커니즘을 제공합니다.
 *
 * Before (콜백 패턴):
 * - 각 ViewModel이 콜백 파라미터를 받아 이벤트 전달
 * - 15개 콜백 연결 코드 필요 (EditorViewModelFactory 70줄)
 * - lateinit var viewModel 사용 → 순환 참조 우회
 *
 * After (SharedFlow 패턴):
 * - BaseViewModel에서 SharedFlow 제공
 * - emitEvent() 헬퍼 함수로 타입 안전 이벤트 발행
 * - Activity에서 events.collect로 수신
 *
 * SharedFlow 설정:
 * - replay = 0: 이벤트는 일회성 (과거 이벤트 재생 안 함)
 * - extraBufferCapacity = 64: 최대 64개 이벤트 버퍼링
 * - onBufferOverflow = DROP_OLDEST: 버퍼 초과 시 가장 오래된 이벤트 삭제
 *
 * 왜 SharedFlow인가?
 * - StateFlow: 지속적인 상태 (Document, CursorPosition 등)
 * - SharedFlow: 일회성 이벤트 (버튼 클릭, 저장 완료 등)
 * - 이벤트는 소비 후 사라져야 함 (replay = 0)
 *
 * 사용 예시:
 * ```kotlin
 * class CursorViewModel : BaseViewModel() {
 *     fun moveCursor(position: DocumentPosition) {
 *         // 비즈니스 로직
 *         cursorManager.setCursorPosition(position)
 *
 *         // 이벤트 발행
 *         emitEvent(CursorEvent.CursorPositionChanged(position))
 *     }
 * }
 *
 * // Activity에서 수신
 * lifecycleScope.launch {
 *     cursorViewModel.events.collect { event ->
 *         when (event) {
 *             is CursorEvent.CursorPositionChanged -> {
 *                 // UI 업데이트
 *             }
 *         }
 *     }
 * }
 * ```
 *
 * 주의사항:
 * - emitEvent()는 viewModelScope.launch 내에서 호출됨
 * - 이벤트 발행은 비동기이며, emit 실패 시 예외 발생하지 않음
 * - 버퍼 초과 시 가장 오래된 이벤트 삭제 (DROP_OLDEST)
 */
abstract class BaseViewModel : ViewModel() {

    /**
     * 이벤트 발행용 MutableSharedFlow (내부 전용)
     *
     * 설정:
     * - replay = 0: 새 구독자는 과거 이벤트 받지 않음
     * - extraBufferCapacity = 64: 최대 64개 이벤트 버퍼
     * - onBufferOverflow = DROP_OLDEST: 버퍼 초과 시 가장 오래된 이벤트 삭제
     */
    private val _events = MutableSharedFlow<EditorEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /**
     * 이벤트 수신용 SharedFlow (외부 노출)
     *
     * Activity/Fragment에서 collect하여 이벤트를 수신합니다.
     */
    val events: SharedFlow<EditorEvent> = _events.asSharedFlow()

    /**
     * 이벤트 발행 헬퍼 함수
     *
     * ViewModel에서 이벤트를 발행할 때 사용합니다.
     * viewModelScope 내에서 비동기로 emit합니다.
     *
     * @param event 발행할 EditorEvent
     */
    protected fun emitEvent(event: EditorEvent) {
        viewModelScope.launch {
            _events.emit(event)
        }
    }
}
