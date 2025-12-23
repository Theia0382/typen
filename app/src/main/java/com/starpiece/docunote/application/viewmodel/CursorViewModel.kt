package com.starpiece.docunote.application.viewmodel

import android.graphics.PointF
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.HitTestResult
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.application.viewstate.CursorViewState
import com.starpiece.docunote.application.events.CursorEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 커서 관리 ViewModel (DOCUNOTE-64 Stage 2, DOCUNOTE-73 Phase 1 Stage 1.2)
 *
 * EditorViewModel에서 커서 이동 및 위치 관리 관련 책임을 분리한 클래스입니다.
 * 커서 이동, 화면 터치 기반 커서 위치 설정 기능을 담당합니다.
 *
 * 책임:
 * - 커서 이동 (left, right, up, down)
 * - 화면 터치 기반 커서 위치 설정
 * - 커서 위치 업데이트 및 렌더링 트리거
 * - StateFlow 기반 이벤트 발행 (DOCUNOTE-73)
 *
 * Before (콜백 패턴):
 * - onCursorPositionUpdated: () -> Unit 콜백
 * - onRenderRequested: () -> Unit 콜백
 *
 * After (StateFlow 패턴):
 * - emitEvent(CursorEvent.CursorPositionChanged)
 * - EditorActivity에서 events.collect로 수신
 *
 * 분리된 함수:
 * - moveCursorLeft()
 * - moveCursorRight()
 * - moveCursorUp()
 * - moveCursorDown()
 * - setCursorByScreenTouch(screenX, screenY, viewportState)
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property cursorManager 커서 관리자
 * @property positionCalculator 좌표 변환 계산기
 */
