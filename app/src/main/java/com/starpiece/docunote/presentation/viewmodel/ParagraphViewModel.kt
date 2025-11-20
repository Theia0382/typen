package com.starpiece.docunote.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.SelectionManagerImpl
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.presentation.viewmodel.ClipboardEvent
import com.starpiece.docunote.presentation.events.ParagraphEvent
import com.starpiece.docunote.ui.selection.SelectionState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 단락 관리 ViewModel (DOCUNOTE-64 Stage 5, Stage 8-1, DOCUNOTE-73 Phase 1 Stage 4)
 *
 * EditorViewModel에서 단락 조작 및 서식 관련 책임을 분리한 클래스입니다.
 * 단락 수준의 속성(정렬, 들여쓰기, 줄 간격 등)을 담당합니다.
 *
 * 책임:
 * - 단락 정렬 설정 (TextAlignment)
 * - 단락 들여쓰기 설정 (향후 구현 예정)
 * - 줄 간격 설정 (향후 구현 예정)
 * - 글머리 기호/번호 매기기 (향후 구현 예정)
 * - StateFlow 기반 이벤트 발행 (DOCUNOTE-73)
 * - Clipboard 이벤트 관리 (Stage 8-1)
 * - Selection 상태 노출 (Stage 8-1)
 *
 * Before (콜백 패턴):
 * - onViewStateUpdated: (TextAlignment?, Boolean) -> Unit
 * - getCurrentAlignment: () -> TextAlignment
 *
 * After (StateFlow 패턴):
 * - emitEvent(ParagraphEvent.AlignmentChanged)
 * - 내부적으로 alignment 상태 유지
 *
 * 분리된 함수:
 * - applyAlignment(alignment)
 * - requestCopy() (Stage 8-1)
 * - requestPaste() (Stage 8-1)
 * - requestDelete() (Stage 8-1)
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
 * @property selectionManager 선택 영역 관리자 (Stage 8-1)
 */
class ParagraphViewModel(
    private val textEditorEngine: TextEditorEngine,
    val layoutEngine: LayoutEngine, // public: RenderingPipelineFactory에서 접근 필요
    private val selectionManager: SelectionManager? = null
) : BaseViewModel() {
    companion object {
        private const val TAG = "ParagraphViewModel"
    }

    // StateFlow: 현재 정렬 상태
    private val _currentAlignment = MutableStateFlow(TextAlignment.LEFT)
    val currentAlignment: StateFlow<TextAlignment> = _currentAlignment.asStateFlow()

    // DOCUNOTE-64 Stage 8-1: Clipboard 이벤트 (EditorViewModel에서 이동)
    private val _clipboardEvent = MutableSharedFlow<ClipboardEvent>()
    val clipboardEvent: SharedFlow<ClipboardEvent> = _clipboardEvent.asSharedFlow()

    // DOCUNOTE-64 Stage 8-1: SelectionState StateFlow (EditorViewModel에서 이동)
    val selectionStateFlow: StateFlow<SelectionState>
        get() = (selectionManager as? SelectionManagerImpl)?.selectionState
            ?: MutableStateFlow(SelectionState.None).asStateFlow()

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
     * DOCUNOTE-73 Phase 1 Stage 4: StateFlow 기반 이벤트 발행
     *
     * 처리 순서:
     * 1. TextEditorEngine을 통해 단락 정렬 변경
     * 2. LayoutEngine에서 레이아웃 재계산 (정렬 변경 시 줄 바꿈 위치 변경 가능)
     * 3. StateFlow 업데이트 및 이벤트 발행
     *
     * @param alignment 정렬 방식 (LEFT, CENTER, RIGHT, JUSTIFY)
     */
    fun applyAlignment(alignment: TextAlignment) {
        viewModelScope.launch {
            try {
                textEditorEngine.applyAlignment(alignment)
                layoutEngine.calculateLayout(textEditorEngine.getDocument())

                // StateFlow 업데이트
                _currentAlignment.value = alignment

                // StateFlow 기반 이벤트 발행
                emitEvent(ParagraphEvent.AlignmentChanged(alignment))
                Log.d(TAG, "Alignment applied: $alignment")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to apply alignment: $alignment", e)
            }
        }
    }

    /**
     * Clipboard 복사 요청 (DOCUNOTE-64 Stage 8-1)
     *
     * EditorViewModel에서 마이그레이션된 메서드입니다.
     * ClipboardEvent.Copy 이벤트를 발행합니다.
     *
     * 사용 예시:
     * ```kotlin
     * // Activity
     * lifecycleScope.launch {
     *     paragraphViewModel.clipboardEvent.collect { event ->
     *         when (event) {
     *             is ClipboardEvent.Copy -> handleCopy()
     *             is ClipboardEvent.Paste -> handlePaste()
     *             is ClipboardEvent.Delete -> handleDelete()
     *         }
     *     }
     * }
     *
     * // ViewModel
     * paragraphViewModel.requestCopy()
     * ```
     */
    fun requestCopy() {
        viewModelScope.launch {
            _clipboardEvent.emit(ClipboardEvent.Copy)
        }
    }

    /**
     * Clipboard 붙여넣기 요청 (DOCUNOTE-64 Stage 8-1)
     *
     * EditorViewModel에서 마이그레이션된 메서드입니다.
     * ClipboardEvent.Paste 이벤트를 발행합니다.
     */
    fun requestPaste() {
        viewModelScope.launch {
            _clipboardEvent.emit(ClipboardEvent.Paste)
        }
    }

    /**
     * 선택 영역 삭제 요청 (DOCUNOTE-64 Stage 8-1)
     *
     * EditorViewModel에서 마이그레이션된 메서드입니다.
     * ClipboardEvent.Delete 이벤트를 발행합니다.
     *
     * 주의: 이 메서드는 실제 삭제를 수행하지 않습니다.
     * 이벤트만 발행하며, EditorActivity에서 실제 삭제를 처리합니다.
     */
    fun requestDelete() {
        viewModelScope.launch {
            _clipboardEvent.emit(ClipboardEvent.Delete)
        }
    }

    /**
     * 선택 영역 복사 (DOCUNOTE-74 Stage 3)
     *
     * EditorViewModel에서 마이그레이션된 메서드입니다.
     * 선택된 텍스트를 반환합니다.
     * 클립보드 관리는 호출자(EditorActivity)가 담당합니다.
     *
     * @return 복사된 텍스트 또는 null (선택 영역이 없거나 selectionManager가 없는 경우)
     */
    fun copySelection(): String? {
        return selectionManager?.copySelection()
    }

    /**
     * 선택 영역에 붙여넣기 (DOCUNOTE-74 Stage 3)
     *
     * EditorViewModel에서 마이그레이션된 메서드입니다.
     * 선택된 텍스트를 삭제하고 새 텍스트를 삽입합니다.
     * 선택 영역이 없으면 현재 커서 위치에 삽입합니다.
     *
     * 렌더링 트리거는 SelectionManager 내부에서 처리됩니다.
     *
     * @param text 붙여넣을 텍스트
     */
    fun pasteAtSelection(text: String) {
        viewModelScope.launch {
            try {
                selectionManager?.pasteAtSelection(text)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Text pasted: $text")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to paste text", e)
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
