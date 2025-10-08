package com.starpiece.docunote.presentation.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.TextEditorEngineImpl
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 편집 ViewModel (MVP Phase 1)
 *
 * 책임:
 * - 문서 상태 관리
 * - 커서 위치 상태 관리
 * - 서식 상태 관리
 * - 텍스트 편집 명령 처리
 * - UI 이벤트를 Domain 로직으로 라우팅
 *
 * MVP Phase 1 간소화:
 * - 기본 텍스트 입력/삭제
 * - 커서 이동 (좌/우만)
 * - 간단한 서식 (Bold, Italic, FontSize)
 * - 정렬 변경
 *
 * Phase 2 추가:
 * - 선택 영역 관리
 * - Undo/Redo
 * - 복사/붙여넣기
 * - 손글씨 모드 전환
 *
 * 사용 예시:
 * ```kotlin
 * class EditorActivity : AppCompatActivity() {
 *     private val viewModel: EditorViewModel by viewModels {
 *         EditorViewModelFactory(applicationContext)
 *     }
 *
 *     override fun onCreate(savedInstanceState: Bundle?) {
 *         super.onCreate(savedInstanceState)
 *
 *         // 렌더링 트리거 관찰
 *         lifecycleScope.launch {
 *             viewModel.renderTrigger.collect {
 *                 mainEditorView.invalidate()
 *             }
 *         }
 *     }
 * }
 * ```
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property renderingPipeline 렌더링 파이프라인
 * @property layoutEngine 레이아웃 엔진
 * @property positionCalculator 좌표 변환기
 * @property cursorManager 커서 관리자
 */