class CursorViewModel(
    private val textEditorEngine: TextEditorEngine,
    private val cursorManager: CursorManager,
    val positionCalculator: PositionCalculator // public: RenderingPipelineFactory에서 접근 필요 (Phase 3 Stage 7)
) : BaseViewModel() {
    companion object {
        private const val TAG = "CursorViewModel"
    }

    // Phase 3 Stage 8-3: StateFlow 추가
    private val _cursorState = MutableStateFlow(CursorViewState())
    val cursorState: StateFlow<CursorViewState> = _cursorState.asStateFlow()

    /**
     * 화면 터치로 커서 위치 설정
     *
     * 화면 좌표를 문서 위치로 변환하여 커서를 설정합니다.
     *
     * MVP Phase 1:
     * - PositionCalculator.hitTest()로 문서 위치 찾기
     * - HitTestResult에 따른 fallback 처리
     *
     * Phase 2:
     * - 정확한 Run 내 offset 계산
     *
     * **DOCUNOTE-101 Stage 22**:
     * - isContentCoordinate 파라미터 추가
     * - EditorCanvas에서 screenToContent() 호출 후 이 메서드를 호출할 때 true 전달
     * - hitTest() 내부에서 이중 변환 방지
     *
     * @param screenX 화면 X 좌표 (또는 Content X 좌표, isContentCoordinate에 따라)
     * @param screenY 화면 Y 좌표 (또는 Content Y 좌표, isContentCoordinate에 따라)
     * @param viewportState 현재 viewport 상태
     * @param isContentCoordinate true이면 screenX/screenY가 이미 Content 좌표임 (기본값: false)
     */
    fun setCursorByScreenTouch(
        screenX: Float,
        screenY: Float,
        viewportState: ViewportState,
        isContentCoordinate: Boolean = false
    ) {
        viewModelScope.launch {
            Log.d(TAG, "setCursorByScreenTouch() called at ($screenX, $screenY), isContentCoordinate=$isContentCoordinate")

            val result = positionCalculator.hitTest(screenX, screenY, viewportState, isContentCoordinate)

            when (result) {
                is HitTestResult.Success -> {
                    Log.d(TAG, "Hit test success: paragraph=${result.paragraph}, offset=${result.localOffset}")

                    val position = DocumentPosition(
                        section = result.section,
                        paragraph = result.paragraph,
                        run = result.run,
                        offset = result.localOffset
                    )

                    textEditorEngine.setCursorPosition(position)
                    _cursorState.value = _cursorState.value.copy(cursorPosition = position)

                    // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
                    emitEvent(CursorEvent.CursorPositionChanged(position))

                    Log.d(TAG, "Cursor position updated, triggering render")
                }
                is HitTestResult.OutOfBounds -> {
                    Log.w(TAG, "Hit test failed: clicked outside document bounds at (${result.clickedPoint.x}, ${result.clickedPoint.y})")
                }
                is HitTestResult.NoParagraphFound -> {
                    Log.w(TAG, "Hit test failed: no paragraph found")
                    // Fallback: 첫 Paragraph로 이동
                    result.section?.paragraphs?.firstOrNull()?.let { firstParagraph ->
                        val position = DocumentPosition(
                            section = result.section,
                            paragraph = firstParagraph,
                            run = firstParagraph.runs.firstOrNull() as? Run,
                            offset = 0
                        )
                        textEditorEngine.setCursorPosition(position)
                        _cursorState.value = _cursorState.value.copy(cursorPosition = position)

                        // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
                        emitEvent(CursorEvent.CursorPositionChanged(position))
                    }
                }
                is HitTestResult.NoRunFound -> {
                    Log.w(TAG, "Hit test failed: no run found in paragraph")
                    // Fallback: Paragraph 끝으로 이동
                    val paragraphLength = result.paragraph.runs.sumOf { it.text.length }
                    val position = DocumentPosition(
                        section = result.paragraph.let { p ->
                            textEditorEngine.getDocument().sections.find { it.paragraphs.contains(p) }
                        } ?: textEditorEngine.getDocument().sections.first(),
                        paragraph = result.paragraph,
                        run = result.paragraph.runs.filterIsInstance<Run>().lastOrNull(),
                        offset = paragraphLength
                    )
                    textEditorEngine.setCursorPosition(position)
                    _cursorState.value = _cursorState.value.copy(cursorPosition = position)

                    // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
                    emitEvent(CursorEvent.CursorPositionChanged(position))
                }
            }
        }
    }

    /**
     * 커서를 왼쪽으로 한 문자 이동
     */
    fun moveCursorLeft() {
        viewModelScope.launch {
            Log.d(TAG, "moveCursorLeft() called")
            textEditorEngine.moveCursor(com.starpiece.docunote.domain.editor.model.CursorDirection.LEFT)
            val cursorPos = textEditorEngine.getCursorPosition()
            // CursorPosition을 DocumentPosition으로 변환 (정확한 Run 매핑)
            val docPos = cursorPositionToDocumentPosition(cursorPos)
            _cursorState.value = _cursorState.value.copy(cursorPosition = docPos)

            // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
            emitEvent(CursorEvent.CursorPositionChanged(docPos))

            Log.d(TAG, "Cursor moved left")
        }
    }

    /**
     * 커서를 오른쪽으로 한 문자 이동
     */
    fun moveCursorRight() {
        viewModelScope.launch {
            Log.d(TAG, "moveCursorRight() called")
            textEditorEngine.moveCursor(com.starpiece.docunote.domain.editor.model.CursorDirection.RIGHT)
            val cursorPos = textEditorEngine.getCursorPosition()
            // CursorPosition을 DocumentPosition으로 변환 (정확한 Run 매핑)
            val docPos = cursorPositionToDocumentPosition(cursorPos)
            _cursorState.value = _cursorState.value.copy(cursorPosition = docPos)

            // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
            emitEvent(CursorEvent.CursorPositionChanged(docPos))

            Log.d(TAG, "Cursor moved right")
        }
    }

    /**
     * 커서를 위로 한 줄 이동
     *
     * MVP Phase 1 간단한 구현:
     * - 이전 Paragraph의 맨 앞(offset=0)으로 이동
     * - 한 Paragraph = 한 줄로 간주
     * - 첫 줄이면 이동하지 않음
     *
     * Phase 2: X 좌표 유지하며 정확한 위치로 이동
     */
    fun moveCursorUp() {
        viewModelScope.launch {
            Log.d(TAG, "moveCursorUp() called")

            val currentPos = textEditorEngine.getCursorPosition()
            val document = textEditorEngine.getDocument()

            // 현재 Section에서 현재 Paragraph의 인덱스 찾기
            val currentSection = currentPos.section
            val currentParagraph = currentPos.paragraph
            val currentParaIndex = currentSection.paragraphs.indexOf(currentParagraph)

            if (currentParaIndex < 0) {
                Log.e(TAG, "moveCursorUp: Current paragraph not found in section")
                return@launch
            }

            // 이미 첫 줄이면 이동 안 함
            if (currentParaIndex <= 0) {
                Log.d(TAG, "moveCursorUp: Already at first paragraph")
                return@launch
            }

            // 이전 Paragraph로 이동
            val previousParagraph = currentSection.paragraphs[currentParaIndex - 1]

            // 새 CursorPosition 생성 (이전 Paragraph의 맨 앞)
            val newCursorPos = CursorPosition(
                section = currentSection,
                paragraph = previousParagraph,
                offset = 0
            )

            // CursorPosition을 DocumentPosition으로 변환 (정확한 Run 매핑)
            val newPosition = cursorPositionToDocumentPosition(newCursorPos)

            // 커서 위치 업데이트
            textEditorEngine.setCursorPosition(newPosition)
            _cursorState.value = _cursorState.value.copy(cursorPosition = newPosition)

            // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
            emitEvent(CursorEvent.CursorPositionChanged(newPosition))

            Log.d(TAG, "moveCursorUp: Moved to paragraph index ${currentParaIndex - 1}")
        }
    }

    /**
     * 커서를 아래로 한 줄 이동
     *
     * MVP Phase 1 간단한 구현:
     * - 다음 Paragraph의 맨 앞(offset=0)으로 이동
     * - 한 Paragraph = 한 줄로 간주
     * - 마지막 줄이면 이동하지 않음
     *
     * Phase 2: X 좌표 유지하며 정확한 위치로 이동
     */
    fun moveCursorDown() {
        viewModelScope.launch {
            Log.d(TAG, "moveCursorDown() called")

            val currentPos = textEditorEngine.getCursorPosition()
            val document = textEditorEngine.getDocument()

            // 현재 Section에서 현재 Paragraph의 인덱스 찾기
            val currentSection = currentPos.section
            val currentParagraph = currentPos.paragraph
            val currentParaIndex = currentSection.paragraphs.indexOf(currentParagraph)

            if (currentParaIndex < 0) {
                Log.e(TAG, "moveCursorDown: Current paragraph not found in section")
                return@launch
            }

            // 마지막 줄이면 이동 안 함
            if (currentParaIndex >= currentSection.paragraphs.size - 1) {
                Log.d(TAG, "moveCursorDown: Already at last paragraph")
                return@launch
            }

            // 다음 Paragraph로 이동
            val nextParagraph = currentSection.paragraphs[currentParaIndex + 1]

            // 새 CursorPosition 생성 (다음 Paragraph의 맨 앞)
            val newCursorPos = CursorPosition(
                section = currentSection,
                paragraph = nextParagraph,
                offset = 0
            )

            // CursorPosition을 DocumentPosition으로 변환 (정확한 Run 매핑)
            val newPosition = cursorPositionToDocumentPosition(newCursorPos)

            // 커서 위치 업데이트
            textEditorEngine.setCursorPosition(newPosition)
            _cursorState.value = _cursorState.value.copy(cursorPosition = newPosition)

            // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
            emitEvent(CursorEvent.CursorPositionChanged(newPosition))

            Log.d(TAG, "moveCursorDown: Moved to paragraph index ${currentParaIndex + 1}")
        }
    }

    /**
     * 커서를 문서 끝으로 이동 (DOCUNOTE-88 Stage 4)
     *
     * 문서의 마지막 Section, 마지막 Paragraph, 마지막 Run의 끝으로 커서를 이동합니다.
     */
    fun moveCursorToEnd() {
        viewModelScope.launch {
            Log.d(TAG, "moveCursorToEnd() called")

            val document = textEditorEngine.getDocument()
            val lastSection = document.sections.lastOrNull()
            val lastParagraph = lastSection?.paragraphs?.lastOrNull()

            if (lastSection == null || lastParagraph == null) {
                Log.w(TAG, "moveCursorToEnd: Document is empty")
                return@launch
            }

            // 마지막 Run 찾기 (Run만 카운트, DrawingElement 등은 무시)
            val lastRun = lastParagraph.elements.filterIsInstance<Run>().lastOrNull()

            // 끝 offset 계산 (모든 Run의 텍스트 길이 합산)
            val endOffset = lastParagraph.elements.sumOf { element ->
                when (element) {
                    is Run -> element.text.length
                    else -> 0
                }
            }

            Log.d(TAG, "moveCursorToEnd: endOffset=$endOffset, lastRun=${lastRun?.text}")

            // DocumentPosition 생성 (Run-based offset)
            val position = DocumentPosition(
                section = lastSection,
                paragraph = lastParagraph,
                run = lastRun,
                offset = endOffset
            )

            // TextEditorEngine에 커서 위치 설정 (DocumentPosition 사용)
            textEditorEngine.setCursorPosition(position)

            // StateFlow 업데이트
            _cursorState.value = _cursorState.value.copy(cursorPosition = position)

            // DOCUNOTE-73: 콜백 → StateFlow 이벤트 전환
            emitEvent(CursorEvent.CursorPositionChanged(position))

            Log.d(TAG, "moveCursorToEnd: Cursor moved to document end")
        }
    }

    /**
     * 커서를 문서 시작 위치로 초기화 (DOCUNOTE-92 Stage 3)
     *
     * EditorScreen이 처음 로드될 때 호출됩니다.
     * TextEditorEngine의 현재 커서 위치를 CursorViewState에 동기화합니다.
     */
    fun initializeCursor() {
        viewModelScope.launch {
            Log.d(TAG, "initializeCursor() called")

            val cursorPos = textEditorEngine.getCursorPosition()
            val docPos = cursorPositionToDocumentPosition(cursorPos)

            _cursorState.value = _cursorState.value.copy(cursorPosition = docPos)
            emitEvent(CursorEvent.CursorPositionChanged(docPos))

            Log.d(TAG, "Cursor initialized at: paragraph=${docPos.paragraph}, run=${docPos.run}, offset=${docPos.offset}")
        }
    }

    /**
     * 커서 상태를 TextEditorEngine과 동기화 (DOCUNOTE-92 Stage 4)
     *
     * TextInputViewModel에서 insertText()/deleteText() 후 호출됩니다.
     * TextEditorEngine의 현재 커서 위치를 CursorViewState에 반영합니다.
     */
    fun syncCursorState() {
        viewModelScope.launch {
            Log.d(TAG, "syncCursorState() called")

            val cursorPos = textEditorEngine.getCursorPosition()
            val docPos = cursorPositionToDocumentPosition(cursorPos)

            _cursorState.value = _cursorState.value.copy(cursorPosition = docPos)
            emitEvent(CursorEvent.CursorPositionChanged(docPos))

            Log.d(TAG, "Cursor synced at: paragraph=${docPos.paragraph}, run=${docPos.run}, offset=${docPos.offset}")
        }
    }

    /**
     * CursorPosition을 DocumentPosition으로 변환합니다.
     *
     * offset에 해당하는 정확한 Run을 [Paragraph.mapToRun]으로 매핑합니다.
     * Paragraph 내 여러 Run이 있어도 정확한 Run과 runOffset을 반환합니다.
     *
     * **사용 시나리오**:
     * - 커서 이동 후 DocumentPosition 생성 (moveCursorLeft, moveCursorRight 등)
     * - Run 기반 좌표 계산이 필요할 때
     *
     * **매핑 방식**:
     * ```
     * Paragraph("Hello World")
     *   ├─ Run 1: "Hello " (offset 0-5)
     *   └─ Run 2: "World" (offset 6-10)
     *
     * cursorPos.offset = 8 → Run 2, runOffset = 2 ('r' 위치)
     * ```
     *
     * @param cursorPos TextEditorEngine의 CursorPosition (Paragraph 기반 offset)
     * @return DocumentPosition (Run 정보 포함)
     *
     * @see Paragraph.mapToRun
     */
    private fun cursorPositionToDocumentPosition(cursorPos: CursorPosition): DocumentPosition {
        val (run, runOffset) = cursorPos.paragraph.mapToRun(cursorPos.offset)
        return DocumentPosition(
            section = cursorPos.section,
            paragraph = cursorPos.paragraph,
            run = run,
            offset = runOffset
        )
    }
}
