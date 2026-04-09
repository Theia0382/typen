package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.application.events.FormatEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 서식 관리 ViewModel (DOCUNOTE-64 Stage 4, DOCUNOTE-73 Phase 1 Stage 3)
 *
 * EditorViewModel에서 서식 적용 관련 책임을 분리한 클래스입니다.
 * 텍스트 서식(Bold, Italic, Underline 등), 폰트 설정 기능을 담당합니다.
 *
 * 책임:
 * - 텍스트 서식 토글 (Bold, Italic, Underline)
 * - 폰트 설정 (FontSize, FontFamily)
 * - 선택 영역 서식 적용
 * - StateFlow 기반 이벤트 발행 (DOCUNOTE-73)
 *
 * Before (콜백 패턴):
 * - onViewStateUpdated: (SimpleTextFormat?, Boolean) -> Unit
 * - onRenderRequested: () -> Unit
 * - getCurrentFormat: () -> SimpleTextFormat
 *
 * After (StateFlow 패턴):
 * - formattingState: StateFlow<FormattingViewState>
 * - emitEvent(FormatEvent.FormatChanged)
 *
 * 분리된 함수:
 * - applyFormat(format)
 * - toggleBold()
 * - toggleItalic()
 * - toggleUnderline()
 * - toggleStrikethrough()
 * - setFontSize(fontSize)
 * - setFontFamily(fontFamily)
 * - applyFormatToSelection(format)
 * - simpleFormatToTextFormat(format) → TextFormat (내부 헬퍼)
 *
 * Note: applyAlignment은 Stage 5에서 ParagraphViewModel로 이동됨 (단락 수준 속성)
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property selectionManager 선택 영역 관리자 (선택 영역 서식 적용)
 * @property layoutEngine 레이아웃 엔진 (서식 변경 후 레이아웃 재계산, DOCUNOTE-115 bugfix)
 */
