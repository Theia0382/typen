package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.SelectionManagerImpl
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.application.viewmodel.ClipboardEvent
import com.starpiece.docunote.application.viewmodel.WordBounds
import com.starpiece.docunote.application.events.ParagraphEvent
import com.starpiece.docunote.application.events.DocumentEvent
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 단락 관리 ViewModel (DOCUNOTE-64 Stage 5, Stage 8-1, DOCUNOTE-73 Phase 1 Stage 4, DOCUNOTE-92 Stage 7)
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
 * - 붙여넣기 후 커서 동기화 (DOCUNOTE-92 Stage 7)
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
 * - pasteAtSelection() (DOCUNOTE-92 Stage 7: cursorViewModel 동기화 추가)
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
 * @property cursorViewModel 커서 ViewModel (DOCUNOTE-92 Stage 7: 붙여넣기 후 커서 동기화)
 */
class ParagraphViewModel(
    private val textEditorEngine: TextEditorEngine,
    val layoutEngine: LayoutEngine, // public: RenderingPipelineFactory에서 접근 필요
    private val selectionManager: SelectionManager? = null,
    private val cursorViewModel: CursorViewModel? = null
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
     * 선택 영역 복사 (DOCUNOTE-74 Stage 3, DOCUNOTE-35 Stage 15)
     *
     * EditorViewModel에서 마이그레이션된 메서드입니다.
     * 선택된 텍스트를 반환합니다.
     * 클립보드 관리는 호출자(EditorActivity)가 담당합니다.
     *
     * Stage 15: getSelectedTextV2() 사용으로 Single/Multi 통합 처리
     *
     * @return 복사된 텍스트 또는 null (선택 영역이 없거나 selectionManager가 없는 경우)
     */
    fun copySelection(): String? {
        return selectionManager?.getSelectedTextV2()
    }

    /**
     * 선택 영역에 붙여넣기 (DOCUNOTE-74 Stage 3, DOCUNOTE-92 Stage 7)
     *
     * EditorViewModel에서 마이그레이션된 메서드입니다.
     * 선택된 텍스트를 삭제하고 새 텍스트를 삽입합니다.
     * 선택 영역이 없으면 현재 커서 위치에 삽입합니다.
     *
     * DOCUNOTE-92 Stage 7: 붙여넣기 후 커서 동기화 추가
     * - layoutEngine.calculateLayout() 호출: 레이아웃 재계산
     * - cursorViewModel.syncCursorState() 호출: TextEditorEngine 커서 → CursorViewModel 동기화
     * - emitEvent(DocumentEvent.DocumentChanged) 호출: UI 갱신 이벤트
     *
     * 처리 순서:
     * 1. SelectionManager를 통해 선택 영역에 텍스트 붙여넣기 (내부적으로 TextEditorEngine 커서 업데이트)
     * 2. LayoutEngine에서 레이아웃 재계산 (텍스트 길이 변화로 인한 레이아웃 변경)
     * 3. CursorViewModel에 TextEditorEngine 커서 상태 동기화
     * 4. UI 갱신 이벤트 발행
     *
     * @param text 붙여넣을 텍스트
     */
    fun pasteAtSelection(text: String) {
        viewModelScope.launch {
            try {
                selectionManager?.pasteAtSelection(text)

                // DOCUNOTE-92 Stage 7: 레이아웃 재계산
                layoutEngine.calculateLayout(textEditorEngine.getDocument())

                // DOCUNOTE-92 Stage 7: 커서 상태 동기화 (TextEditorEngine 커서 → CursorViewModel)
                cursorViewModel?.syncCursorState()

                // UI 갱신 이벤트 (TextInputViewModel 패턴 준수)
                emitEvent(DocumentEvent.DocumentChanged)

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Text pasted: $text")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to paste text", e)
            }
        }
    }

    // ========================================
    // DOCUNOTE-74 Stage 8: Selection/Clipboard 메서드 (EditorViewModel에서 이관)
    // ========================================

    /**
     * 복사 가능 여부 확인 (DOCUNOTE-74 Stage 8)
     *
     * 선택 영역이 있는지 확인합니다.
     *
     * @return 선택 영역이 있으면 true
     */
    fun canCopy(): Boolean {
        return selectionManager?.hasSelection() ?: false
    }

    /**
     * 삭제 가능 여부 확인 (DOCUNOTE-74 Stage 8)
     *
     * 선택 영역이 있는지 확인합니다.
     *
     * @return 선택 영역이 있으면 true
     */
    fun canDelete(): Boolean {
        return selectionManager?.hasSelection() ?: false
    }

    /**
     * 선택 영역 삭제 (DOCUNOTE-74 Stage 8, DOCUNOTE-35 Stage 15, Stage 20)
     *
     * SelectionManager를 통해 선택된 텍스트를 삭제합니다.
     *
     * Stage 15: Multi Paragraph 선택 지원
     * - isMultiParagraphSelection() 체크 후 분기
     * - Multi → deleteMultiSelection()
     * - Single → deleteSelection()
     *
     * Stage 20: UI 갱신 트리거 추가
     * - layoutEngine.calculateLayout() 호출: 레이아웃 재계산
     * - cursorViewModel.syncCursorState() 호출: 커서 동기화
     * - emitEvent(DocumentEvent.DocumentChanged) 호출: UI 갱신 이벤트
     *
     * @return 삭제 성공 여부
     */
    fun deleteSelection(): Boolean {
        val manager = selectionManager ?: return false
        viewModelScope.launch {
            val success = if (manager.isMultiParagraphSelection()) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "[Stage 15] deleteSelection: Multi Paragraph")
                }
                manager.deleteMultiSelection()
            } else {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "[Stage 15] deleteSelection: Single Paragraph")
                }
                manager.deleteSelection()
            }

            if (success) {
                // Stage 20: 레이아웃 재계산
                layoutEngine.calculateLayout(textEditorEngine.getDocument())

                // Stage 20: 커서 상태 동기화 (TextEditorEngine 커서 → CursorViewModel)
                cursorViewModel?.syncCursorState()

                // UI 갱신 이벤트 (pasteAtSelection() 패턴 준수)
                emitEvent(DocumentEvent.DocumentChanged)

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "[Stage 20] Selection deleted, UI refreshed")
                }
            }
        }
        return true
    }

    /**
     * 잘라내기 처리 (DOCUNOTE-74 Stage 8)
     *
     * 선택 영역을 복사하고 삭제합니다.
     * Clipboard 관리는 호출자(EditorActivity)가 담당합니다.
     *
     * @return 잘라낸 텍스트 또는 null
     */
    fun handleCut(): String? {
        val copiedText = copySelection()
        if (copiedText != null) {
            deleteSelection()
        }
        return copiedText
    }

    /**
     * 복사 처리 (DOCUNOTE-74 Stage 8)
     *
     * 선택된 텍스트를 반환합니다.
     * Clipboard 관리는 호출자(EditorActivity)가 담당합니다.
     *
     * @return 복사된 텍스트 또는 null
     */
    fun handleCopy(): String? {
        return copySelection()
    }

    /**
     * 붙여넣기 처리 (DOCUNOTE-74 Stage 8)
     *
     * Clipboard의 텍스트를 선택 영역에 붙여넣습니다.
     *
     * @param text 붙여넣을 텍스트
     */
    fun handlePaste(text: String) {
        pasteAtSelection(text)
    }

    /**
     * 삭제 처리 (DOCUNOTE-74 Stage 8)
     *
     * 선택된 텍스트를 삭제합니다.
     */
    fun handleDelete() {
        deleteSelection()
    }

    /**
     * 선택 시작 (DOCUNOTE-74 Stage 8)
     *
     * 터치 위치에서 단어 선택을 시작합니다.
     * 이는 EditorViewModel의 startSelection 로직을 위임합니다.
     *
     * @param screenX 화면 X 좌표
     * @param screenY 화면 Y 좌표
     * @param positionCalculator 좌표 변환기
     * @param viewportState 뷰포트 상태
     */
    fun startSelection(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator,
        viewportState: ViewportState
    ) {
        viewModelScope.launch {
            try {
                // 1. 터치 좌표 → HitTestResult 변환
                val result = positionCalculator.hitTest(screenX, screenY, viewportState)

                when (result) {
                    is com.starpiece.docunote.domain.layout.HitTestResult.Success -> {
                        // 2. Paragraph offset 계산
                        val paragraphOffset = if (result.run != null) {
                            result.paragraph.runs
                                .takeWhile { it != result.run }
                                .sumOf { it.text.length } + result.localOffset
                        } else {
                            result.localOffset
                        }

                        // 3. 단어 경계 탐지
                        val wordBounds = findWordBoundaries(result.paragraph, paragraphOffset)

                        // 4. SelectionManager에 단어 선택 영역 설정
                        if (selectionManager is SelectionManagerImpl && wordBounds.length() > 0) {
                            val bounds = calculateSelectionBounds(
                                paragraph = result.paragraph,
                                startOffset = wordBounds.start,
                                endOffset = wordBounds.end,
                                positionCalculator = positionCalculator
                            )
                            selectionManager.transitionToRange(
                                paragraph = result.paragraph,
                                start = wordBounds.start,
                                end = wordBounds.end,
                                bounds = bounds
                            )
                        }

                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Selection started at ($screenX, $screenY)")
                        }
                    }
                    else -> {
                        if (BuildConfig.DEBUG) {
                            Log.w(TAG, "Hit test failed for selection start")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start selection", e)
            }
        }
    }

    /**
     * 선택 영역 업데이트 (DOCUNOTE-74 Stage 8)
     *
     * 드래그 중 선택 영역을 확장합니다.
     *
     * @param screenX 화면 X 좌표
     * @param screenY 화면 Y 좌표
     * @param positionCalculator 좌표 변환기
     * @param viewportState 뷰포트 상태
     */
    fun updateSelection(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator,
        viewportState: ViewportState
    ) {
        viewModelScope.launch {
            try {
                // 1. 터치 좌표 → HitTestResult 변환
                val result = positionCalculator.hitTest(screenX, screenY, viewportState)

                when (result) {
                    is com.starpiece.docunote.domain.layout.HitTestResult.Success -> {
                        // 2. Paragraph offset 계산
                        val paragraphOffset = if (result.run != null) {
                            result.paragraph.runs
                                .takeWhile { it != result.run }
                                .sumOf { it.text.length } + result.localOffset
                        } else {
                            result.localOffset
                        }

                        // 3. SelectionManager에 선택 영역 확장
                        // [DOCUNOTE-35] Stage 11: Multi 상태 지원 - getSelectionV2() 사용
                        if (selectionManager is SelectionManagerImpl) {
                            val currentSelectionV2 = selectionManager.getSelectionV2()

                            // null 체크: 선택 영역이 없으면 early return
                            if (currentSelectionV2 == null) {
                                if (BuildConfig.DEBUG) {
                                    Log.w(TAG, "[Stage 11] No selection found, cannot update")
                                }
                                return@launch
                            }

                            // startParagraph, startOffset 추출 (Single/Multi 모두 처리)
                            val (startParagraph, startOffset) = when (currentSelectionV2) {
                                is com.starpiece.docunote.domain.editor.model.Selection.Single -> {
                                    currentSelectionV2.paragraph to currentSelectionV2.startOffset
                                }
                                is com.starpiece.docunote.domain.editor.model.Selection.Multi -> {
                                    currentSelectionV2.startParagraph to currentSelectionV2.startOffset
                                }
                            }

                            val endParagraph = result.paragraph

                            // [DOCUNOTE-35] Stage 9: Multi Paragraph 선택 지원
                            if (endParagraph != startParagraph) {
                                // 다른 Paragraph에서 드래그: Multi Paragraph 선택
                                if (BuildConfig.DEBUG) {
                                    Log.d(TAG, "[Stage 11] Multi Paragraph selection: ${startParagraph.id} -> ${endParagraph.id}")
                                }

                                val document = getDocument()
                                val allParagraphs = document.getAllParagraphs()

                                // Stage 12: positionCalculator 파라미터 추가
                                selectionManager.setSelectionMulti(
                                    startParagraph = startParagraph,
                                    startOffset = startOffset,
                                    endParagraph = endParagraph,
                                    endOffset = paragraphOffset,
                                    documentParagraphs = allParagraphs,
                                    positionCalculator = positionCalculator
                                )
                            } else {
                                // 같은 Paragraph 내 드래그: 기존 Single Paragraph 선택 로직
                                val start = minOf(startOffset, paragraphOffset)
                                val end = maxOf(startOffset, paragraphOffset)

                                val bounds = calculateSelectionBounds(
                                    paragraph = startParagraph,
                                    startOffset = start,
                                    endOffset = end,
                                    positionCalculator = positionCalculator
                                )
                                selectionManager.transitionToRange(
                                    paragraph = startParagraph,
                                    start = start,
                                    end = end,
                                    bounds = bounds
                                )
                            }
                        }

                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Selection updated at ($screenX, $screenY)")
                        }
                    }
                    else -> {
                        if (BuildConfig.DEBUG) {
                            Log.w(TAG, "Hit test failed for selection update")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update selection", e)
            }
        }
    }

    /**
     * 단어 경계 탐지 헬퍼 메서드 (DOCUNOTE-74 Stage 8)
     */
    private fun findWordBoundaries(paragraph: com.starpiece.docunote.domain.document.model.Paragraph, offset: Int): com.starpiece.docunote.application.viewmodel.WordBounds {
        val text = paragraph.getText()
        if (offset < 0 || offset > text.length) {
            return com.starpiece.docunote.application.viewmodel.WordBounds(offset, offset)
        }

        var start = offset
        var end = offset

        // 시작 위치 앞으로 이동 (공백까지)
        while (start > 0 && !text[start - 1].isWhitespace()) {
            start--
        }

        // 종료 위치 뒤로 이동 (공백까지)
        while (end < text.length && !text[end].isWhitespace()) {
            end++
        }

        return com.starpiece.docunote.application.viewmodel.WordBounds(start, end)
    }

    /**
     * 선택 영역 경계 계산 헬퍼 메서드 (DOCUNOTE-74 Stage 8, DOCUNOTE-92 Stage 2)
     *
     * 텍스트 범위의 실제 렌더링 경계를 계산합니다.
     * LayoutEngine으로 EMU 좌표의 bounds를 구한 후,
     * PositionCalculator로 화면 좌표로 변환합니다.
     *
     * @param paragraph 단락
     * @param startOffset 선택 시작 offset
     * @param endOffset 선택 종료 offset
     * @param positionCalculator 좌표 변환기
     * @return 화면 좌표의 선택 영역 경계
     */
    private fun calculateSelectionBounds(
        paragraph: com.starpiece.docunote.domain.document.model.Paragraph,
        startOffset: Int,
        endOffset: Int,
        positionCalculator: PositionCalculator
    ): com.starpiece.docunote.domain.layout.model.Rectangle2D {
        // 1. LayoutEngine으로 EMU 좌표의 선택 영역 bounds 계산
        val boundsEMU = layoutEngine.getSelectionBounds(paragraph, startOffset, endOffset)
            ?: return com.starpiece.docunote.domain.layout.model.Rectangle2D.EMPTY

        // 2. PositionCalculator로 EMU 좌표 → 화면 좌표 변환
        return positionCalculator.documentToScreenRect(boundsEMU)
    }

    /**
     * 현재 Document 조회 (DOCUNOTE-74 Stage 8)
     *
     * TextEditorEngine에서 현재 Document를 가져옵니다.
     *
     * @return 현재 Document
     */
    fun getDocument(): Document {
        return textEditorEngine.getDocument()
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
