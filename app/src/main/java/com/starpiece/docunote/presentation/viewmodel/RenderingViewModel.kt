package com.starpiece.docunote.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.input.InputHandlerManager
import com.starpiece.docunote.presentation.input.InputMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 렌더링 코디네이션 ViewModel (Phase 3 Stage 0)
 *
 * EditorViewModel에서 렌더링 관련 책임을 분리한 클래스입니다.
 * Clean Architecture 원칙에 따라 렌더링 코디네이션만 담당합니다.
 *
 * 책임:
 * - 입력 모드 관리 (텍스트 입력 / 손글씨 입력)
 * - 펜 설정 관리 (펜 도구, 색상, 두께)
 * - Stylus 전용 모드 관리
 * - 렌더링 트리거 (invalidate() 요청)
 * - 렌더링 파이프라인 및 StrokeEngine 접근 제공
 *
 * Phase 3 사용처:
 * - Stage 2: ToolbarPanel (setInputMode, setPenConfig, setStylusOnlyMode)
 * - Stage 3: HandwritingInputHandler (getStylusOnlyMode, triggerRender)
 * - Stage 5: MainEditorView, RenderingPipelineFactory (renderingPipeline, strokeEngine)
 *
 * 의존성:
 * - RenderingPipeline: 렌더링 파이프라인
 * - StrokeEngine: 손글씨 엔진
 * - InputHandlerManager: 입력 핸들러 관리자 (지연 초기화)
 *
 * 생명주기: EditorActivity의 생명주기를 따름
 *
 * @property renderingPipeline 렌더링 파이프라인
 * @property strokeEngine 손글씨 엔진
 */
