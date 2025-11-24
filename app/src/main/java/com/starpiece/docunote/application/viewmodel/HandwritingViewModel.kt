package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * HandwritingViewModel - 손글씨 입력 및 지우개 관리 (DOCUNOTE-86 Stage 2, DOCUNOTE-74 Stage 2, DOCUNOTE-51 Stage 2)
 *
 * 책임:
 * - 손글씨 스트로크 상태 관리 (StateFlow)
 * - 스트로크를 Document에 저장 (DrawingElement로 변환)
 * - 지우개 처리 로직 (선분-원 교차 감지, DrawingElement 삭제)
 * - Undo/Redo 지원 (Phase 2.5+)
 *
 * Architecture:
 * - Presentation Layer ViewModel
 * - TextEditorEngine에 의존 (현재 Paragraph 및 Document 접근)
 * - InkLayer → HandwritingViewModel → Document 흐름
 *
 * DOCUNOTE-51 지우개 알고리즘:
 * - 2단계 교차 감지: Bounding Box 필터링 + 선분-원 정밀 검사
 * - EMU 좌표계로 정밀 계산
 * - 교차하는 모든 DrawingElement 삭제
 *
 * DOCUNOTE-74 리팩토링:
 * - EditorViewModel 의존성 제거
 * - TextEditorEngine 직접 주입으로 변경
 * - 더 명확한 의존성 구조 확립
 *
 * Usage:
 * ```kotlin
 * val handwritingViewModel = HandwritingViewModel(textEditorEngine)
 * InkLayer(
 *     inputMode = inputMode,
 *     handwritingViewModel = handwritingViewModel
 * )
 * // 지우개 사용
 * handwritingViewModel.eraseDrawingElementsAt(paragraphId, eraserCenter, eraserRadius)
 * ```
 *
 * @property textEditorEngine 텍스트 편집 엔진 (커서 위치 및 Document 접근)
 */
