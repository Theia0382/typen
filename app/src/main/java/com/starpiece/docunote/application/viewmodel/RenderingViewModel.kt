package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.model.PenConfig
// DOCUNOTE-157 Stage 3 (UDQ-7 = A): RenderingPipeline 구체 클래스는 신규 [RenderingPipeline]
// interface (Spec §11.1) 와의 이름 충돌 해소를 위해 LegacyRenderingPipeline 으로 임시 rename.
// Stage 6 영역에서 신규 impl 로 일괄 교체 후 폐기 예정.
import com.starpiece.docunote.presentation.rendering.LegacyRenderingPipeline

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
 * - 펜 설정 관리 (펜 도구, 색상, 두께)
 * - Stylus 전용 모드 관리
 * - 렌더링 트리거 (invalidate() 요청)
 * - 렌더링 파이프라인 및 StrokeEngine 접근 제공
 *
 * Phase 3 사용처:
 * - Stage 2: ToolbarPanel (setPenConfig, setStylusOnlyMode)
 * - Stage 3: HandwritingCanvas (getStylusOnlyMode, triggerRender)
 * - Stage 5: EditorScreen (renderingPipeline, strokeEngine)
 *
 * 의존성:
 * - RenderingPipeline: 렌더링 파이프라인
 * - StrokeEngine: 손글씨 엔진
 *
 * 생명주기: EditorActivity의 생명주기를 따름
 *
 * @property renderingPipeline 렌더링 파이프라인
 * @property strokeEngine 손글씨 엔진
 */
class RenderingViewModel(
    val renderingPipeline: LegacyRenderingPipeline,
    val strokeEngine: StrokeEngine
) : ViewModel() {

    companion object {
        private const val TAG = "RenderingViewModel"
    }

    // 렌더링 상태
    private val _renderingState = MutableStateFlow(
        RenderingViewState(
            renderVersion = 0,
            stylusOnlyMode = true
        )
    )
    val renderingState: StateFlow<RenderingViewState> = _renderingState.asStateFlow()

    // Phase 3 Stage 8: 펜 설정 상태 (DrawTab UI용)
    private val _penConfig = MutableStateFlow(PenConfig.default())
    val penConfig: StateFlow<PenConfig> = _penConfig.asStateFlow()

    // Phase 3 Stage 3: 손글씨 스트로크 상태 (HandwritingCanvas용)
    // 현재는 빈 리스트로 초기화 (HandwritingCanvas 통합을 위한 구조적 준비)
    // Document의 모든 DrawingElement에서 스트로크를 수집하는 로직은 Phase 3+ 구현 예정
    private val _strokes = MutableStateFlow<List<com.starpiece.docunote.domain.handwriting.model.Stroke>>(emptyList())
    val strokes: StateFlow<List<com.starpiece.docunote.domain.handwriting.model.Stroke>> = _strokes.asStateFlow()

    // ===== Phase 3 Stage 2: ToolbarPanel 메서드 =====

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
     * HandwritingCanvas에서 이 설정값을 참조하여 터치 입력을 필터링합니다.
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

    // ===== Phase 3 Stage 3: 손글씨 입력 관련 메서드 =====

    /**
     * Stylus 전용 모드 확인
     *
     * HandwritingCanvas에서 터치 입력을 필터링할 때 사용합니다.
     *
     * @return true: Stylus 전용 모드, false: 터치도 인식
     */
    fun getStylusOnlyMode(): Boolean {
        return _renderingState.value.stylusOnlyMode
    }

    /**
     * 렌더링 트리거
     *
     * 실시간 렌더링을 요청할 때 호출됩니다.
     * renderVersion을 증가시켜 UI가 renderingState를 observe하여
     * 재렌더링하도록 합니다.
     *
     * Flow:
     * 1. 스트로크 추가 또는 문서 변경 시 triggerRender() 호출
     * 2. renderVersion 증가
     * 3. EditorCanvas가 renderingState를 collect하여 감지
     * 4. 화면 렌더링
     */
    fun triggerRender() {
        _renderingState.update {
            it.copy(renderVersion = it.renderVersion + 1)
        }
    }

    // ===== Phase 3 Stage 5: 프로퍼티 접근 =====
    // renderingPipeline, strokeEngine은 생성자 파라미터로 이미 public 노출됨
    // EditorScreen에서 접근 가능
}

/**
 * 렌더링 상태 (Phase 3 Stage 0)
 *
 * RenderingViewModel이 관리하는 렌더링 관련 상태입니다.
 * MainEditorView가 이 상태를 observe하여 렌더링 트리거를 감지합니다.
 *
 * @property renderVersion 렌더링 버전 (증가 시 MainEditorView.invalidate())
 * @property stylusOnlyMode Stylus 전용 모드 여부
 */
data class RenderingViewState(
    val renderVersion: Int = 0,
    val stylusOnlyMode: Boolean = true
)