class RenderingViewModel(
    val renderingPipeline: RenderingPipeline,
    val strokeEngine: StrokeEngine
) : ViewModel() {

    companion object {
        private const val TAG = "RenderingViewModel"
    }

    // Phase 3 Stage 5: InputHandlerManager 지연 초기화 (순환 참조 방지)
    private var _inputHandlerManager: InputHandlerManager? = null
    private val inputHandlerManager: InputHandlerManager
        get() = _inputHandlerManager ?: error("InputHandlerManager not initialized. Call setInputHandlerManager() first.")

    /**
     * InputHandlerManager 설정 (Phase 3 Stage 5)
     *
     * EditorActivity에서 InputHandlerManager 생성 후 호출합니다.
     * 순환 참조를 방지하기 위해 지연 초기화를 사용합니다.
     */
    fun setInputHandlerManager(manager: InputHandlerManager) {
        _inputHandlerManager = manager
    }

    // 렌더링 상태
    private val _renderingState = MutableStateFlow(
        RenderingViewState(
            renderVersion = 0,
            inputMode = InputMode.TextInput,
            stylusOnlyMode = true
        )
    )
    val renderingState: StateFlow<RenderingViewState> = _renderingState.asStateFlow()

    // Phase 3 Stage 8: 펜 설정 상태 (DrawTab UI용)
    private val _penConfig = MutableStateFlow(PenConfig.default())
    val penConfig: StateFlow<PenConfig> = _penConfig.asStateFlow()

    // Phase 3 Stage 3: 손글씨 스트로크 상태 (HandwritingCanvas용)
    // TODO: Document의 모든 DrawingElement에서 스트로크를 수집하는 로직 구현 필요
    // 현재는 빈 리스트로 초기화 (HandwritingCanvas 통합을 위한 구조적 준비)
    private val _strokes = MutableStateFlow<List<com.starpiece.docunote.domain.handwriting.model.Stroke>>(emptyList())
    val strokes: StateFlow<List<com.starpiece.docunote.domain.handwriting.model.Stroke>> = _strokes.asStateFlow()

    // ===== Phase 3 Stage 2: ToolbarPanel 메서드 =====

    /**
     * 입력 모드 전환
     *
     * 사용자가 텍스트 입력 모드와 손글씨 입력 모드 간 전환할 때 호출됩니다.
     * InputHandlerManager에게 모드 전환을 요청하고 상태를 업데이트합니다.
     *
     * @param mode 설정할 입력 모드 (TextInput, HandwritingInput, ShapeDrawing)
     *
     * 사용 예:
     * ```kotlin
     * renderingViewModel.setInputMode(InputMode.HandwritingInput) // 손글씨 모드로 전환
     * renderingViewModel.setInputMode(InputMode.TextInput)        // 텍스트 모드로 전환
     * ```
     */
    fun setInputMode(mode: InputMode) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "setInputMode called: ${mode.displayName()}")
        }

        try {
            // 1. InputHandlerManager 모드 전환 (비즈니스 로직)
            inputHandlerManager.switchMode(mode)
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "inputHandlerManager.switchMode() succeeded")
            }

            // 2. 상태 업데이트 (View 동기화)
            _renderingState.update {
                it.copy(inputMode = mode)
            }
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "State updated - new inputMode=${_renderingState.value.inputMode.displayName()}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set input mode: ${mode.displayName()}", e)
        }
    }

    /**
     * 펜 설정 변경
     *
     * 손글씨 입력 시 사용할 펜의 설정을 변경합니다.
     * StrokeEngine에 펜 설정을 전달하고, UI 상태도 업데이트합니다.
     *
     * Phase 3 Stage 8: DrawTab UI 동기화를 위해 StateFlow도 업데이트
     *
     * @param config 펜 설정 (펜 종류, 색상, 두께 등)
     *
     * 사용 예:
     * ```kotlin
     * val config = PenConfig(
     *     type = PenType.PRESSURE_PEN,
     *     color = 0xFF0000FF.toInt(),  // 파란색
     *     baseWidth = 3.0f               // 3pt
     * )
     * renderingViewModel.setPenConfig(config)
     * ```
     */
    fun setPenConfig(config: PenConfig) {
        strokeEngine.setPenConfig(config)
        _penConfig.value = config  // Phase 3 Stage 8: UI 상태 동기화
        Log.d(TAG, "Pen config changed: penType=${config.penType}, color=${config.color}, width=${config.baseWidth}")
    }

    /**
     * Stylus 전용 모드 설정
     *
     * 손글씨 입력 시 Stylus 펜만 인식할지, 터치도 인식할지 설정합니다.
     * HandwritingInputHandler에서 이 설정값을 참조하여 터치 입력을 필터링합니다.
     *
     * @param enabled true: Stylus 전용 모드, false: 터치도 인식
     *
     * 사용 예:
     * ```kotlin
     * renderingViewModel.setStylusOnlyMode(true)  // Stylus 전용 모드
     * renderingViewModel.setStylusOnlyMode(false) // 터치도 인식
     * ```
     */
    fun setStylusOnlyMode(enabled: Boolean) {
        _renderingState.update {
            it.copy(stylusOnlyMode = enabled)
        }
        Log.d(TAG, "Stylus only mode: $enabled")
    }

    // ===== Phase 3 Stage 3: HandwritingInputHandler 메서드 =====

    /**
     * Stylus 전용 모드 확인
     *
     * HandwritingInputHandler에서 터치 입력을 필터링할 때 사용합니다.
     *
     * @return true: Stylus 전용 모드, false: 터치도 인식
     */
    fun getStylusOnlyMode(): Boolean {
        return _renderingState.value.stylusOnlyMode
    }

    /**
     * 렌더링 트리거
     *
     * HandwritingInputHandler에서 실시간 렌더링을 요청할 때 호출됩니다.
     * renderVersion을 증가시켜 MainEditorView가 renderingState를 observe하여
     * invalidate()를 호출하도록 합니다.
     *
     * Flow:
     * 1. HandwritingInputHandler가 스트로크 추가 시 triggerRender() 호출
     * 2. renderVersion 증가
     * 3. MainEditorView가 renderingState.collect { }에서 감지
     * 4. MainEditorView.invalidate() 호출
     * 5. 화면 렌더링
     */
    fun triggerRender() {
        _renderingState.update {
            it.copy(renderVersion = it.renderVersion + 1)
        }
    }

    // ===== Phase 3 Stage 5: 프로퍼티 접근 =====
    // renderingPipeline, strokeEngine은 생성자 파라미터로 이미 public 노출됨
    // MainEditorView와 RenderingPipelineFactory에서 접근 가능
}

/**
 * 렌더링 상태 (Phase 3 Stage 0)
 *
 * RenderingViewModel이 관리하는 렌더링 관련 상태입니다.
 * MainEditorView가 이 상태를 observe하여 렌더링 트리거 및 입력 모드를 반영합니다.
 *
 * @property renderVersion 렌더링 버전 (증가 시 MainEditorView.invalidate())
 * @property inputMode 현재 입력 모드 (TextInput, HandwritingInput, ShapeDrawing)
 * @property stylusOnlyMode Stylus 전용 모드 여부
 */
data class RenderingViewState(
    val renderVersion: Int = 0,
    val inputMode: InputMode = InputMode.TextInput,
    val stylusOnlyMode: Boolean = true
)