class HandwritingViewModel(
    private val textEditorEngine: TextEditorEngine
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
                // 1. 현재 커서 위치의 Paragraph 가져오기 (DOCUNOTE-74: TextEditorEngine 직접 사용)
                val cursorPosition = textEditorEngine.getCursorPosition()
                val currentParagraph = cursorPosition.paragraph

                if (currentParagraph.elements.isEmpty() && currentParagraph.getTextLength() == 0) {
                    // 빈 문단이지만 스트로크 추가는 허용
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Adding stroke to empty paragraph")
                    }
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
            // 현재 Document의 모든 스트로크 수집 (DOCUNOTE-74: TextEditorEngine 직접 사용)
            val allStrokes = mutableListOf<Stroke>()
            val document = textEditorEngine.getDocument()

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

    /**
     * 지정된 위치의 지우개 범위 내에 있는 DrawingElement를 삭제합니다 (DOCUNOTE-51 Stage 2)
     *
     * 알고리즘:
     * 1. Bounding Box 빠른 필터링: 지우개 영역과 교차하는 DrawingElement 조사
     * 2. 선분-원 정밀 검사: 각 Stroke의 선분과 지우개 원 교차 확인
     * 3. 교차하는 DrawingElement 삭제
     *
     * **성능 최적화**:
     * - Bounding Box로 불필요한 Stroke 계산 제외
     * - 선분-원 교차는 고속 거리 계산으로 수행
     * - 삭제는 일괄 처리로 여러 번의 업데이트 최소화
     *
     * @param paragraphId 대상 Paragraph ID
     * @param eraserCenterX 지우개 중심 X 좌표 (EMU)
     * @param eraserCenterY 지우개 중심 Y 좌표 (EMU)
     * @param eraserRadius 지우개 반경 (EMU)
     * @return 삭제된 DrawingElement 수
     *
     * @throws IllegalArgumentException eraserRadius가 음수인 경우
     *
     * 사용 예:
     * ```kotlin
     * val paragraph = document.findParagraphById(paragraphId)
     * val eraserRadius = 100000L  // EMU 단위
     * val count = handwritingViewModel.eraseDrawingElementsAt(
     *     paragraphId = paragraph.id,
     *     eraserCenterX = 500000,  // EMU
     *     eraserCenterY = 600000,  // EMU
     *     eraserRadius = eraserRadius
     * )
     * if (count > 0) {
     *     Log.d("Eraser", "Erased $count drawing elements")
     * }
     * ```
     *
     * @see #intersectsWithEraser
     * @see #strokeIntersectsCircle
     * @see #distancePointToSegment
     */
    fun eraseDrawingElementsAt(
        paragraphId: String,
        eraserCenterX: Int,
        eraserCenterY: Int,
        eraserRadius: Int
    ) {
        require(eraserRadius >= 0) { "Eraser radius must be non-negative: $eraserRadius" }

        viewModelScope.launch {
            try {
                // 1. 대상 Paragraph 가져오기
                val document = textEditorEngine.getDocument()
                val paragraph = document.sections
                    .flatMap { it.paragraphs }
                    .find { it.id == paragraphId }

                if (paragraph == null) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "Paragraph not found: $paragraphId")
                    }
                    return@launch
                }

                // 2. 지우개 범위 내 DrawingElement 찾기
                val elementsToRemove = paragraph.elements
                    .filterIsInstance<DrawingElement>()
                    .filter { element ->
                        intersectsWithEraser(element, eraserCenterX, eraserCenterY, eraserRadius)
                    }

                // 3. 찾은 DrawingElement 삭제
                elementsToRemove.forEach { element ->
                    paragraph.removeElement(element)
                }

                if (elementsToRemove.isNotEmpty()) {
                    // 4. StateFlow 업데이트 (UI recomposition)
                    updateState()

                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Erased ${elementsToRemove.size} drawing elements")
                        Log.d(
                            TAG,
                            "  - Paragraph ID: $paragraphId"
                        )
                        Log.d(
                            TAG,
                            "  - Eraser center: ($eraserCenterX, $eraserCenterY) EMU"
                        )
                        Log.d(TAG, "  - Eraser radius: $eraserRadius EMU")
                        Log.d(TAG, "  - Remaining elements: ${paragraph.elements.size}")
                    }
                }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "Failed to erase drawing elements", e)
                }
            }
        }
    }

    /**
     * DrawingElement이 지우개 범위와 교차하는지 확인합니다 (2단계 교차 감지)
     *
     * **단계 1: Bounding Box 빠른 필터링**
     * - DrawingElement의 바운딩 박스와 지우개 원의 바운딩 박스 교차 검사
     * - 교차하지 않으면 false 반환 (조기 종료)
     *
     * **단계 2: 선분-원 정밀 검사**
     * - DrawingElement 내 각 Stroke의 각 선분과 지우개 원 교차 검사
     * - 하나라도 교차하면 true 반환
     *
     * @param element 검사할 DrawingElement
     * @param centerX 지우개 중심 X 좌표 (EMU)
     * @param centerY 지우개 중심 Y 좌표 (EMU)
     * @param radius 지우개 반경 (EMU)
     * @return true: 교차함, false: 교차하지 않음
     *
     * @see #strokeIntersectsCircle
     */
    private fun intersectsWithEraser(
        element: DrawingElement,
        centerX: Int,
        centerY: Int,
        radius: Int
    ): Boolean {
        // 1. Bounding Box 빠른 필터링
        val bounds = element.bounds
        val eraserBounds = RectEMU(
            left = centerX - radius,
            top = centerY - radius,
            right = centerX + radius,
            bottom = centerY + radius
        )

        if (!bounds.intersects(eraserBounds)) {
            return false
        }

        // 2. Stroke별 정밀 검사
        return element.strokes.any { stroke ->
            strokeIntersectsCircle(stroke, centerX, centerY, radius)
        }
    }

    /**
     * Stroke가 지우개 원과 교차하는지 확인합니다
     *
     * Stroke의 각 선분(point[i] ~ point[i+1])과 원(center, radius) 교차를 검사합니다.
     * 하나의 선분이라도 교차하면 true를 반환합니다.
     *
     * 알고리즘:
     * - 각 선분 P1→P2에 대해 원까지의 최단 거리를 계산
     * - 최단 거리 <= radius이면 교차
     *
     * @param stroke 검사할 Stroke
     * @param centerX 원의 중심 X 좌표 (EMU)
     * @param centerY 원의 중심 Y 좌표 (EMU)
     * @param radius 원의 반경 (EMU)
     * @return true: 교차함, false: 교차하지 않음
     *
     * @see #distancePointToSegment
     */
    private fun strokeIntersectsCircle(
        stroke: com.starpiece.docunote.domain.handwriting.model.Stroke,
        centerX: Int,
        centerY: Int,
        radius: Int
    ): Boolean {
        val points = stroke.points
        if (points.size < 2) return false

        // 각 선분 (point[i] ~ point[i+1])에 대해 원과의 교차 확인
        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]

            // 선분 P1→P2와 원(center, radius) 교차 확인
            if (segmentIntersectsCircle(
                    p1.x, p1.y,
                    p2.x, p2.y,
                    centerX, centerY,
                    radius
                )
            ) {
                return true
            }
        }

        return false
    }

    /**
     * 선분이 원과 교차하는지 확인합니다 (선분-원 교차 알고리즘)
     *
     * **알고리즘**:
     * 선분 P1→P2 위의 점: P = P1 + t * (P2 - P1), t ∈ [0, 1]
     * 원까지의 거리: |P - C|² ≤ r²인 t가 존재하는지 확인
     *
     * **계산**:
     * |P - C|² = |P1 + t * (P2 - P1) - C|²
     *          = |P1 - C|² + 2t * (P2 - P1) · (P1 - C) + t² * |P2 - P1|²
     * 이를 t에 대한 이차방정식으로 정리하고, t ∈ [0, 1]에서 해가 존재하는지 확인
     *
     * @param x1 선분 시작점 X (EMU)
     * @param y1 선분 시작점 Y (EMU)
     * @param x2 선분 끝점 X (EMU)
     * @param y2 선분 끝점 Y (EMU)
     * @param cx 원의 중심 X (EMU)
     * @param cy 원의 중심 Y (EMU)
     * @param radius 원의 반경 (EMU)
     * @return true: 교차함, false: 교차하지 않음
     */
    private fun segmentIntersectsCircle(
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        cx: Int, cy: Int,
        radius: Int
    ): Boolean {
        // 벡터 계산
        val dx = x2 - x1    // 선분 방향 벡터
        val dy = y2 - y1
        val fx = x1 - cx    // P1에서 원의 중심으로의 벡터
        val fy = y1 - cy

        // 이차방정식 계수: a*t² + b*t + c = 0
        // a = |P2 - P1|²
        // b = 2 * (P2 - P1) · (P1 - C)
        // c = |P1 - C|² - r²
        val a = dx.toLong() * dx + dy.toLong() * dy
        val b = 2 * (dx.toLong() * fx + dy.toLong() * fy)
        val c = fx.toLong() * fx + fy.toLong() * fy - radius.toLong() * radius

        // 판별식
        val discriminant = b * b - 4 * a * c

        // 교차하지 않음 (판별식 < 0이면 실근이 없음)
        if (discriminant < 0) {
            return false
        }

        // a = 0인 경우 (P1 = P2, 점)
        if (a == 0L) {
            // P1 자체가 원 내부인지 확인
            return c <= 0
        }

        // 근의 공식: t = (-b ± √discriminant) / (2a)
        val sqrtDiscriminant = sqrt(discriminant.toFloat()).toLong()
        val t1 = (-b - sqrtDiscriminant) / (2 * a)
        val t2 = (-b + sqrtDiscriminant) / (2 * a)

        // [0, 1] 범위 내에 근이 있는지 확인
        return (t1 in 0..1) || (t2 in 0..1) || (t1 < 0 && t2 > 1)
    }

    companion object {
        private const val TAG = "HandwritingViewModel"
    }
}