class EditorViewModel(
    val textEditorEngine: TextEditorEngine, // public: MainEditorView에서 Document 접근 필요
    val renderingPipeline: RenderingPipeline, // public: MainEditorView에서 접근 필요
    val layoutEngine: LayoutEngine, // public: MainEditorView에서 getDocumentHeight() 접근 필요
    private val positionCalculator: PositionCalculator,
    private val cursorManager: CursorManager
) : ViewModel() {

    // 문서 상태
    private val _document = MutableStateFlow(textEditorEngine.getCursorPosition().section.parentDocument ?: Document())
    val document: StateFlow<Document> = _document.asStateFlow()

    // 커서 위치 상태 (내부용 - CursorPosition)
    private val _cursorPosition = MutableStateFlow<CursorPosition?>(null)

    // 렌더링용 커서 위치 (DocumentPosition)
    val cursorPosition: StateFlow<DocumentPosition?> = MutableStateFlow<DocumentPosition?>(null)
    private val _cursorPositionForRendering = cursorPosition as MutableStateFlow<DocumentPosition?>

    // 현재 서식 상태 (다음 입력에 적용)
    private val _currentFormat = MutableStateFlow(SimpleTextFormat())
    val currentFormat: StateFlow<SimpleTextFormat> = _currentFormat.asStateFlow()

    // 현재 정렬 상태
    private val _currentAlignment = MutableStateFlow(TextAlignment.LEFT)
    val currentAlignment: StateFlow<TextAlignment> = _currentAlignment.asStateFlow()

    // 렌더링 트리거 (UI에 화면 다시 그리기 신호)
    private val _renderTrigger = MutableSharedFlow<Unit>()
    val renderTrigger: SharedFlow<Unit> = _renderTrigger.asSharedFlow()

    init {
        // 커서 깜빡임 시작
        cursorManager.showCursor()

        // 커서 깜빡임 시 렌더링 트리거
        cursorManager.setRenderCallback {
            viewModelScope.launch {
                _renderTrigger.emit(Unit)
            }
        }

        // 초기 커서 위치 설정
        updateCursorPosition()
    }

    /**
     * 새 문서 생성 (MVP Phase 1)
     *
     * 빈 문서를 생성하고 초기화합니다.
     */
    fun createNewDocument() {
        // MVP: TextEditorEngine에서 이미 빈 문서 생성됨
        updateCursorPosition()
        viewModelScope.launch {
            _document.value = textEditorEngine.getCursorPosition().section.parentDocument ?: Document()
            triggerRender()
        }
    }

    /**
     * 텍스트 입력
     *
     * @param text 삽입할 텍스트
     */
    fun insertText(text: String) {
        viewModelScope.launch {
            Log.d("EditorViewModel", "insertText() called with: '$text'")

            textEditorEngine.insertText(text)
            updateCursorPosition()

            val doc = textEditorEngine.getDocument()
            val totalText = doc.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }
            val paragraphCount = doc.sections.sumOf { it.paragraphs.size }

            Log.d("EditorViewModel", "After insertText: Paragraphs=$paragraphCount, TotalText='$totalText'")

            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            triggerRender()
        }
    }

    /**
     * 텍스트 삭제
     *
     * @param direction 삭제 방향 (기본값: BACKWARD)
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD) {
        viewModelScope.launch {
            textEditorEngine.deleteText(direction)
            updateCursorPosition()
            // StateFlow 업데이트는 참조 동일성 문제로 제거
            // _document.value = textEditorEngine.getDocument()
            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            triggerRender()
        }
    }

    /**
     * 화면 터치로 커서 위치 설정
     *
     * Phase 2: 터치 커서 이동 기능 - 화면 좌표를 DocumentPosition으로 변환하여 커서 이동
     *
     * @param screenX 화면 X 좌표 (픽셀)
     * @param screenY 화면 Y 좌표 (픽셀)
     */
    fun setCursorByScreenTouch(screenX: Float, screenY: Float) {
        viewModelScope.launch {
            Log.d("EditorViewModel", "setCursorByScreenTouch() called at ($screenX, $screenY)")

            val position = positionCalculator.hitTest(screenX, screenY)
            Log.d("EditorViewModel", "Hit test result: section=${position.section}, paragraph=${position.paragraph}, offset=${position.offset}")

            textEditorEngine.setCursorPosition(position)
            updateCursorPosition()

            Log.d("EditorViewModel", "Cursor position updated, triggering render")
            triggerRender()
        }
    }

    /**
     * 커서를 왼쪽으로 한 문자 이동
     */
    fun moveCursorLeft() {
        viewModelScope.launch {
            Log.d("EditorViewModel", "moveCursorLeft() called")
            textEditorEngine.moveCursor(com.starpiece.docunote.domain.editor.model.CursorDirection.LEFT)
            updateCursorPosition()
            Log.d("EditorViewModel", "Cursor moved left: ${_cursorPosition.value}")
            triggerRender()
        }
    }

    /**
     * 커서를 오른쪽으로 한 문자 이동
     */
    fun moveCursorRight() {
        viewModelScope.launch {
            Log.d("EditorViewModel", "moveCursorRight() called")
            textEditorEngine.moveCursor(com.starpiece.docunote.domain.editor.model.CursorDirection.RIGHT)
            updateCursorPosition()
            Log.d("EditorViewModel", "Cursor moved right: ${_cursorPosition.value}")
            triggerRender()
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
            Log.d("EditorViewModel", "moveCursorUp() called")

            val currentPos = textEditorEngine.getCursorPosition()
            val document = textEditorEngine.getDocument()

            // 현재 Section에서 현재 Paragraph의 인덱스 찾기
            val currentSection = currentPos.section
            val currentParagraph = currentPos.paragraph
            val currentParaIndex = currentSection.paragraphs.indexOf(currentParagraph)

            if (currentParaIndex < 0) {
                Log.e("EditorViewModel", "moveCursorUp: Current paragraph not found in section")
                return@launch
            }

            // 이미 첫 줄이면 이동 안 함
            if (currentParaIndex <= 0) {
                Log.d("EditorViewModel", "moveCursorUp: Already at first paragraph")
                return@launch
            }

            // 이전 Paragraph로 이동
            val previousParagraph = currentSection.paragraphs[currentParaIndex - 1]
            val firstRun = previousParagraph.runs.firstOrNull()

            // 새 위치 생성 (이전 Paragraph의 맨 앞)
            val newPosition = DocumentPosition(
                section = currentSection,
                paragraph = previousParagraph,
                run = firstRun,
                offset = 0
            )

            // 커서 위치 업데이트
            textEditorEngine.setCursorPosition(newPosition)
            updateCursorPosition()

            Log.d("EditorViewModel", "moveCursorUp: Moved to paragraph index ${currentParaIndex - 1}")
            triggerRender()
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
            Log.d("EditorViewModel", "moveCursorDown() called")

            val currentPos = textEditorEngine.getCursorPosition()
            val document = textEditorEngine.getDocument()

            // 현재 Section에서 현재 Paragraph의 인덱스 찾기
            val currentSection = currentPos.section
            val currentParagraph = currentPos.paragraph
            val currentParaIndex = currentSection.paragraphs.indexOf(currentParagraph)

            if (currentParaIndex < 0) {
                Log.e("EditorViewModel", "moveCursorDown: Current paragraph not found in section")
                return@launch
            }

            // 마지막 줄이면 이동 안 함
            if (currentParaIndex >= currentSection.paragraphs.size - 1) {
                Log.d("EditorViewModel", "moveCursorDown: Already at last paragraph")
                return@launch
            }

            // 다음 Paragraph로 이동
            val nextParagraph = currentSection.paragraphs[currentParaIndex + 1]
            val firstRun = nextParagraph.runs.firstOrNull()

            // 새 위치 생성 (다음 Paragraph의 맨 앞)
            val newPosition = DocumentPosition(
                section = currentSection,
                paragraph = nextParagraph,
                run = firstRun,
                offset = 0
            )

            // 커서 위치 업데이트
            textEditorEngine.setCursorPosition(newPosition)
            updateCursorPosition()

            Log.d("EditorViewModel", "moveCursorDown: Moved to paragraph index ${currentParaIndex + 1}")
            triggerRender()
        }
    }

    /**
     * 서식 적용
     *
     * MVP Phase 1: 다음 입력에만 적용
     * Phase 2: 선택 영역에 적용
     *
     * @param format 적용할 서식
     */
    fun applyFormat(format: SimpleTextFormat) {
        viewModelScope.launch {
            textEditorEngine.applyFormat(format)
            _currentFormat.value = format
        }
    }

    /**
     * Bold 토글
     */
    fun toggleBold() {
        val newFormat = _currentFormat.value.copy(isBold = !_currentFormat.value.isBold)
        applyFormat(newFormat)
    }

    /**
     * Italic 토글
     */
    fun toggleItalic() {
        val newFormat = _currentFormat.value.copy(isItalic = !_currentFormat.value.isItalic)
        applyFormat(newFormat)
    }

    /**
     * 폰트 크기 설정
     *
     * @param fontSize 폰트 크기
     */
    fun setFontSize(fontSize: FontSize) {
        val newFormat = _currentFormat.value.copy(fontSize = fontSize)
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
            _currentAlignment.value = alignment
            // StateFlow 업데이트는 참조 동일성 문제로 제거
            // _document.value = textEditorEngine.getDocument()
            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            triggerRender()
        }
    }

    /**
     * 새 단락 생성 (Enter 키 처리)
     */
    fun createNewParagraph() {
        viewModelScope.launch {
            Log.d("EditorViewModel", "createNewParagraph() called")

            textEditorEngine.createNewParagraph()
            updateCursorPosition()

            val doc = textEditorEngine.getDocument()
            val paragraphCount = doc.sections.sumOf { it.paragraphs.size }
            Log.d("EditorViewModel", "After createNewParagraph: Paragraphs=$paragraphCount")

            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            triggerRender()
        }
    }

    /**
     * Paragraph bounds 조회
     *
     * LayoutEngine에서 Paragraph의 경계를 조회합니다.
     *
     * MVP Phase 1: 간단한 누적 레이아웃
     * Phase 2: LayoutEngine 완전 통합
     *
     * @param paragraph 조회할 Paragraph
     * @return Paragraph 경계 (EMU 좌표)
     */
    fun getParagraphBounds(paragraph: Paragraph): RectEMU {
        return layoutEngine.getParagraphBounds(paragraph)
    }

    /**
     * 현재 커서 위치 업데이트
     */
    private fun updateCursorPosition() {
        val position = textEditorEngine.getCursorPosition()
        _cursorPosition.value = position
        cursorManager.updatePosition(position)

        // CursorPosition을 DocumentPosition으로 변환
        _cursorPositionForRendering.value = DocumentPosition(
            section = position.section,
            paragraph = position.paragraph,
            run = position.run,
            offset = position.offset
        )
    }

    /**
     * 렌더링 트리거
     *
     * UI에 화면을 다시 그리도록 신호를 보냅니다.
     */
    private suspend fun triggerRender() {
        _renderTrigger.emit(Unit)
    }

    /**
     * ViewModel 정리
     */
    override fun onCleared() {
        super.onCleared()
        cursorManager.release()
        renderingPipeline.cleanup()
    }
}

