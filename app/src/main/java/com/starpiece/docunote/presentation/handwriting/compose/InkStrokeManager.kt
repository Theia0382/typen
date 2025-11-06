package com.starpiece.docunote.presentation.handwriting.compose

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.starpiece.docunote.domain.handwriting.model.Stroke

/**
 * Ink Stroke 관리 State Holder
 *
 * Phase 3: Android Ink API 통합
 *
 * HandwritingCanvas의 State를 관리하는 Compose State Holder입니다.
 * ViewModel과 독립적으로 사용 가능하며, Compose에서 직접 사용할 수 있습니다.
 *
 * **책임**:
 * - 완성된 스트로크 리스트 관리 (추가/삭제/전체 삭제)
 * - 그리는 중인 스트로크 관리 (시작/업데이트/완료)
 * - Undo/Redo 준비 (Phase 4에서 구현)
 *
 * **상태**:
 * - strokes: 완성된 스트로크 리스트 (Domain model)
 * - liveStroke: 그리는 중인 스트로크 (Ink API)
 *
 * **사용 예시**:
 * ```kotlin
 * val manager = remember { InkStrokeManager() }
 *
 * HandwritingCanvas(
 *     strokes = manager.strokes,
 *     ...
 * )
 *
 * // 스트로크 완료 시
 * manager.addStroke(newStroke)
 * ```
 *
 * **ViewModel 통합**:
 * ```kotlin
 * class HandwritingViewModel : ViewModel() {
 *     private val manager = InkStrokeManager()
 *     val strokes = manager.strokes
 *
 *     fun onStrokeFinished(stroke: Stroke) {
 *         manager.addStroke(stroke)
 *     }
 * }
 * ```
 *
 * @see HandwritingCanvas
 * @see Stroke
 */
@Stable
class InkStrokeManager {

    /**
     * 완성된 스트로크 리스트 (읽기 전용)
     *
     * Compose에서 관찰 가능한 상태입니다.
     * 스트로크가 추가/삭제될 때 자동으로 UI가 업데이트됩니다.
     */
    var strokes by mutableStateOf<List<Stroke>>(emptyList())
        private set

    /**
     * 스트로크 추가
     *
     * 완성된 스트로크를 리스트에 추가합니다.
     * 일반적으로 터치 이벤트의 ACTION_UP에서 호출됩니다.
     *
     * @param stroke 추가할 스트로크 (Domain model)
     */
    fun addStroke(stroke: Stroke) {
        strokes = strokes + stroke
    }

    /**
     * 스트로크 삭제
     *
     * ID로 스트로크를 찾아 삭제합니다.
     * Phase 4: Undo/Redo에서 사용됩니다.
     *
     * @param strokeId 삭제할 스트로크 ID
     * @return 삭제 성공 여부
     */
    fun removeStroke(strokeId: String): Boolean {
        val originalSize = strokes.size
        strokes = strokes.filter { it.id != strokeId }
        return strokes.size < originalSize
    }

    /**
     * 모든 스트로크 삭제
     *
     * 캔버스를 완전히 초기화합니다.
     * "모두 지우기" 기능에서 사용됩니다.
     */
    fun clearStrokes() {
        strokes = emptyList()
    }

    /**
     * 스트로크 개수
     *
     * 완성된 스트로크의 개수를 반환합니다.
     *
     * @return 스트로크 개수
     */
    fun getStrokeCount(): Int = strokes.size

    /**
     * 스트로크 존재 여부
     *
     * 완성된 스트로크가 하나라도 있는지 확인합니다.
     *
     * @return 스트로크가 있으면 true
     */
    fun hasStrokes(): Boolean = strokes.isNotEmpty()

    /**
     * 특정 ID의 스트로크 찾기
     *
     * Phase 4: Undo/Redo 및 스트로크 편집에서 사용됩니다.
     *
     * @param strokeId 찾을 스트로크 ID
     * @return 스트로크 또는 null
     */
    fun findStroke(strokeId: String): Stroke? {
        return strokes.find { it.id == strokeId }
    }

    /**
     * 모든 스트로크를 리스트로 반환
     *
     * 외부로 스트로크 리스트를 전달할 때 사용됩니다.
     * 예: ViewModel → Repository 저장
     *
     * @return 스트로크 리스트 복사본
     */
    fun getAllStrokes(): List<Stroke> {
        return strokes.toList()
    }

    /**
     * 스트로크 리스트 일괄 설정
     *
     * 문서 로드 시 사용됩니다.
     * 예: Repository → ViewModel → InkStrokeManager
     *
     * @param newStrokes 새로운 스트로크 리스트
     */
    fun loadStrokes(newStrokes: List<Stroke>) {
        strokes = newStrokes
    }

    /**
     * 상태 초기화
     *
     * 모든 스트로크를 초기화합니다.
     * 새 문서 시작 시 사용됩니다.
     */
    fun reset() {
        strokes = emptyList()
    }
}
