package com.starpiece.docunote.domain.editor

import android.util.Log
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.model.DocumentPosition

/**
 * SelectionManager 구현
 *
 * TextEditorEngine과 협력하여 선택 영역을 관리합니다.
 *
 * 설계 문서: DOCUNOTE-33 선택 영역 구현 계획 Section 2.2.1
 *
 * @property textEditorEngine 텍스트 편집 엔진 (의존성)
 * @property layoutEngine 레이아웃 엔진 (Paragraph bounds 계산용, Phase 2 추가)
 *
 * 사용 예시:
 * ```kotlin
 * val textEditorEngine = TextEditorEngineImpl(...)
 * val layoutEngine = LayoutEngineImpl(...)
 * val selectionManager = SelectionManagerImpl(textEditorEngine, layoutEngine)
 *
 * // 선택 영역 설정
 * selectionManager.setSelection(paragraph, 0, 5)
 *
 * // 선택 영역 삭제
 * selectionManager.deleteSelection()
 *
 * // 서식 적용
 * selectionManager.applyFormatToSelection(TextFormat(bold = true))
 *
 * // 선택 영역 bounds 가져오기 (Phase 2)
 * val bounds = selectionManager.getSelectionBounds()
 * ```
 */
class SelectionManagerImpl(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: com.starpiece.docunote.domain.layout.LayoutEngine? = null
) : SelectionManager {

    /**
     * 현재 선택 영역
     *
     * null이면 선택 영역이 없는 상태입니다.
     * SelectionModel.isEmpty()가 true이면 빈 선택 영역입니다.
     */
    private var currentSelection: SelectionModel? = null

    override fun getSelection(): SelectionModel? = currentSelection

    override fun setSelection(paragraph: Paragraph, startOffset: Int, endOffset: Int) {
        // 정규화 (역방향 선택 처리)
        val (start, end) = if (startOffset > endOffset) {
            endOffset to startOffset
        } else {
            startOffset to endOffset
        }

        currentSelection = SelectionModel(paragraph, start, end)

        Log.d(TAG, "setSelection() - paragraph=${paragraph.id}, [$start, $end), length=${end - start}")
    }

    override fun clearSelection() {
        currentSelection = null
        Log.d(TAG, "clearSelection()")
    }

    override fun hasSelection(): Boolean {
        val result = currentSelection?.isEmpty() == false
        Log.d(TAG, "hasSelection() = $result (currentSelection=$currentSelection, isEmpty=${currentSelection?.isEmpty()})")
        return result
    }

    override fun deleteSelection(): Boolean {
        val selection = currentSelection ?: return false
        if (selection.isEmpty()) return false

        Log.d(TAG, "deleteSelection() - text='${selection.getSelectedText()}'")

        // 1. Paragraph offset → Run 매핑 (검증용)
        val (startRun, startRunOffset) = selection.paragraph.mapToRun(selection.startOffset)
        val (endRun, endRunOffset) = selection.paragraph.mapToRun(selection.endOffset)

        if (startRun == null || endRun == null) {
            Log.w(TAG, "Invalid selection: Run not found")
            clearSelection()
            return false
        }

        // 2. TextEditorEngine에 삭제 위임
        // (Run 분할/병합 로직은 TextEditorEngine 책임)
        textEditorEngine.deleteRange(
            paragraph = selection.paragraph,
            startOffset = selection.startOffset,
            endOffset = selection.endOffset
        )

        // 3. 선택 해제
        clearSelection()

        // 4. 커서를 선택 시작 위치로 이동
        // DocumentPosition 변환: Paragraph offset → (Run, Run offset)
        val section = selection.paragraph.parentSection
            ?: throw IllegalStateException("Paragraph has no parent Section")

        val (run, runOffset) = selection.paragraph.mapToRun(selection.startOffset)

        val documentPosition = DocumentPosition(
            section = section,
            paragraph = selection.paragraph,
            run = run,
            offset = runOffset
        )
        textEditorEngine.setCursorPosition(documentPosition)

        return true
    }

    override fun copySelection(): String? {
        val selection = currentSelection ?: return null
        if (selection.isEmpty()) return null

        val text = selection.getSelectedText()
        Log.d(TAG, "copySelection() - text='$text'")

        return text
    }

    override fun pasteAtSelection(text: String) {
        val selection = currentSelection

        if (selection != null && !selection.isEmpty()) {
            // 선택 영역이 있으면 삭제 후 삽입
            deleteSelection()
        }

        // 현재 커서 위치에 텍스트 삽입
        textEditorEngine.insertText(text)

        Log.d(TAG, "pasteAtSelection() - text='$text'")
    }

    override fun applyFormatToSelection(format: TextFormat): Boolean {
        val selection = currentSelection ?: return false
        if (selection.isEmpty()) return false

        Log.d(TAG, "applyFormatToSelection() - format=$format")

        // TextEditorEngine에 서식 적용 위임
        textEditorEngine.applyFormatToRange(
            paragraph = selection.paragraph,
            startOffset = selection.startOffset,
            endOffset = selection.endOffset,
            format = format
        )

        return true
    }

    override fun getSelectionBounds(): com.starpiece.docunote.domain.layout.model.RectEMU? {
        val selection = currentSelection ?: return null
        if (selection.isEmpty()) return null

        // LayoutEngine이 없으면 null 반환 (MVP Phase 2에서는 optional)
        val engine = layoutEngine ?: run {
            Log.w(TAG, "getSelectionBounds() - LayoutEngine not available")
            return null
        }

        // DOCUNOTE-58 Phase 1.5 Phase 2: Run 레벨 정밀 bounds 계산
        // LayoutEngine.getSelectionBounds()를 사용하여 실제 텍스트 폭 측정
        val selectionBounds = engine.getSelectionBounds(
            paragraph = selection.paragraph,
            startOffset = selection.startOffset,
            endOffset = selection.endOffset
        )

        Log.d(TAG, "getSelectionBounds() - paragraph=${selection.paragraph.id}, " +
            "selection=[${selection.startOffset}, ${selection.endOffset}), " +
            "length=${selection.endOffset - selection.startOffset}, " +
            "bounds=$selectionBounds")

        // Phase 1.5 Phase 2: 정밀한 selection bounds 반환
        // TextRenderer를 통해 실제 텍스트 폭이 반영됨 (3158px → ~100-200px)
        return selectionBounds
    }

    companion object {
        private const val TAG = "SelectionManager"
    }
}