/**
 * EditorViewModel Factory
 *
 * ViewModel 생성을 위한 Factory 클래스입니다.
 *
 * MVP Phase 1: 기본 의존성 주입 없이 직접 생성
 * Phase 2: Hilt/Koin 등 DI 프레임워크 사용
 *
 * @property context Application Context
 */
class EditorViewModelFactory(
    private val context: Context
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(EditorViewModel::class.java)) {
            // MVP Phase 1: 의존성 직접 생성
            // Phase 2: DI 컨테이너에서 주입

            // 빈 문서 생성
            val document = Document.createEmpty()

            // PositionCalculator 생성
            val screenDensity = context.resources.displayMetrics.density
            val positionCalculator = PositionCalculatorImpl(document, screenDensity)

            // LayoutEngine 생성
            val layoutEngine = LayoutEngineImpl()

            // 초기 레이아웃 계산
            layoutEngine.calculateLayout(document)

            // CursorManager 생성
            val cursorManager = CursorManager()

            // TextEditorEngine 생성
            val textEditorEngine = TextEditorEngineImpl(
                document = document,
                positionCalculator = positionCalculator,
                layoutEngine = layoutEngine
            )

            // RenderingPipeline 생성
            val renderingPipeline = RenderingPipeline(positionCalculator)

            return EditorViewModel(
                textEditorEngine = textEditorEngine,
                renderingPipeline = renderingPipeline,
                layoutEngine = layoutEngine,
                positionCalculator = positionCalculator,
                cursorManager = cursorManager
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