class FormattingViewModel(
    private val textEditorEngine: TextEditorEngine,
    private val selectionManager: SelectionManager,
    private val layoutEngine: LayoutEngine
) : BaseViewModel() {
    companion object {
        private const val TAG = "FormattingViewModel"
    }

    // StateFlow: 현재 서식 상태
    private val _formattingState = MutableStateFlow(FormattingViewState())
    val formattingState: StateFlow<FormattingViewState> = _formattingState.asStateFlow()

    /**
     * 서식 적용
     *
     * MVP Phase 1: 현재 커서 위치의 서식 변경
     * Phase 2: 선택된 영역에 서식 적용
     *
     * DOCUNOTE-73 Phase 1 Stage 3: StateFlow 기반 이벤트 발행
     *
     * @param format 적용할 서식
     */
    fun applyFormat(format: SimpleTextFormat) {
        viewModelScope.launch {
            textEditorEngine.applyFormat(format)

            // DOCUNOTE-115 bugfix: 서식 변경 후 레이아웃 재계산
            // applyFormat()은 TextEditorEngine 내부에서 layoutEngine.invalidate(paragraph)를 호출하여
            // 해당 paragraph의 lineLayoutCache를 제거하고 layoutValid = false로 설정한다.
            // 이후 calculateLayout()을 호출하지 않으면 PositionCalculator가 다중 줄 레이아웃 정보 없이
            // 단일 줄 fallback으로 커서 위치를 계산하여 잘못된 커서 위치가 표시된다.
            layoutEngine.calculateLayout(textEditorEngine.getDocument())

            _formattingState.value = _formattingState.value.copy(currentFormat = format)

            // StateFlow 기반 이벤트 발행
            emitEvent(FormatEvent.FormatChanged(format))
        }
    }

    /**
     * Bold 토글
     */
    fun toggleBold() {
        val currentFormat = _formattingState.value.currentFormat
        val newFormat = currentFormat.copy(isBold = !currentFormat.isBold)
        applyFormat(newFormat)
    }

    /**
     * Italic 토글
     */
    fun toggleItalic() {
        val currentFormat = _formattingState.value.currentFormat
        val newFormat = currentFormat.copy(isItalic = !currentFormat.isItalic)
        applyFormat(newFormat)
    }

    /**
     * Underline 토글
     */
    fun toggleUnderline() {
        val currentFormat = _formattingState.value.currentFormat
        val newFormat = currentFormat.copy(isUnderline = !currentFormat.isUnderline)
        applyFormat(newFormat)
    }

    /**
     * Strikethrough 토글
     */
    fun toggleStrikethrough() {
        val currentFormat = _formattingState.value.currentFormat
        val newFormat = currentFormat.copy(isStrikethrough = !currentFormat.isStrikethrough)
        applyFormat(newFormat)
    }

    /**
     * 폰트 크기 설정 (DOCUNOTE-39)
     *
     * @param fontSize 폰트 크기 (포인트, Float)
     */
    fun setFontSize(fontSize: Float) {
        val currentFormat = _formattingState.value.currentFormat
        // 유효성 검증 및 클램핑
        val validFontSize = FontSizePresets.clamp(fontSize)
        val newFormat = currentFormat.copy(fontSize = validFontSize)
        applyFormat(newFormat)
    }

    /**
     * 폰트 패밀리 설정
     *
     * @param fontFamily 폰트 패밀리
     */
    fun setFontFamily(fontFamily: FontFamily) {
        val currentFormat = _formattingState.value.currentFormat
        val newFormat = currentFormat.copy(fontFamily = fontFamily)
        applyFormat(newFormat)
    }

    /**
     * 텍스트 색상 설정 (DOCUNOTE-36)
     *
     * @param color ARGB 색상 값 (예: 0xFFFF0000.toInt() = 빨간색)
     */
    fun setTextColor(color: Int) {
        val currentFormat = _formattingState.value.currentFormat
        val newFormat = currentFormat.copy(color = color)
        applyFormat(newFormat)
    }

    /**
     * 선택 영역에 서식 적용 (DOCUNOTE-33 Phase 1)
     *
     * SelectionManager를 통해 선택된 영역에 서식을 적용합니다.
     *
     * DOCUNOTE-73 Phase 1 Stage 3: StateFlow 기반 이벤트 발행
     *
     * @param format 적용할 서식
     */
    fun applyFormatToSelection(format: SimpleTextFormat) {
        viewModelScope.launch {
            try {
                val textFormat = simpleFormatToTextFormat(format)
                if (selectionManager.applyFormatToSelection(textFormat)) {
                    // DOCUNOTE-115 bugfix: 선택 영역 서식 변경 후 레이아웃 재계산
                    // applyFormatToSelection()은 내부에서 textEditorEngine.applyFormatToRange()를 호출하며,
                    // 이는 layoutEngine.invalidate(paragraph)를 트리거한다.
                    // calculateLayout()을 호출하여 변경된 서식에 맞는 줄 바꿈을 재계산해야
                    // PositionCalculator가 정확한 커서/선택 위치를 계산할 수 있다.
                    layoutEngine.calculateLayout(textEditorEngine.getDocument())

                    _formattingState.value = _formattingState.value.copy(currentFormat = format)

                    // StateFlow 기반 이벤트 발행
                    emitEvent(FormatEvent.FormatChanged(format))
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
     * DOCUNOTE-39: fontSize가 Float 타입으로 변경됨, FontSizePresets.toHalfPoints() 사용
     *
     * @param format SimpleTextFormat
     * @return TextFormat
     */
    private fun simpleFormatToTextFormat(format: SimpleTextFormat): TextFormat {
        return TextFormat(
            bold = format.isBold,
            italic = format.isItalic,
            underline = format.isUnderline,
            strikethrough = format.isStrikethrough,
            fontSize = FontSizePresets.toHalfPoints(format.fontSize),  // DOCUNOTE-39: FontSizePresets 사용
            fontFamily = format.fontFamily,
            color = format.color  // DOCUNOTE-36: TextColor 지원
        )
    }
}
