package com.starpiece.docunote.presentation.ui.editor

import android.util.Log
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 서식 관리 ViewModel (DOCUNOTE-64 Stage 4)
 *
 * EditorViewModel에서 서식 적용 관련 책임을 분리한 클래스입니다.
 * 텍스트 서식(Bold, Italic, Underline 등), 폰트 설정, 정렬 기능을 담당합니다.
 *
 * 책임:
 * - 텍스트 서식 토글 (Bold, Italic, Underline)
 * - 폰트 설정 (FontSize, FontFamily)
 * - 단락 정렬 설정 (TextAlignment)
 * - 선택 영역 서식 적용
 * - ViewState 업데이트 및 렌더링 트리거
 *
 * 분리된 함수:
 * - applyFormat(format)
 * - toggleBold()
 * - toggleItalic()
 * - toggleUnderline()
 * - setFontSize(fontSize)
 * - setFontFamily(fontFamily)
 * - applyAlignment(alignment)
 * - applyFormatToSelection(format)
 * - getCurrentFormat() → SimpleTextFormat (내부 헬퍼)
 * - simpleFormatToTextFormat(format) → TextFormat (내부 헬퍼)
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property layoutEngine 레이아웃 엔진 (정렬 변경 시 필요)
 * @property selectionManager 선택 영역 관리자 (선택 영역 서식 적용)
 * @property viewModelScope ViewModel의 코루틴 스코프
 * @property onViewStateUpdated ViewState 업데이트 콜백 (currentFormat, currentAlignment, renderVersion)
 */
class FormattingViewModel(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: LayoutEngine,
    private val selectionManager: SelectionManager,
    private val viewModelScope: CoroutineScope,
    private val getCurrentFormat: () -> SimpleTextFormat,
    private val getCurrentAlignment: () -> TextAlignment,
    private val onViewStateUpdated: (SimpleTextFormat?, TextAlignment?, Boolean) -> Unit,
    private val onRenderRequested: () -> Unit
) {
    companion object {
        private const val TAG = "FormattingViewModel"
    }

    /**
     * 서식 적용
     *
     * MVP Phase 1: 현재 커서 위치의 서식 변경
     * Phase 2: 선택된 영역에 서식 적용
     *
     * @param format 적용할 서식
     */
    fun applyFormat(format: SimpleTextFormat) {
        viewModelScope.launch {
            textEditorEngine.applyFormat(format)
            onViewStateUpdated(format, null, true) // currentFormat, renderVersion
        }
    }

    /**
     * Bold 토글
     */
    fun toggleBold() {
        val currentFormat = getCurrentFormat()
        val newFormat = currentFormat.copy(isBold = !currentFormat.isBold)
        applyFormat(newFormat)
    }

    /**
     * Italic 토글
     */
    fun toggleItalic() {
        val currentFormat = getCurrentFormat()
        val newFormat = currentFormat.copy(isItalic = !currentFormat.isItalic)
        applyFormat(newFormat)
    }

    /**
     * Underline 토글
     */
    fun toggleUnderline() {
        val currentFormat = getCurrentFormat()
        val newFormat = currentFormat.copy(isUnderline = !currentFormat.isUnderline)
        applyFormat(newFormat)
    }

    /**
     * 폰트 크기 설정
     *
     * @param fontSize 폰트 크기
     */
    fun setFontSize(fontSize: FontSize) {
        val currentFormat = getCurrentFormat()
        val newFormat = currentFormat.copy(fontSize = fontSize)
        applyFormat(newFormat)
    }

    /**
     * 폰트 패밀리 설정
     *
     * @param fontFamily 폰트 패밀리
     */
    fun setFontFamily(fontFamily: FontFamily) {
        val currentFormat = getCurrentFormat()
        val newFormat = currentFormat.copy(fontFamily = fontFamily)
        applyFormat(newFormat)
    }

    /**
     * 정렬 변경
     *
     * MVP Phase 1: 현재 커서가 있는 Paragraph의 정렬 변경
     * Phase 2: 선택된 여러 Paragraph에 적용
     *
     * @param alignment 정렬 방식
     */
    fun applyAlignment(alignment: TextAlignment) {
        viewModelScope.launch {
            textEditorEngine.applyAlignment(alignment)
            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            onViewStateUpdated(null, alignment, true) // currentAlignment, renderVersion
        }
    }

    /**
     * 선택 영역에 서식 적용 (DOCUNOTE-33 Phase 1)
     *
     * SelectionManager를 통해 선택된 영역에 서식을 적용합니다.
     *
     * @param format 적용할 서식
     */
    fun applyFormatToSelection(format: SimpleTextFormat) {
        viewModelScope.launch {
            try {
                val textFormat = simpleFormatToTextFormat(format)
                if (selectionManager.applyFormatToSelection(textFormat)) {
                    onRenderRequested()
                    Log.d(TAG, "Format applied: $format")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to apply format", e)
            }
        }
    }

    /**
     * SimpleTextFormat → TextFormat 변환
     *
     * Presentation Layer의 SimpleTextFormat을 Domain Layer의 TextFormat으로 변환합니다.
     *
     * @param format SimpleTextFormat
     * @return TextFormat
     */
    private fun simpleFormatToTextFormat(format: SimpleTextFormat): TextFormat {
        return TextFormat(
            bold = format.isBold,
            italic = format.isItalic,
            underline = format.isUnderline,
            fontSize = (format.fontSize.toPoints() * 2).toInt(),  // Convert points to half-points
            fontFamily = format.fontFamily
        )
    }
}
