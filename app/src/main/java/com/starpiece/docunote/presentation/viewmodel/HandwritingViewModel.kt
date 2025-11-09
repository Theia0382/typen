package com.starpiece.docunote.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.model.Stroke
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * HandwritingViewModel - 손글씨 입력 관리 (DOCUNOTE-86 Stage 2)
 *
 * 책임:
 * - 손글씨 스트로크 상태 관리 (StateFlow)
 * - 스트로크를 Document에 저장 (DrawingElement로 변환)
 * - Undo/Redo 지원 (Phase 2.5+)
 *
 * Architecture:
 * - Presentation Layer ViewModel
 * - EditorViewModel에 의존 (현재 Paragraph 접근)
 * - InkLayer → HandwritingViewModel → Document 흐름
 *
 * Usage:
 * ```kotlin
 * val handwritingViewModel = HandwritingViewModel(editorViewModel)
 * InkLayer(
 *     inputMode = inputMode,
 *     handwritingViewModel = handwritingViewModel
 * )
 * ```
 *
 * @property editorViewModel 에디터 ViewModel (현재 커서 위치 접근)
 */
class HandwritingViewModel(
    private val editorViewModel: EditorViewModel
) : ViewModel() {

    private val _strokes = MutableStateFlow<List<Stroke>>(emptyList())
    /**
     * 현재 문서의 모든 손글씨 스트로크 목록 (읽기 전용)
     *
     * 현재는 단순 리스트로 관리하며, Phase 2.5+에서 DrawingElement 기반으로 개선 예정
     */
    val strokes: StateFlow<List<Stroke>> = _strokes.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    /**
     * Undo 가능 여부 (읽기 전용)
     *
     * Phase 2.5+에서 실제 Undo Stack 기반으로 구현 예정
     */
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    /**
     * 스트로크 추가 및 Document 저장
     *
     * 흐름:
     * 1. InteractiveHandwritingCanvas → onStrokeAdded 콜백
     * 2. HandwritingViewModel.addStroke() 호출
     * 3. Stroke → DrawingElement 변환
     * 4. 현재 Paragraph에 DrawingElement 추가
     * 5. StateFlow 업데이트 (UI recomposition 트리거)
     *
     * @param stroke 추가할 손글씨 스트로크
     */
    fun addStroke(stroke: Stroke) {
        viewModelScope.launch {
            try {
                // 1. 현재 커서 위치의 Paragraph 가져오기
                val currentPosition = editorViewModel.viewState.value.cursorPosition
                val currentParagraph = currentPosition?.paragraph

                if (currentParagraph == null) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "Cannot add stroke: current paragraph is null")
                    }
                    return@launch
                }

                // 2. Stroke → DrawingElement 변환
                val drawingElement = stroke.toDrawingElement()

                // 3. DrawingElement를 Paragraph에 추가
                currentParagraph.addElement(drawingElement)

                // 4. StateFlow 업데이트 (UI recomposition)
                updateState()

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Stroke added to paragraph: ${currentParagraph.id}")
                    Log.d(TAG, "  - Stroke ID: ${stroke.id}")
                    Log.d(TAG, "  - DrawingElement ID: ${drawingElement.id}")
                    Log.d(TAG, "  - Point count: ${stroke.getPointCount()}")
                    Log.d(TAG, "  - Paragraph element count: ${currentParagraph.elements.size}")
                }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "Failed to add stroke", e)
                }
            }
        }
    }

    /**
     * 마지막 스트로크 Undo
     *
     * Phase 2.5+ 구현 예정:
     * - Undo Stack 관리
     * - DrawingElement 제거
     * - Document 상태 복원
     *
     * 현재는 단순 구현 (최신 스트로크만 제거)
     */
    fun undo() {
        viewModelScope.launch {
            if (!_canUndo.value) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "Cannot undo: no strokes to undo")
                }
                return@launch
            }

            try {
                // TODO: Phase 2.5+에서 실제 Undo Stack 구현
                // 현재는 StateFlow에서만 제거 (Document는 유지)
                val currentStrokes = _strokes.value.toMutableList()
                if (currentStrokes.isNotEmpty()) {
                    val removedStroke = currentStrokes.removeLast()
                    _strokes.value = currentStrokes
                    _canUndo.value = currentStrokes.isNotEmpty()

                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Stroke undone: ${removedStroke.id}")
                    }
                }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "Failed to undo stroke", e)
                }
            }
        }
    }

    /**
     * StateFlow 상태 업데이트
     *
     * Document의 모든 DrawingElement에서 스트로크를 추출하여
     * StateFlow를 업데이트합니다.
     *
     * Phase 2.5+에서 성능 최적화 예정 (증분 업데이트)
     */
    private fun updateState() {
        try {
            // 현재 Document의 모든 스트로크 수집
            val allStrokes = mutableListOf<Stroke>()
            val document = editorViewModel.textEditorEngine.getDocument()

            for (section in document.sections) {
                for (paragraph in section.paragraphs) {
                    for (element in paragraph.elements) {
                        if (element is com.starpiece.docunote.domain.document.model.DrawingElement) {
                            allStrokes.addAll(element.strokes)
                        }
                    }
                }
            }

            _strokes.value = allStrokes
            _canUndo.value = allStrokes.isNotEmpty()

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "State updated: ${allStrokes.size} total strokes")
            }
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.e(TAG, "Failed to update state", e)
            }
        }
    }

    companion object {
        private const val TAG = "HandwritingViewModel"
    }
}
