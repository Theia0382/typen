package com.starpiece.docunote.presentation.ui.editor

import android.util.Log
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 단락 관리 ViewModel (DOCUNOTE-64 Stage 5)
 *
 * EditorViewModel에서 단락 조작 및 서식 관련 책임을 분리한 클래스입니다.
 * 단락 수준의 속성(정렬, 들여쓰기, 줄 간격 등)을 담당합니다.
 *
 * 책임:
 * - 단락 정렬 설정 (TextAlignment)
 * - 단락 들여쓰기 설정 (향후 구현 예정)
 * - 줄 간격 설정 (향후 구현 예정)
 * - 글머리 기호/번호 매기기 (향후 구현 예정)
 * - ViewState 업데이트 및 렌더링 트리거
 *
 * 분리된 함수:
 * - applyAlignment(alignment)
 *
 * 향후 추가 예정:
 * - setParagraphIndentation(firstLine, left, right)
 * - setParagraphLineSpacing(spacing)
 * - setParagraphBullet(bullet)
 * - setParagraphNumbering(numbering)
 * - getCurrentParagraphProperties()
 * - deleteParagraph()
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property layoutEngine 레이아웃 엔진 (정렬 변경 시 레이아웃 재계산 필요)
 * @property viewModelScope ViewModel의 코루틴 스코프
 * @property getCurrentAlignment 현재 정렬 상태 조회 함수
 * @property onViewStateUpdated ViewState 업데이트 콜백 (currentAlignment, renderVersion)
 */
class ParagraphViewModel(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: LayoutEngine,
    private val viewModelScope: CoroutineScope,
    private val getCurrentAlignment: () -> TextAlignment,
    private val onViewStateUpdated: (TextAlignment?, Boolean) -> Unit
) {
    companion object {
        private const val TAG = "ParagraphViewModel"
    }

    /**
     * Paragraph 경계 조회 (Phase 3 Stage 7)
     *
     * RenderingPipelineFactory의 TextLayer 생성 시 필요한 메서드입니다.
     *
     * @param paragraph 조회할 Paragraph
     * @return Paragraph의 EMU 단위 경계 사각형
     */
    fun getParagraphBounds(paragraph: com.starpiece.docunote.domain.document.model.Paragraph): com.starpiece.docunote.domain.layout.model.RectEMU {
        return layoutEngine.getParagraphBounds(paragraph)
    }

    /**
     * 정렬 변경
     *
     * 현재 커서가 있는 Paragraph의 정렬을 변경합니다.
     *
     * MVP Phase 1: 현재 커서가 있는 단락의 정렬 변경
     * Phase 2: 선택된 여러 단락에 일괄 적용 (SelectionManager 연동)
     *
     * 처리 순서:
     * 1. TextEditorEngine을 통해 단락 정렬 변경
     * 2. LayoutEngine에서 레이아웃 재계산 (정렬 변경 시 줄 바꿈 위치 변경 가능)
     * 3. ViewState 업데이트 (currentAlignment, renderVersion)
     *
     * @param alignment 정렬 방식 (LEFT, CENTER, RIGHT, JUSTIFY)
     */
    fun applyAlignment(alignment: TextAlignment) {
        viewModelScope.launch {
            try {
                textEditorEngine.applyAlignment(alignment)
                layoutEngine.calculateLayout(textEditorEngine.getDocument())
                onViewStateUpdated(alignment, true) // currentAlignment, renderVersion
                Log.d(TAG, "Alignment applied: $alignment")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to apply alignment: $alignment", e)
            }
        }
    }

    // Future functions (placeholder comments for architecture clarity):

    /**
     * 단락 들여쓰기 설정 (향후 구현)
     *
     * @param firstLineIndent 첫 줄 들여쓰기 (EMU)
     * @param leftIndent 왼쪽 들여쓰기 (EMU)
     * @param rightIndent 오른쪽 들여쓰기 (EMU)
     */
    // fun setParagraphIndentation(firstLineIndent: Int, leftIndent: Int, rightIndent: Int)

    /**
     * 줄 간격 설정 (향후 구현)
     *
     * @param spacing 줄 간격 배율 (1.0 = 기본, 1.5 = 1.5배, 2.0 = 2배)
     */
    // fun setParagraphLineSpacing(spacing: Float)

    /**
     * 글머리 기호 설정 (향후 구현)
     *
     * @param bulletStyle 글머리 기호 스타일 (null = 제거)
     */
    // fun setParagraphBullet(bulletStyle: BulletStyle?)

    /**
     * 번호 매기기 설정 (향후 구현)
     *
     * @param numberingStyle 번호 매기기 스타일 (null = 제거)
     */
    // fun setParagraphNumbering(numberingStyle: NumberingStyle?)

    /**
     * 현재 단락 속성 조회 (향후 구현)
     *
     * @return 현재 커서 위치 단락의 속성
     */
    // fun getCurrentParagraphProperties(): ParagraphProperties

    /**
     * 단락 삭제 (향후 구현)
     *
     * 현재 커서가 있는 단락을 삭제하고 이전 단락과 병합합니다.
     */
    // fun deleteParagraph()
}
