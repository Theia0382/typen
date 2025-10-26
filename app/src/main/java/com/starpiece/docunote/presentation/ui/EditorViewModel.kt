package com.starpiece.docunote.presentation.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.SelectionManagerImpl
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
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.HitTestResult
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngineImpl
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.ui.state.EditorViewState
import com.starpiece.docunote.presentation.ui.input.InputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import com.starpiece.docunote.data.serializer.JsonDocumentSerializer
import com.starpiece.docunote.ui.selection.contains

/**
 * 단어의 시작과 끝 위치를 나타냅니다 (DOCUNOTE-33 Phase 1)
 *
 * [start, end) 구간을 나타내며, end는 exclusive입니다.
 *
 * @property start 단어 시작 offset (inclusive)
 * @property end 단어 끝 offset (exclusive)
 */
data class WordBounds(
    val start: Int,
    val end: Int
) {
    /**
     * 빈 선택인지 확인합니다.
     */
    fun isEmpty(): Boolean = start == end

    /**
     * 선택 영역의 길이를 반환합니다.
     */
    fun length(): Int = end - start
}

/**
 * Clipboard 이벤트 (DOCUNOTE-33 Phase 1)
 *
 * ClipboardManager와의 통합을 위한 이벤트 타입입니다.
 * ViewModel → Activity 단방향 이벤트 전달에 사용됩니다.
 *
 * 책임:
 * - Copy: 선택된 텍스트를 Clipboard에 복사 요청
 * - Paste: Clipboard의 텍스트를 붙여넣기 요청
 * - Delete: 선택된 텍스트를 삭제 요청
 *
 * Event-Driven Architecture:
 * - ViewModel에서 ClipboardEvent 발행 (SharedFlow)
 * - Activity에서 collect하여 ClipboardManager 연동
 * - ViewModel은 Android 의존성 최소화 (테스트 용이성)
 *
 * 사용 예시:
 * ```kotlin
 * // Activity
 * lifecycleScope.launch {
 *     viewModel.clipboardEvent.collect { event ->
 *         when (event) {
 *             is ClipboardEvent.Copy -> handleCopy()
 *             is ClipboardEvent.Paste -> handlePaste()
 *             is ClipboardEvent.Delete -> handleDelete()
 *         }
 *     }
 * }
 * ```
 */
sealed class ClipboardEvent {
    /**
     * 복사 요청
     *
     * Activity에서 이 이벤트를 받으면 ClipboardManager.setPrimaryClip()을 호출합니다.
     */
    object Copy : ClipboardEvent()

    /**
     * 붙여넣기 요청
     *
     * Activity에서 이 이벤트를 받으면 ClipboardManager.getPrimaryClip()을 호출하고
     * viewModel.pasteAtSelection()에 텍스트를 전달합니다.
     */
    object Paste : ClipboardEvent()

    /**
     * 삭제 요청
     *
     * Activity에서 이 이벤트를 받으면 viewModel.deleteSelection()을 호출합니다.
     * (이미 ViewModel에서 처리하므로 실제로는 Toast만 표시)
     */
    object Delete : ClipboardEvent()
}

/**
 * 편집 ViewModel (MVP Phase 1)
 *
 * 책임:
 * - 문서 상태 관리
 * - 커서 위치 상태 관리
 * - 서식 상태 관리
 * - 텍스트 편집 명령 처리
 * - UI 이벤트를 Domain 로직으로 라우팅
 * - InputHandlerManager 소유 및 관리 (Phase 2 개선)
 *
 * MVP Phase 1 간소화:
 * - 기본 텍스트 입력/삭제
 * - 커서 이동 (좌/우만)
 * - 간단한 서식 (Bold, Italic, FontSize)
 * - 정렬 변경
 *
 * Phase 2 추가 (현재):
 * - 선택 영역 관리
 * - Undo/Redo
 * - 복사/붙여넣기
 * - 손글씨 모드 전환 및 StrokeEngine 관리
 * - InputHandlerManager를 ViewModel에서 소유 (MVVM 패턴 완성)
 *
 * Phase 2 재설계:
 * - InputHandlerManager를 ViewModel이 소유
 * - setInputMode()에서 switchMode() 직접 호출
 * - Activity는 순수 렌더링만 수행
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
 * @property documentRepository 문서 저장소
 * @property strokeEngine 손글씨 엔진 (Phase 2+)
 * @property inputHandlerManager 입력 핸들러 관리자 (Phase 2 개선)
 */
class EditorViewModel(
    val textEditorEngine: TextEditorEngine, // public: MainEditorView에서 Document 접근 필요
    val renderingPipeline: RenderingPipeline, // public: MainEditorView에서 접근 필요
    val layoutEngine: LayoutEngine, // public: MainEditorView에서 getDocumentHeight() 접근 필요
    val positionCalculator: PositionCalculator, // public: MainEditorView에서 hitTest() 호출에 ViewportState 전달 (Phase 3)
    private val cursorManager: CursorManager,
    private val documentRepository: com.starpiece.docunote.domain.document.repository.DocumentRepository, // 문서 저장소
    val strokeEngine: StrokeEngine, // public: HandwritingInputHandler에서 접근 필요 (Phase 2+)
    inputHandlerManager: com.starpiece.docunote.presentation.ui.input.InputHandlerManager? = null, // Phase 2: 지연 초기화
    private val selectionManager: SelectionManager, // DOCUNOTE-33: 선택 영역 관리자
    private val contextMenuManager: com.starpiece.docunote.ui.contextmenu.ContextMenuManager // DOCUNOTE-33 Phase 4: Context Menu 관리자
) : ViewModel() {

    // InputHandlerManager (지연 초기화 - 순환 참조 방지)
    private var _inputHandlerManager: com.starpiece.docunote.presentation.ui.input.InputHandlerManager? = inputHandlerManager
    private val inputHandlerManager: com.starpiece.docunote.presentation.ui.input.InputHandlerManager
        get() = _inputHandlerManager ?: error("InputHandlerManager not initialized. Call setInputHandlerManager() first.")

    // 문서 상태
    private val _document = MutableStateFlow(textEditorEngine.getCursorPosition().section.parentDocument ?: Document())
    val document: StateFlow<Document> = _document.asStateFlow()

    // 커서 위치 상태 (내부용 - CursorPosition)
    private val _cursorPosition = MutableStateFlow<CursorPosition?>(null)

    // DOCUNOTE-33: 선택 영역 상태 (기존 호환성)
    private val _selectionState = MutableStateFlow<com.starpiece.docunote.domain.editor.model.Selection?>(null)
    val selectionState: StateFlow<com.starpiece.docunote.domain.editor.model.Selection?> = _selectionState.asStateFlow()

    // DOCUNOTE-58 Phase 2: State Machine 통합
    // SelectionManagerImpl의 selectionState를 노출
    val selectionStateFlow: StateFlow<com.starpiece.docunote.ui.selection.SelectionState>
        get() = (selectionManager as? SelectionManagerImpl)?.selectionState
            ?: MutableStateFlow(com.starpiece.docunote.ui.selection.SelectionState.None).asStateFlow()

    // DOCUNOTE-33 Phase 1: Clipboard 이벤트
    private val _clipboardEvent = MutableSharedFlow<ClipboardEvent>()
    val clipboardEvent: SharedFlow<ClipboardEvent> = _clipboardEvent.asSharedFlow()

    // 통합 ViewState (개별 StateFlow → 단일 ViewState)
    private val _viewState = MutableStateFlow(
        EditorViewState(
            renderVersion = 0,
            currentFormat = SimpleTextFormat(),
            currentAlignment = TextAlignment.LEFT,
            cursorPosition = null,
            inputMode = InputMode.TextInput,
            composingText = ""
        )
    )
    val viewState: StateFlow<EditorViewState> = _viewState.asStateFlow()

    /**
     * ViewState 업데이트 헬퍼 메서드
     *
     * StateFlow.update {}를 사용하여 불필요한 상태 복사 방지
     */
    private fun updateViewState(block: EditorViewState.() -> EditorViewState) {
        _viewState.update(block)
    }

    init {
        // 커서 깜빡임 시작
        cursorManager.showCursor()

        // 커서 깜빡임 시 렌더링 트리거 (ViewState 업데이트)
        cursorManager.setRenderCallback {
            viewModelScope.launch {
                updateViewState {
                    copy(renderVersion = renderVersion + 1)
                }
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
            updateViewState {
                copy(renderVersion = renderVersion + 1)
            }
        }
    }

    /**
     * 문서 저장
     *
     * 현재 편집 중인 문서를 지정된 경로에 저장합니다.
     *
     * MVP Phase 1:
     * - JSON 형식으로 저장
     * - 동기식 저장 (UI 차단)
     *
     * Phase 2:
     * - 비동기 저장 (Progress Dialog)
     * - 자동 저장 (Auto-save)
     * - .docx 형식 지원
     *
     * @param path 저장할 파일 경로 (절대 경로)
     * @throws com.starpiece.docunote.domain.exception.InvalidDocumentException 문서 검증 실패
     * @throws com.starpiece.docunote.domain.exception.SerializationException 직렬화 실패
     * @throws com.starpiece.docunote.domain.exception.IOException 파일 쓰기 실패
     */
    suspend fun saveDocument(path: String) {
        val document = textEditorEngine.getDocument()
        documentRepository.saveDocument(document, path)
        Log.d("EditorViewModel", "Document saved to: $path")
    }

    /**
     * 문서 불러오기
     *
     * 지정된 경로의 파일에서 문서를 로드하고 편집기에 표시합니다.
     *
     * MVP Phase 1:
     * - JSON 형식에서 로드
     * - 커서를 문서 시작으로 이동
     * - 레이아웃 재계산
     *
     * Phase 2:
     * - 이전 커서 위치 복원
     * - 최근 문서 목록 업데이트
     * - .docx 형식 지원
     *
     * @param path 불러올 파일 경로 (절대 경로)
     * @throws com.starpiece.docunote.domain.exception.FileNotFoundException 파일이 존재하지 않는 경우
     * @throws com.starpiece.docunote.domain.exception.InvalidDocumentException 문서 검증 실패
     * @throws com.starpiece.docunote.domain.exception.DeserializationException 역직렬화 실패
     * @throws com.starpiece.docunote.domain.exception.IOException 파일 읽기 실패
     */
    suspend fun loadDocument(path: String) {
        val document = documentRepository.loadDocument(path)
        (textEditorEngine as? TextEditorEngineImpl)?.setDocument(document)
        updateCursorPosition()
        layoutEngine.calculateLayout(document)
        _document.value = document
        updateViewState {
            copy(renderVersion = renderVersion + 1)
        }
        Log.d("EditorViewModel", "Document loaded from: $path")
    }

    /**
     * URI를 통해 문서 저장 (SAF 지원)
     *
     * Storage Access Framework를 통해 사용자가 선택한 위치에 문서를 저장합니다.
     * URI를 ContentResolver를 통해 OutputStream으로 변환하여 저장합니다.
     *
     * @param uri 저장 위치 URI (SAF CREATE_DOCUMENT 결과)
     * @param context Context (ContentResolver 접근용)
     * @return Result<Unit> 성공/실패 결과
     *
     * 사용 예시:
     * ```kotlin
     * viewModelScope.launch {
     *     val result = viewModel.saveDocumentToUri(uri, context)
     *     result.fold(
     *         onSuccess = { showToast("저장 완료") },
     *         onFailure = { e -> showToast("저장 실패: ${e.message}") }
     *     )
     * }
     * ```
     */
    suspend fun saveDocumentToUri(uri: Uri, context: Context): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val document = textEditorEngine.getDocument()

                // 문서 검증
                if (!document.validate()) {
                    throw IllegalStateException("Cannot save invalid document")
                }

                // ContentResolver를 통해 URI에 쓰기
                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    // JsonDocumentSerializer를 사용하여 직렬화
                    val serializer = JsonDocumentSerializer()
                    val data = serializer.serialize(document)
                    outputStream.write(data)
                    outputStream.flush()
                } ?: throw IOException("Failed to open output stream for URI: $uri")

                Log.d(TAG, "Document saved to URI: $uri")
                Result.success(Unit)

            } catch (e: IllegalStateException) {
                Log.e(TAG, "Invalid document: ${e.message}", e)
                Result.failure(e)
            } catch (e: IOException) {
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: SecurityException) {
                Log.e(TAG, "Security error: ${e.message}", e)
                Result.failure(e)
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error: ${e.message}", e)
                Result.failure(IOException("Failed to save document", e))
            }
        }
    }

    /**
     * URI를 통해 문서 불러오기 (SAF 지원)
     *
     * Storage Access Framework를 통해 사용자가 선택한 파일을 불러옵니다.
     * URI를 ContentResolver를 통해 InputStream으로 변환하여 읽습니다.
     *
     * @param uri 불러올 파일 URI (SAF OPEN_DOCUMENT 결과)
     * @param context Context (ContentResolver 접근용)
     * @return Result<Document> 불러온 Document 또는 에러
     *
     * 사용 예시:
     * ```kotlin
     * viewModelScope.launch {
     *     val result = viewModel.loadDocumentFromUri(uri, context)
     *     result.fold(
     *         onSuccess = { doc ->
     *             showToast("불러오기 완료")
     *             // 문서는 이미 ViewModel에 설정됨
     *         },
     *         onFailure = { e -> showToast("불러오기 실패: ${e.message}") }
     *     )
     * }
     * ```
     */
    suspend fun loadDocumentFromUri(uri: Uri, context: Context): Result<Document> {
        return withContext(Dispatchers.IO) {
            try {
                // ContentResolver를 통해 URI에서 읽기
                val data = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    inputStream.readBytes()
                } ?: throw IOException("Failed to open input stream for URI: $uri")

                // JsonDocumentSerializer를 사용하여 역직렬화
                val serializer = JsonDocumentSerializer()
                val document = serializer.deserialize(data)

                // 문서 검증
                if (!document.validate()) {
                    throw IllegalStateException("Loaded document is invalid")
                }

                // Document를 TextEditorEngine에 설정
                (textEditorEngine as? TextEditorEngineImpl)?.setDocument(document)

                // 커서 위치 초기화 (문서 시작으로)
                updateCursorPosition()

                // 레이아웃 재계산
                layoutEngine.calculateLayout(document)

                // ViewState 업데이트 (렌더링 트리거)
                _document.value = document
                updateViewState {
                    copy(renderVersion = renderVersion + 1)
                }

                Log.d(TAG, "Document loaded from URI: $uri")
                Result.success(document)

            } catch (e: java.io.FileNotFoundException) {
                Log.e(TAG, "File not found: ${e.message}", e)
                Result.failure(e)
            } catch (e: IllegalStateException) {
                Log.e(TAG, "Invalid document: ${e.message}", e)
                Result.failure(e)
            } catch (e: IOException) {
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: SecurityException) {
                Log.e(TAG, "Security error: ${e.message}", e)
                Result.failure(e)
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error: ${e.message}", e)
                Result.failure(IOException("Failed to load document", e))
            }
        }
    }

    companion object {
        private const val TAG = "EditorViewModel"
    }

    /**
     * InputHandlerManager 설정 (지연 초기화)
     *
     * Factory에서 ViewModel 생성 후 InputHandlerManager를 설정합니다.
     * 순환 참조를 방지하기 위해 지연 초기화 패턴을 사용합니다.
     *
     * @param manager InputHandlerManager 인스턴스
     */
    fun setInputHandlerManager(manager: com.starpiece.docunote.presentation.ui.input.InputHandlerManager) {
        _inputHandlerManager = manager
    }

    /**
     * InputHandlerManager 초기화
     *
     * EditorViewModel 생성 직후 호출됩니다.
     * EditorActivity에서 ViewModel 생성 후 즉시 호출해야 합니다.
     *
     * 이유:
     * - InputHandlerManager는 ViewModel이 소유하지만,
     * - setup()은 positionCalculator가 필요하므로 생성자에서 호출 불가
     * - Factory에서 ViewModel 생성 → Activity에서 initInputHandlers() 호출
     */
    fun initInputHandlers() {
        inputHandlerManager.setup(positionCalculator)
    }

    /**
     * 텍스트 입력
     *
     * Phase 1.5 개선:
     * - 줄바꿈 문자('\n') 감지 시 createNewParagraph() 호출
     * - 멀티라인 EditText에서 Enter 키가 '\n'으로 입력되는 경우 처리
     *
     * @param text 삽입할 텍스트
     */
    fun insertText(text: String) {
        viewModelScope.launch {
            Log.d("EditorViewModel", "insertText() called with: '$text'")

            // 줄바꿈 문자 감지 (멀티라인 EditText에서 Enter 키 입력)
            if (text == "\n") {
                Log.d("EditorViewModel", "Newline detected, calling createNewParagraph()")
                createNewParagraph()
                return@launch
            }

            // 일반 텍스트 입력
            textEditorEngine.insertText(text)
            updateCursorPosition()

            val doc = textEditorEngine.getDocument()
            val totalText = doc.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }
            val paragraphCount = doc.sections.sumOf { it.paragraphs.size }

            Log.d("EditorViewModel", "After insertText: Paragraphs=$paragraphCount, TotalText='$totalText'")

            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            updateViewState {
                copy(
                    renderVersion = renderVersion + 1,
                    documentModified = true
                )
            }
        }
    }

    /**
     * 텍스트 삭제 (Backspace)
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
            updateViewState {
                copy(
                    renderVersion = renderVersion + 1,
                    documentModified = true
                )
            }
        }
    }

    /**
     * 커서 뒤 텍스트 삭제 (Delete 키)
     *
     * DeleteDirection.FORWARD를 사용하여 커서 뒤의 문자를 삭제합니다.
     */
    fun deleteForward() {
        viewModelScope.launch {
            Log.d("EditorViewModel", "deleteForward() called")
            textEditorEngine.deleteText(DeleteDirection.FORWARD)
            updateCursorPosition()
            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            updateViewState {
                copy(
                    renderVersion = renderVersion + 1,
                    documentModified = true
                )
            }
        }
    }

    /**
     * 화면 터치로 커서 위치 설정
     *
     * Phase 3: Stateless hitTest() 사용 - ViewportState를 파라미터로 전달받음
     *
     * @param screenX 화면 X 좌표 (픽셀)
     * @param screenY 화면 Y 좌표 (픽셀)
     * @param viewportState 현재 viewport 상태
     */
    fun setCursorByScreenTouch(screenX: Float, screenY: Float, viewportState: ViewportState) {
        viewModelScope.launch {
            Log.d("EditorViewModel", "setCursorByScreenTouch() called at ($screenX, $screenY)")

            val result = positionCalculator.hitTest(screenX, screenY, viewportState)

            when (result) {
                is HitTestResult.Success -> {
                    Log.d("EditorViewModel", "Hit test success: paragraph=${result.paragraph}, offset=${result.localOffset}")

                    val position = DocumentPosition(
                        section = result.section,
                        paragraph = result.paragraph,
                        run = result.run,
                        offset = result.localOffset
                    )

                    textEditorEngine.setCursorPosition(position)
                    updateCursorPosition()

                    Log.d("EditorViewModel", "Cursor position updated, triggering render")
                    updateViewState {
                        copy(renderVersion = renderVersion + 1)
                    }
                }
                is HitTestResult.OutOfBounds -> {
                    Log.w("EditorViewModel", "Hit test failed: clicked outside document bounds at (${result.clickedPoint.x}, ${result.clickedPoint.y})")
                }
                is HitTestResult.NoParagraphFound -> {
                    Log.w("EditorViewModel", "Hit test failed: no paragraph found")
                    // Fallback: 첫 Paragraph로 이동
                    result.section?.paragraphs?.firstOrNull()?.let { firstParagraph ->
                        val position = DocumentPosition(
                            section = result.section,
                            paragraph = firstParagraph,
                            run = firstParagraph.runs.firstOrNull() as? Run,
                            offset = 0
                        )
                        textEditorEngine.setCursorPosition(position)
                        updateCursorPosition()
                        updateViewState { copy(renderVersion = renderVersion + 1) }
                    }
                }
                is HitTestResult.NoRunFound -> {
                    Log.w("EditorViewModel", "Hit test failed: no run found in paragraph")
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
                    updateCursorPosition()
                    updateViewState { copy(renderVersion = renderVersion + 1) }
                }
            }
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
            updateViewState {
                copy(renderVersion = renderVersion + 1)
            }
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
            updateViewState {
                copy(renderVersion = renderVersion + 1)
            }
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
            updateViewState {
                copy(renderVersion = renderVersion + 1)
            }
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
            updateViewState {
                copy(renderVersion = renderVersion + 1)
            }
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
            updateViewState {
                copy(
                    currentFormat = format,
                    renderVersion = renderVersion + 1
                )
            }
        }
    }

    /**
     * Bold 토글
     */
    fun toggleBold() {
        val currentFormat = _viewState.value.currentFormat
        val newFormat = currentFormat.copy(isBold = !currentFormat.isBold)
        applyFormat(newFormat)
    }

    /**
     * Italic 토글
     */
    fun toggleItalic() {
        val currentFormat = _viewState.value.currentFormat
        val newFormat = currentFormat.copy(isItalic = !currentFormat.isItalic)
        applyFormat(newFormat)
    }

    /**
     * Underline 토글
     */
    fun toggleUnderline() {
        val currentFormat = _viewState.value.currentFormat
        val newFormat = currentFormat.copy(isUnderline = !currentFormat.isUnderline)
        applyFormat(newFormat)
    }

    /**
     * 폰트 크기 설정
     *
     * @param fontSize 폰트 크기
     */
    fun setFontSize(fontSize: FontSize) {
        val currentFormat = _viewState.value.currentFormat
        val newFormat = currentFormat.copy(fontSize = fontSize)
        applyFormat(newFormat)
    }

    /**
     * 폰트 패밀리 설정
     *
     * @param fontFamily 폰트 패밀리
     */
    fun setFontFamily(fontFamily: FontFamily) {
        val currentFormat = _viewState.value.currentFormat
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
            // StateFlow 업데이트는 참조 동일성 문제로 제거
            // _document.value = textEditorEngine.getDocument()
            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            updateViewState {
                copy(
                    currentAlignment = alignment,
                    renderVersion = renderVersion + 1,
                    documentModified = true
                )
            }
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
            updateViewState {
                copy(
                    renderVersion = renderVersion + 1,
                    documentModified = true
                )
            }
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
     * Paragraph의 Baseline Y 좌표 조회
     *
     * 방안 B 구현 (보고서 섹션 5.2):
     * - RenderingPipeline의 baseline 캐시에서 값 조회
     * - MainEditorView의 getCursorScreenPosition()에서 사용
     * - Composing text 위치 계산 정확도 향상
     *
     * @param paragraph 조회할 Paragraph
     * @return Baseline Y 좌표 (픽셀), 캐시에 없으면 null
     *
     * 주의:
     * - 반드시 문서 렌더링 후에 호출
     * - null 반환 시 fallback 로직 필요
     */
    fun getBaselineY(paragraph: Paragraph): Float? {
        return renderingPipeline.getBaselineY(paragraph)
    }

    /**
     * Paragraph의 Baseline Y 좌표 계산 (fallback용)
     *
     * 방안 C 구현:
     * - RenderingPipeline의 baseline 계산 로직을 사용하여
     *   캐시에 없을 때 baseline을 계산합니다.
     * - MainEditorView의 getCursorScreenPosition()에서 사용됩니다.
     *
     * @param paragraph 조회할 Paragraph
     * @return Baseline Y 좌표 (픽셀)
     *
     * 사용 시나리오:
     * 1. 빈 Paragraph에서 첫 입력 시 (renderParagraph 미호출)
     * 2. 캐시 무효화 후 입력 시
     * 3. 레이아웃 변경 직후 입력 시
     *
     * 주의:
     * - RenderingPipeline.calculateBaselineY()와 동일한 로직 사용
     * - 로직 중복 없음 (Single Source of Truth 유지)
     */
    fun calculateBaselineY(paragraph: Paragraph): Float {
        val bounds = getParagraphBounds(paragraph)
        return renderingPipeline.calculateBaselineY(paragraph, bounds)
    }

    /**
     * 현재 커서 위치 업데이트
     */
    private fun updateCursorPosition() {
        val position = textEditorEngine.getCursorPosition()
        _cursorPosition.value = position
        cursorManager.updatePosition(position)

        // Phase 1.5: CursorPosition (Paragraph 기반) → DocumentPosition (Run 기반) 변환
        val (run, runOffset) = position.paragraph.mapToRun(position.offset)
        val documentPosition = DocumentPosition(
            section = position.section,
            paragraph = position.paragraph,
            run = run,
            offset = runOffset
        )

        updateViewState {
            copy(cursorPosition = documentPosition)
        }
    }

    /**
     * Composing 텍스트 설정 (한글 조합 중인 텍스트)
     *
     * IME에서 한글 조합 중일 때 호출됩니다.
     * 예: "ㄱ" → "가" → "갑" 조합 과정을 실시간으로 화면에 표시
     *
     * @param text 조합 중인 텍스트 (빈 문자열이면 조합 종료)
     */
    fun setComposingText(text: String) {
        updateViewState {
            copy(
                composingText = text,
                renderVersion = renderVersion + 1
            )
        }
    }

    /**
     * 입력 모드 설정
     *
     * Phase 2 개선:
     * - InputHandlerManager.switchMode()를 직접 호출
     * - ViewState 업데이트로 View 동기화
     *
     * MVVM 패턴 준수:
     * - ViewModel이 비즈니스 로직 수행
     * - Activity는 State 관찰 및 렌더링만
     *
     * Phase 2+: 텍스트 입력 모드와 손글씨 입력 모드를 전환합니다.
     *
     * @param mode 설정할 입력 모드
     *
     * 사용 예:
     * ```kotlin
     * viewModel.setInputMode(InputMode.HandwritingInput) // 손글씨 모드로 전환
     * viewModel.setInputMode(InputMode.TextInput)        // 텍스트 모드로 전환
     * ```
     */
    fun setInputMode(mode: InputMode) {
        // 1. 비즈니스 로직 실행 (ViewModel의 책임)
        inputHandlerManager.switchMode(mode)

        // 2. State 업데이트 (View 동기화)
        updateViewState {
            copy(inputMode = mode)
        }

        Log.d(TAG, "Input mode changed to: ${mode.displayName()}")
    }

    /**
     * 펜 설정 변경
     *
     * Phase 2+: 손글씨 입력 시 사용할 펜의 설정을 변경합니다.
     *
     * @param config 펜 설정
     *
     * 사용 예:
     * ```kotlin
     * val config = PenConfig(
     *     type = PenType.PRESSURE_PEN,
     *     color = 0xFF0000FF.toInt(),  // 파란색
     *     baseWidth = 3.0f               // 3pt
     * )
     * viewModel.setPenConfig(config)
     * ```
     */
    fun setPenConfig(config: PenConfig) {
        strokeEngine.setPenConfig(config)
        Log.d(TAG, "Pen config changed: penType=${config.penType}, color=${config.color}, width=${config.baseWidth}")
    }

    /**
     * 스타일러스 전용 모드 설정
     *
     * Phase 2+: 손글씨 입력 시 스타일러스만 인식할지, 터치도 인식할지 설정합니다.
     *
     * @param enabled true: 스타일러스 전용, false: 혼합 모드
     *
     * 사용 예:
     * ```kotlin
     * viewModel.setStylusOnlyMode(true)  // 스타일러스 전용 모드
     * viewModel.setStylusOnlyMode(false) // 터치도 인식
     * ```
     */
    fun setStylusOnlyMode(enabled: Boolean) {
        updateViewState {
            copy(stylusOnlyMode = enabled)
        }
        Log.d(TAG, "Stylus only mode: $enabled")
    }

    /**
     * 현재 스타일러스 모드 조회
     *
     * @return true: 스타일러스 전용, false: 혼합 모드
     */
    fun getStylusOnlyMode(): Boolean {
        return _viewState.value.stylusOnlyMode
    }

    /**
     * 렌더링 트리거
     *
     * HandwritingInputHandler에서 실시간 렌더링을 요청할 때 호출됩니다.
     * ViewState의 renderVersion을 증가시켜 MainEditorView가 invalidate()하도록 합니다.
     */
    fun triggerRender() {
        updateViewState {
            copy(renderVersion = renderVersion + 1)
        }
    }

    /**
     * 터치 이벤트 처리
     *
     * MainEditorView에서 onTouchEvent()를 통해 호출됩니다.
     * 현재 활성 InputHandler로 이벤트를 라우팅합니다.
     *
     * @param event MotionEvent
     * @return true: 이벤트 소비, false: 이벤트 전파
     */
    fun handleTouchEvent(event: android.view.MotionEvent): Boolean {
        return inputHandlerManager.handleTouchEvent(event)
    }

    // ===== DOCUNOTE-33: 선택 영역 관련 메서드 =====

    /**
     * 선택 모드 시작 (Phase 2: Stateless PositionCalculator)
     *
     * 사용자가 Long Press로 선택 모드를 시작할 때 호출됩니다.
     * 터치 좌표를 Paragraph offset으로 변환하여 빈 선택 영역으로 시작합니다.
     *
     * Phase 2 개선:
     * - ViewportState를 파라미터로 받아 정확한 좌표 변환 보장
     * - HitTestResult로 실패 원인 명시화
     * - Fallback 로직 추가 (NoParagraphFound, NoRunFound 처리)
     *
     * @param screenX 터치 시작 X 좌표 (픽셀)
     * @param screenY 터치 시작 Y 좌표 (픽셀)
     * @param positionCalculator 좌표 변환기
     * @param viewportState Viewport 상태 스냅샷
     */
    fun startSelection(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator,
        viewportState: com.starpiece.docunote.domain.layout.ViewportState
    ) {
        viewModelScope.launch {
            try {
                // 1. 터치 좌표 → HitTestResult 변환 (Phase 2: Stateless)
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

                        // 3. 단어 경계 탐지 (DOCUNOTE-33 Phase 2)
                        val wordBounds = findWordBoundaries(result.paragraph, paragraphOffset)

                        // 4. SelectionManager에 단어 선택 영역 설정 (길이 > 0 보장)
                        selectionManager.setSelection(
                            paragraph = result.paragraph,
                            startOffset = wordBounds.start,
                            endOffset = wordBounds.end
                        )

                        // 5. 선택 상태 업데이트
                        _selectionState.value = selectionManager.getSelection()

                        // 6. 화면 갱신
                        triggerRender()

                        Log.d(TAG, "Selection started: word='${result.paragraph.getText().substring(wordBounds.start, wordBounds.end)}', bounds=[${wordBounds.start}, ${wordBounds.end}), original offset=$paragraphOffset")
                    }

                    is com.starpiece.docunote.domain.layout.HitTestResult.OutOfBounds -> {
                        Log.w(TAG, "Cannot start selection: clicked outside document bounds at ${result.clickedPoint}")
                        // TODO: 사용자 피드백 (토스트 메시지 등)
                    }

                    is com.starpiece.docunote.domain.layout.HitTestResult.NoParagraphFound -> {
                        Log.w(TAG, "Cannot start selection: no paragraph found (section=${result.section?.id})")
                        // Fallback: Section의 첫 Paragraph로 선택 시작
                        result.section?.let { section ->
                            val firstParagraph = section.paragraphs.firstOrNull()
                            if (firstParagraph != null) {
                                selectionManager.setSelection(
                                    paragraph = firstParagraph,
                                    startOffset = 0,
                                    endOffset = 0
                                )
                                _selectionState.value = selectionManager.getSelection()
                                triggerRender()
                                Log.d(TAG, "Fallback: started selection at first paragraph")
                            }
                        }
                    }

                    is com.starpiece.docunote.domain.layout.HitTestResult.NoRunFound -> {
                        Log.w(TAG, "Cannot start selection: no run found in paragraph ${result.paragraph.id}")
                        // Fallback: Paragraph 끝으로 선택
                        val paragraphLength = result.paragraph.runs.sumOf { it.text.length }
                        selectionManager.setSelection(
                            paragraph = result.paragraph,
                            startOffset = paragraphLength,
                            endOffset = paragraphLength
                        )
                        _selectionState.value = selectionManager.getSelection()
                        triggerRender()
                        Log.d(TAG, "Fallback: started selection at paragraph end (offset=$paragraphLength)")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start selection", e)
            }
        }
    }

    /**
     * 선택 영역 업데이트 (Phase 2: Stateless PositionCalculator)
     *
     * 사용자가 드래그하는 동안 호출됩니다.
     * 현재 선택 영역의 종료 offset을 업데이트합니다.
     *
     * Phase 2 개선:
     * - ViewportState를 파라미터로 받아 정확한 좌표 변환 보장
     * - HitTestResult로 실패 원인 명시화
     * - 실패 시 기존 선택 영역 유지
     *
     * Phase 2 제약: 같은 Paragraph 내에서만 선택 가능
     *
     * @param screenX 현재 터치 X 좌표 (픽셀)
     * @param screenY 현재 터치 Y 좌표 (픽셀)
     * @param positionCalculator 좌표 변환기
     * @param viewportState Viewport 상태 스냅샷
     */
    fun updateSelection(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator,
        viewportState: com.starpiece.docunote.domain.layout.ViewportState
    ) {
        viewModelScope.launch {
            try {
                // 1. 현재 선택 영역 조회
                val currentSelection = selectionManager.getSelection()

                if (currentSelection == null) {
                    Log.w(TAG, "updateSelection: no selection to update")
                    return@launch
                }

                // 2. 터치 좌표 → HitTestResult 변환 (Phase 2: Stateless)
                val result = positionCalculator.hitTest(screenX, screenY, viewportState)

                when (result) {
                    is com.starpiece.docunote.domain.layout.HitTestResult.Success -> {
                        // 3. Phase 2 제약: 같은 Paragraph만 선택
                        if (result.paragraph != currentSelection.paragraph) {
                            Log.w(TAG, "Multi-paragraph selection not supported in Phase 2")
                            return@launch
                        }

                        // 4. Paragraph offset 계산
                        val paragraphOffset = if (result.run != null) {
                            result.paragraph.runs
                                .takeWhile { it != result.run }
                                .sumOf { it.text.length } + result.localOffset
                        } else {
                            result.localOffset
                        }

                        // 🔧 Phase 1 Fix: 좌표 불변 시 선택 유지
                        // DOCUNOTE-33 - Context Menu 미표시 문제 해결
                        // 분석 보고서: /Worklogs/20251021/20251021-193537-design-architect-DOCUNOTE-33-ContextMenu-분석보고서.md
                        if (result.paragraph == currentSelection.paragraph &&
                            paragraphOffset == currentSelection.startOffset) {
                            Log.d(TAG, "updateSelection: No position change detected - preserving selection " +
                                "[paragraph=${result.paragraph.id}, offset=$paragraphOffset]")
                            return@launch
                        }

                        // 5. 선택 영역 종료 offset 업데이트
                        selectionManager.setSelection(
                            paragraph = currentSelection.paragraph,
                            startOffset = currentSelection.startOffset,
                            endOffset = paragraphOffset
                        )

                        // 6. 선택 상태 업데이트
                        _selectionState.value = selectionManager.getSelection()

                        // 7. 화면 갱신
                        triggerRender()

                        Log.d(TAG, "Selection updated to offset $paragraphOffset (run='${result.run?.text}')")
                    }

                    is com.starpiece.docunote.domain.layout.HitTestResult.OutOfBounds -> {
                        Log.w(TAG, "updateSelection: clicked outside document bounds, keeping current selection")
                        // 기존 선택 영역 유지
                    }

                    is com.starpiece.docunote.domain.layout.HitTestResult.NoParagraphFound -> {
                        Log.w(TAG, "updateSelection: no paragraph found, keeping current selection")
                        // 기존 선택 영역 유지
                    }

                    is com.starpiece.docunote.domain.layout.HitTestResult.NoRunFound -> {
                        Log.w(TAG, "updateSelection: no run found, keeping current selection")
                        // 기존 선택 영역 유지
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update selection", e)
            }
        }
    }

    /**
     * 선택 영역 해제
     *
     * 선택 모드 종료 시 호출됩니다.
     * 선택 영역을 제거하고 화면을 갱신합니다.
     */
    fun clearSelection() {
        viewModelScope.launch {
            try {
                // 1. SelectionManager 선택 해제
                selectionManager.clearSelection()

                // 2. 선택 상태 초기화
                _selectionState.value = null

                // 3. 화면 갱신
                triggerRender()

                Log.d(TAG, "Selection cleared")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear selection", e)
            }
        }
    }

    /**
     * 선택 영역 삭제
     *
     * 선택된 텍스트를 삭제하고 커서를 선택 시작 위치로 이동합니다.
     *
     * @return 삭제 성공 여부
     */
    fun deleteSelection(): Boolean {
        var success = false
        viewModelScope.launch {
            try {
                if (selectionManager.deleteSelection()) {
                    _selectionState.value = null
                    updateCursorPosition()
                    triggerRender()
                    success = true
                    Log.d(TAG, "Selection deleted")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete selection", e)
            }
        }
        return success
    }

    /**
     * 선택 영역 복사
     *
     * 선택된 텍스트를 반환합니다.
     * 클립보드 관리는 호출자가 담당합니다.
     *
     * @return 복사된 텍스트 또는 null
     */
    fun copySelection(): String? {
        return selectionManager.copySelection()
    }

    /**
     * 선택 영역에 붙여넣기
     *
     * 선택된 텍스트를 삭제하고 새 텍스트를 삽입합니다.
     * 선택 영역이 없으면 현재 커서 위치에 삽입합니다.
     *
     * @param text 붙여넣을 텍스트
     */
    fun pasteAtSelection(text: String) {
        viewModelScope.launch {
            try {
                selectionManager.pasteAtSelection(text)
                _selectionState.value = null
                updateCursorPosition()
                triggerRender()
                Log.d(TAG, "Text pasted: $text")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to paste text", e)
            }
        }
    }

    /**
     * Clipboard 복사 요청 (DOCUNOTE-33 Phase 1)
     *
     * ClipboardEvent.Copy 이벤트를 발행하여 Activity에서 ClipboardManager를 통해
     * 실제 복사를 수행하도록 요청합니다.
     *
     * 사용 예시:
     * ```kotlin
     * // MainEditorView Context Menu
     * viewModel.requestCopy()
     * ```
     */
    fun requestCopy() {
        viewModelScope.launch {
            _clipboardEvent.emit(ClipboardEvent.Copy)
        }
    }

    /**
     * Clipboard 붙여넣기 요청 (DOCUNOTE-33 Phase 1)
     *
     * ClipboardEvent.Paste 이벤트를 발행하여 Activity에서 ClipboardManager를 통해
     * 텍스트를 가져와 pasteAtSelection()을 호출하도록 요청합니다.
     *
     * 사용 예시:
     * ```kotlin
     * // MainEditorView Context Menu
     * viewModel.requestPaste()
     * ```
     */
    fun requestPaste() {
        viewModelScope.launch {
            _clipboardEvent.emit(ClipboardEvent.Paste)
        }
    }

    /**
     * 선택 영역 삭제 요청 (DOCUNOTE-33 Phase 1)
     *
     * ClipboardEvent.Delete 이벤트를 발행하여 Activity에서 Toast를 표시하도록 요청합니다.
     * 실제 삭제는 deleteSelection()에서 이미 수행됩니다.
     *
     * 사용 예시:
     * ```kotlin
     * // MainEditorView Context Menu
     * viewModel.requestDelete()
     * ```
     */
    fun requestDelete() {
        viewModelScope.launch {
            // 먼저 실제 삭제 수행
            deleteSelection()
            // 그 다음 이벤트 발행 (Toast 표시용)
            _clipboardEvent.emit(ClipboardEvent.Delete)
        }
    }

    /**
     * 선택 영역 존재 여부 확인 (DOCUNOTE-62 Phase 2)
     *
     * SelectionManager의 State Machine 기반 hasSelection()을 호출합니다.
     *
     * 사용처:
     * - MainEditorView.showSelectionContextMenu()
     * - Context Menu 버튼 활성화 로직 (canCopy, canDelete)
     *
     * @return Range 상태일 때 true
     */
    fun hasSelection(): Boolean {
        val result = selectionManager.hasSelection()
        Log.d(TAG, "hasSelection (ViewModel): $result")
        return result
    }

    /**
     * Clipboard 복사 가능 여부 확인 (DOCUNOTE-33 Phase 4)
     *
     * Context Menu에서 '복사' 버튼 활성화 여부를 결정할 때 사용합니다.
     *
     * @return 선택 영역이 있으면 true
     */
    fun canCopy(): Boolean {
        return hasSelection()
    }

    /**
     * Clipboard 붙여넣기 가능 여부 확인 (DOCUNOTE-33 Phase 4)
     *
     * Context Menu에서 '붙여넣기' 버튼 활성화 여부를 결정할 때 사용합니다.
     * 실제 Clipboard 내용은 Activity에서 확인하므로 항상 true 반환
     *
     * @return 항상 true
     */
    fun canPaste(): Boolean {
        return true
    }

    /**
     * 선택 영역 삭제 가능 여부 확인 (DOCUNOTE-33 Phase 4)
     *
     * Context Menu에서 '삭제' 버튼 활성화 여부를 결정할 때 사용합니다.
     *
     * @return 선택 영역이 있으면 true
     */
    fun canDelete(): Boolean {
        return hasSelection()
    }

    /**
     * Context Menu 표시 (DOCUNOTE-33 Phase 4)
     *
     * MainEditorView에서 선택 영역에서 손가락을 떼면 호출됩니다.
     * 선택 영역의 위치를 기반으로 Context Menu를 화면에 표시합니다.
     *
     * @param anchorView Context Menu를 표시할 기준 View (MainEditorView)
     *
     * 동작 순서:
     * 1. 선택 영역 bounds 가져오기 (SelectionManager)
     * 2. 메뉴 항목 생성 (복사/붙여넣기/삭제)
     * 3. ContextMenuManager를 통해 Context Menu 표시
     * 4. 메뉴 항목 클릭 시 handleMenuAction() 호출
     */
    fun showContextMenu(anchorView: android.view.View) {
        Log.d(TAG, "showContextMenu() called with anchorView=$anchorView")
        viewModelScope.launch {
            try {
                // 1. 선택 영역 bounds 가져오기
                Log.d(TAG, "showContextMenu: calling selectionManager.getSelectionBounds()")
                val selectionBoundsEMU = selectionManager.getSelectionBounds()
                Log.d(TAG, "showContextMenu: selectionBoundsEMU=$selectionBoundsEMU")
                if (selectionBoundsEMU == null) {
                    Log.w(TAG, "showContextMenu: No selection bounds available")
                    return@launch
                }

                // 2. 문서 좌표(EMU) → 화면 좌표(픽셀) 변환
                Log.d(TAG, "showContextMenu: converting EMU bounds to screen coordinates")
                val selectionBoundsScreen = positionCalculator.documentToScreenRect(selectionBoundsEMU)
                Log.d(TAG, "showContextMenu: selectionBoundsScreen=$selectionBoundsScreen")

                // 3. 메뉴 항목 생성
                Log.d(TAG, "showContextMenu: building menu items")
                val menuItems = buildMenuItems()
                Log.d(TAG, "showContextMenu: menuItems count=${menuItems.size}")

                // 4. Context Menu 표시
                Log.d(TAG, "showContextMenu: calling contextMenuManager.showContextMenu()")
                contextMenuManager.showContextMenu(
                    anchor = anchorView,
                    x = selectionBoundsScreen.centerX(),
                    y = selectionBoundsScreen.centerY(),
                    selectionBounds = selectionBoundsScreen,
                    menuItems = menuItems,
                    onAction = { action -> handleMenuAction(action) }
                )

                Log.d(TAG, "Context Menu displayed at bounds=$selectionBoundsScreen")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to show context menu", e)
            }
        }
    }

    /**
     * 메뉴 항목 생성 (DOCUNOTE-33 Phase 4)
     *
     * 현재 상태에 따라 활성화/비활성화된 메뉴 항목 리스트를 생성합니다.
     *
     * @return 메뉴 항목 리스트
     */
    private fun buildMenuItems(): List<com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem> {
        return listOf(
            com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem(
                id = "copy",
                title = "복사",
                action = com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Copy,
                isEnabled = canCopy()
            ),
            com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem(
                id = "paste",
                title = "붙여넣기",
                action = com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Paste,
                isEnabled = canPaste()
            ),
            com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem(
                id = "delete",
                title = "삭제",
                action = com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Delete,
                isEnabled = canDelete()
            )
        )
    }

    /**
     * 메뉴 항목 액션 처리 (DOCUNOTE-33 Phase 4)
     *
     * Context Menu에서 선택된 액션을 처리합니다.
     *
     * @param action 선택된 액션
     */
    private fun handleMenuAction(action: com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction) {
        when (action) {
            is com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Copy -> {
                requestCopy()
                Log.d(TAG, "Context Menu: Copy action executed")
            }
            is com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Paste -> {
                requestPaste()
                Log.d(TAG, "Context Menu: Paste action executed")
            }
            is com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Delete -> {
                requestDelete()
                Log.d(TAG, "Context Menu: Delete action executed")
            }
            is com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.ApplyFormat -> {
                // Phase 4+: 서식 적용 구현
                Log.d(TAG, "Context Menu: ApplyFormat action not implemented yet")
            }
        }
    }

    /**
     * 선택 영역에 서식 적용
     *
     * 선택된 텍스트의 서식을 변경합니다.
     * Run 분할/병합이 발생할 수 있습니다.
     *
     * @param format 적용할 서식
     */
    fun applyFormatToSelection(format: SimpleTextFormat) {
        viewModelScope.launch {
            try {
                val textFormat = simpleFormatToTextFormat(format)
                if (selectionManager.applyFormatToSelection(textFormat)) {
                    triggerRender()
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

    // ===== DOCUNOTE-33 Phase 1: 단어 경계 탐지 =====

    /**
     * 주어진 offset에서 단어 경계를 찾습니다 (DOCUNOTE-33 Phase 1)
     *
     * 단어 문자: 알파벳, 숫자, 언더스코어, 한글 (isLetterOrDigit)
     * 경계 문자: 공백, 탭, 개행, 구두점
     *
     * 동작 방식:
     * 1. offset에서 좌우로 스캔하여 단어 경계 탐지
     * 2. 공백/특수문자 위에서는 해당 문자 하나만 선택
     * 3. 빈 문단은 WordBounds(0, 0) 반환
     *
     * @param paragraph 검색할 문단
     * @param offset 현재 커서 위치 (0-based, Paragraph.getPlainText() 기준)
     * @return 단어의 시작/끝 offset [start, end)
     */
    @androidx.annotation.VisibleForTesting
    internal fun findWordBoundaries(paragraph: Paragraph, offset: Int): WordBounds {
        val text = paragraph.getText()

        // Edge case: 빈 문단
        if (text.isEmpty()) {
            Log.d(TAG, "findWordBoundaries: empty paragraph")
            return WordBounds(0, 0)
        }

        // Edge case: offset out of bounds
        if (offset < 0) {
            Log.w(TAG, "findWordBoundaries: negative offset $offset")
            return WordBounds(0, 0)
        }

        // Edge case: offset at or beyond text end
        if (offset >= text.length) {
            Log.d(TAG, "findWordBoundaries: offset $offset at/beyond end (length=${text.length})")
            // Select the last character
            return if (text.isNotEmpty()) {
                WordBounds(text.length - 1, text.length)
            } else {
                WordBounds(0, 0)
            }
        }

        // Check if current position is on a word character
        val isOnWordChar = isWordCharacter(text[offset])

        if (!isOnWordChar) {
            // On non-word character (whitespace or punctuation) → select single character
            Log.d(TAG, "findWordBoundaries: on non-word character at $offset")
            return WordBounds(offset, offset + 1)
        }

        // On word character → find word boundaries
        // Backward scan for word start
        var start = offset
        while (start > 0 && isWordCharacter(text[start - 1])) {
            start--
        }

        // Forward scan for word end
        var end = offset
        while (end < text.length && isWordCharacter(text[end])) {
            end++
        }

        Log.d(TAG, "findWordBoundaries: offset=$offset, word='${text.substring(start, end)}', bounds=[$start, $end)")
        return WordBounds(start, end)
    }

    /**
     * 문자가 단어를 구성하는 문자인지 확인합니다 (DOCUNOTE-33 Phase 1)
     *
     * 단어 문자: 알파벳, 숫자, 언더스코어, 한글 등 (Char.isLetterOrDigit)
     *
     * @param char 확인할 문자
     * @return 단어 문자 여부 (알파벳, 숫자, 언더스코어, 한글 등)
     */
    private fun isWordCharacter(char: Char): Boolean {
        return char.isLetterOrDigit() || char == '_'
    }

    // ===== DOCUNOTE-58 Phase 2: State Machine 이벤트 핸들러 =====

    /**
     * Tap 이벤트 처리: Selection 해제 또는 Cursor 이동 (DOCUNOTE-58 Phase 2)
     *
     * - Selection 영역 밖 Tap → None (Selection 해제)
     * - Selection 영역 내 Tap → Collapsed (Cursor 이동)
     * - Selection이 없으면 → Collapsed (Cursor 이동)
     * - Hidden 상태에서 Tap → None (Drag/Scroll 취소)
     *
     * @param tapOffset 터치 위치 (화면 좌표)
     */
    fun handleStateMachineTap(tapOffset: android.graphics.PointF) {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineTap() called at ($tapOffset)")

        // 1. 현재 Selection 상태 확인
        val currentState = selectionStateFlow.value
        Log.d(TAG, "Current state: $currentState")

        // 2. Tap 위치의 절대 offset 계산
        val absoluteOffset = calculateAbsoluteOffsetForStateMachine(tapOffset)

        // 3. DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 가져오기
        val paragraph = cursorManager.getPosition()?.paragraph

        when (currentState) {
            is com.starpiece.docunote.ui.selection.SelectionState.None -> {
                // Collapsed로 전이 (Cursor 이동)
                if (paragraph == null) {
                    Log.w(TAG, "handleStateMachineTap: paragraph is null, cannot transition")
                    return
                }
                Log.d(TAG, "Transition: None → Collapsed (paragraph=${paragraph.id})")
                (selectionManager as? SelectionManagerImpl)?.transitionToCollapsed(paragraph, absoluteOffset, tapOffset)
            }
            is com.starpiece.docunote.ui.selection.SelectionState.Collapsed -> {
                // 다른 위치로 Collapsed 전이 (Cursor 이동)
                if (paragraph == null) {
                    Log.w(TAG, "handleStateMachineTap: paragraph is null, cannot transition")
                    return
                }
                Log.d(TAG, "Transition: Collapsed → Collapsed (move, paragraph=${paragraph.id})")
                (selectionManager as? SelectionManagerImpl)?.transitionToCollapsed(paragraph, absoluteOffset, tapOffset)
            }
            is com.starpiece.docunote.ui.selection.SelectionState.Range -> {
                // Range 내부 Tap인지 확인
                if (currentState.contains(absoluteOffset)) {
                    // Range 내부 → Collapsed (Cursor 이동)
                    if (paragraph == null) {
                        Log.w(TAG, "handleStateMachineTap: paragraph is null, cannot transition")
                        return
                    }
                    Log.d(TAG, "Transition: Range → Collapsed (inside, paragraph=${paragraph.id})")
                    (selectionManager as? SelectionManagerImpl)?.transitionToCollapsed(paragraph, absoluteOffset, tapOffset)
                } else {
                    // Range 외부 → None (Selection 해제)
                    Log.d(TAG, "Transition: Range → None (outside)")
                    (selectionManager as? SelectionManagerImpl)?.transitionToNone("Tap outside selection")
                }
            }
            is com.starpiece.docunote.ui.selection.SelectionState.Hidden -> {
                // Hidden 상태에서 Tap → None (Drag/Scroll 취소)
                Log.d(TAG, "Transition: Hidden → None (cancel drag/scroll)")
                (selectionManager as? SelectionManagerImpl)?.transitionToNone("Tap during drag/scroll")
            }
        }
    }

    /**
     * Long Press 이벤트 처리: 텍스트 선택 (단어 단위) (DOCUNOTE-58 Phase 2)
     *
     * - 단어 범위 계산
     * - Selection bounds 계산
     * - Range 상태로 전이
     *
     * @param pressOffset 터치 위치 (화면 좌표)
     */
    fun handleStateMachineLongPress(pressOffset: android.graphics.PointF) {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineLongPress() called at ($pressOffset)")

        // 1. Long Press 위치의 절대 offset 계산
        val absoluteOffset = calculateAbsoluteOffsetForStateMachine(pressOffset)

        // 2. 단어 범위 계산 (Start/End offset)
        val wordRange = calculateWordRangeForStateMachine(absoluteOffset)
        Log.d(TAG, "Word range: [${wordRange.first}, ${wordRange.second})")

        // 3. Selection bounds 계산 (Run 레벨 정밀 좌표)
        val selectionBounds = calculateSelectionBoundsForStateMachine(wordRange.first, wordRange.second)
        Log.d(TAG, "Selection bounds: $selectionBounds")

        // 4. DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 가져오기
        val paragraph = cursorManager.getPosition()?.paragraph
        if (paragraph == null) {
            Log.w(TAG, "handleStateMachineLongPress: paragraph is null, cannot transition to Range")
            return
        }

        // 5. Range 상태로 전이
        Log.d(TAG, "Transition: Any → Range (paragraph=${paragraph.id})")
        (selectionManager as? SelectionManagerImpl)?.transitionToRange(
            paragraph = paragraph,
            start = wordRange.first,
            end = wordRange.second,
            bounds = selectionBounds
        )
    }

    /**
     * Handle Drag Start 이벤트 처리: Menu 숨김 (DOCUNOTE-58 Phase 2)
     *
     * - Range → Hidden: Menu를 숨기되 Range 정보 보존
     * - Collapsed → Hidden: Cursor Handle Drag 시작
     *
     * @param dragStartOffset 드래그 시작 위치 (화면 좌표, Optional)
     */
    fun handleStateMachineDragStart(dragStartOffset: android.graphics.PointF? = null) {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineDragStart() called at ($dragStartOffset)")

        val currentState = selectionStateFlow.value
        Log.d(TAG, "Current state: $currentState")

        when (currentState) {
            is com.starpiece.docunote.ui.selection.SelectionState.Range -> {
                // Range → Hidden (previousRange 보존)
                Log.d(TAG, "Transition: Range → Hidden")
                (selectionManager as? SelectionManagerImpl)?.transitionToHidden(preserveRange = currentState)
            }
            is com.starpiece.docunote.ui.selection.SelectionState.Collapsed -> {
                // Collapsed → Hidden (임시 Range 생성)
                Log.d(TAG, "Transition: Collapsed → Hidden")
                (selectionManager as? SelectionManagerImpl)?.transitionToHidden(preserveRange = null)
            }
            else -> {
                // None, Hidden 상태에서는 무시
                Log.w(TAG, "handleStateMachineDragStart called in ${currentState::class.simpleName} state")
            }
        }
    }

    /**
     * Handle Drag 중 업데이트: Selection bounds 업데이트 (Hidden 상태 유지) (DOCUNOTE-58 Phase 2)
     *
     * @param newStart 현재 Drag로 인한 새로운 start offset
     * @param newEnd 현재 Drag로 인한 새로운 end offset
     */
    fun handleStateMachineDragUpdate(newStart: Int, newEnd: Int) {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineDragUpdate() called with newStart=$newStart, newEnd=$newEnd")

        val currentState = selectionStateFlow.value

        if (currentState is com.starpiece.docunote.ui.selection.SelectionState.Hidden) {
            // Hidden 상태 유지하면서 previousRange 업데이트
            val newBounds = calculateSelectionBoundsForStateMachine(newStart, newEnd)
            val updatedRange = com.starpiece.docunote.ui.selection.SelectionState.Range(newStart, newEnd, newBounds)

            Log.d(TAG, "Updating Hidden state with new range: [${newStart}, ${newEnd})")
            (selectionManager as? SelectionManagerImpl)?.transitionToHidden(preserveRange = updatedRange)
        } else {
            Log.w(TAG, "handleStateMachineDragUpdate called in non-Hidden state")
        }
    }

    /**
     * Handle Drag End 이벤트 처리: Menu 복원 (DOCUNOTE-58 Phase 2)
     *
     * - Hidden → Range (start != end)
     * - Hidden → Collapsed (start == end)
     *
     * @param finalStart 최종 Selection 시작 offset
     * @param finalEnd 최종 Selection 끝 offset
     */
    fun handleStateMachineDragEnd(finalStart: Int, finalEnd: Int) {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineDragEnd() called with finalStart=$finalStart, finalEnd=$finalEnd")

        val currentState = selectionStateFlow.value

        if (currentState is com.starpiece.docunote.ui.selection.SelectionState.Hidden) {
            // 최종 Selection bounds 계산
            val finalBounds = calculateSelectionBoundsForStateMachine(finalStart, finalEnd)

            // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 가져오기
            val paragraph = cursorManager.getPosition()?.paragraph
            if (paragraph == null) {
                Log.w(TAG, "handleStateMachineDragEnd: paragraph is null, cannot transition")
                return
            }

            // Hidden → Range/Collapsed 전이
            Log.d(TAG, "Transition: Hidden → Range/Collapsed (paragraph=${paragraph.id})")
            (selectionManager as? SelectionManagerImpl)?.transitionFromHiddenToRangeOrCollapsed(
                paragraph = paragraph,
                start = finalStart,
                end = finalEnd,
                bounds = finalBounds
            )
        } else {
            Log.w(TAG, "handleStateMachineDragEnd called in non-Hidden state")
        }
    }

    /**
     * Scroll Start 이벤트 처리: Menu 숨김 (DOCUNOTE-58 Phase 2)
     *
     * Range → Hidden
     */
    fun handleStateMachineScrollStart() {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineScrollStart() called")

        val currentState = selectionStateFlow.value

        if (currentState is com.starpiece.docunote.ui.selection.SelectionState.Range) {
            Log.d(TAG, "Transition: Range → Hidden (scroll)")
            (selectionManager as? SelectionManagerImpl)?.transitionToHidden(preserveRange = currentState)
        }
    }

    /**
     * Scroll End 이벤트 처리: Menu 복원 (DOCUNOTE-58 Phase 2)
     *
     * Hidden → Range
     */
    fun handleStateMachineScrollEnd() {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineScrollEnd() called")

        val currentState = selectionStateFlow.value

        if (currentState is com.starpiece.docunote.ui.selection.SelectionState.Hidden) {
            val prevRange = currentState.previousRange

            // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 가져오기
            val paragraph = cursorManager.getPosition()?.paragraph
            if (paragraph == null) {
                Log.w(TAG, "handleStateMachineScrollEnd: paragraph is null, cannot restore Range")
                return
            }

            // Scroll 완료 후 Range 복원
            Log.d(TAG, "Transition: Hidden → Range (scroll end, paragraph=${paragraph.id})")
            (selectionManager as? SelectionManagerImpl)?.transitionToRange(
                paragraph = paragraph,
                start = prevRange.start,
                end = prevRange.end,
                bounds = prevRange.bounds  // 기존 bounds 재사용 (Scroll로 변경 없음)
            )
        }
    }

    /**
     * Text Change 이벤트 처리: Selection 해제 (DOCUNOTE-58 Phase 2)
     *
     * Any → None
     */
    fun handleStateMachineTextChange() {
        // viewModelScope는 사용하지 않음 (동기 호출)
        Log.d(TAG, "handleStateMachineTextChange() called")

        Log.d(TAG, "Transition: Any → None (text changed)")
        (selectionManager as? SelectionManagerImpl)?.transitionToNone("Text changed")
    }

    // ===== DOCUNOTE-58 Phase 2: Helper 함수 (기존 Phase 1/1.5 로직 재사용) =====

    /**
     * 화면 좌표(PointF)를 문서 절대 offset으로 변환 (DOCUNOTE-58 Phase 3.1 완전한 구현)
     *
     * Phase 2 문제:
     * - screenOffset 파라미터를 무시하고 현재 커서 위치만 반환
     * - Long Press 위치와 무관하게 항상 커서 위치에서 단어 선택
     *
     * Phase 3.1 해결:
     * - PositionCalculator.hitTest()를 사용하여 터치 좌표 정확히 변환
     * - ViewportState 생성 (줌 1.0, 스크롤 0 - v1.0 단순 버전)
     * - Hit test 실패 시 커서 위치 fallback
     *
     * @param screenOffset 화면 터치 좌표 (픽셀)
     * @return 문서 절대 offset (0-based)
     */
    private fun calculateAbsoluteOffsetForStateMachine(screenOffset: android.graphics.PointF): Int {
        Log.d(TAG, "calculateAbsoluteOffsetForStateMachine: screenOffset=$screenOffset")

        try {
            // Step 1: ViewportState 생성 (v1.0 단순 버전)
            val viewportState = createCurrentViewportState()

            // Step 2: PositionCalculator.hitTest() 사용
            val hitResult = positionCalculator.hitTest(screenOffset.x, screenOffset.y, viewportState)

            // Step 3: Hit test 결과 처리
            return when (hitResult) {
                is HitTestResult.Success -> {
                    // Hit test 성공
                    val absoluteOffset = calculateAbsoluteOffset(
                        hitResult.section,
                        hitResult.paragraph,
                        hitResult.localOffset
                    )

                    Log.d(TAG, "Hit test SUCCESS: section=${hitResult.section.id}, " +
                               "paragraph=${hitResult.paragraph.id}, offset=${hitResult.localOffset}, " +
                               "absoluteOffset=$absoluteOffset")

                    absoluteOffset
                }
                is HitTestResult.NoParagraphFound,
                is HitTestResult.NoRunFound,
                is HitTestResult.OutOfBounds -> {
                    // Hit test 실패: 빈 영역 클릭 또는 범위 밖
                    Log.w(TAG, "Hit test MISS: $hitResult, using cursor fallback")
                    cursorManager.getPosition()?.offset ?: 0
                }
            }

        } catch (e: Exception) {
            // 오류 발생 시 fallback
            Log.e(TAG, "Error in calculateAbsoluteOffsetForStateMachine", e)
            return cursorManager.getPosition()?.offset ?: 0
        }
    }

    /**
     * ViewportState 생성 (DOCUNOTE-58 Phase 3.1 헬퍼)
     *
     * v1.0 단순 버전: 전체 화면 viewport, DPI만 설정
     * v2.0 (Phase 3.3): ViewportManager 연동하여 실제 줌/스크롤 사용
     *
     * @return ViewportState (viewport 및 DPI)
     */
    private fun createCurrentViewportState(): ViewportState {
        // v1.0 단순 버전: 전체 화면 viewport
        // Phase 3.3에서 ViewportManager 구현 후 실제 값 사용
        val dpi = (positionCalculator as? PositionCalculatorImpl)?.getDPI() ?: 160f

        // 임시 viewport (실제 화면 크기는 MainEditorView에서 가져와야 하지만,
        // v1.0에서는 큰 값으로 설정하여 hitTest가 작동하도록 함)
        val viewport = android.graphics.Rect(0, 0, 10000, 10000)

        return ViewportState(
            viewport = viewport,
            dpi = dpi
        )
    }

    /**
     * DocumentPosition을 절대 offset으로 변환 (DOCUNOTE-58 Phase 3.1 헬퍼)
     *
     * @param section 대상 Section
     * @param paragraph 대상 Paragraph
     * @param offset Paragraph 내 offset
     * @return 문서 절대 offset
     */
    private fun calculateAbsoluteOffset(
        section: Section,
        paragraph: Paragraph,
        offset: Int
    ): Int {
        var absoluteOffset = 0
        val document = textEditorEngine.getDocument()

        // 이전 Section들의 모든 텍스트 길이 합산
        for (sec in document.sections) {
            if (sec === section) break
            absoluteOffset += sec.getText().length
        }

        // 현재 Section 내 이전 Paragraph들의 텍스트 길이 합산
        for (para in section.paragraphs) {
            if (para === paragraph) break
            absoluteOffset += para.getText().length
        }

        // 현재 Paragraph 내 offset 추가
        absoluteOffset += offset

        return absoluteOffset
    }

    /**
     * 절대 offset을 기준으로 단어 범위 계산 (DOCUNOTE-58 Phase 2)
     *
     * Phase 1 로직 재사용: findWordBoundaries()
     *
     * @param offset 절대 offset (Paragraph 내)
     * @return Pair(start, end)
     */
    private fun calculateWordRangeForStateMachine(offset: Int): Pair<Int, Int> {
        val currentCursor = cursorManager.getPosition() ?: kotlin.run {
            Log.w(TAG, "calculateWordRangeForStateMachine: cursor position is null, returning (0, 5)")
            return Pair(0, 5)
        }
        val paragraph = currentCursor.paragraph

        // Phase 1 로직 재사용
        val wordBounds = findWordBoundaries(paragraph, offset)

        Log.d(TAG, "calculateWordRangeForStateMachine: word bounds [${wordBounds.start}, ${wordBounds.end})")
        return Pair(wordBounds.start, wordBounds.end)
    }

    /**
     * Selection 영역의 bounds 계산 (Run 레벨 정밀 좌표) (DOCUNOTE-58 Phase 2)
     *
     * Phase 1.5 로직 재사용: calculateRunLevelBounds()
     *
     * @param start Selection 시작 offset (Paragraph 내)
     * @param end Selection 끝 offset (Paragraph 내)
     * @return Selection 영역의 RectF (화면 좌표)
     */
    private fun calculateSelectionBoundsForStateMachine(start: Int, end: Int): android.graphics.RectF {
        val currentCursor = cursorManager.getPosition() ?: kotlin.run {
            Log.w(TAG, "calculateSelectionBoundsForStateMachine: cursor position is null, using fallback")
            return android.graphics.RectF(0f, 0f, 100f, 20f)
        }
        val paragraph = currentCursor.paragraph

        // Phase 1.5 로직: Run 레벨 bounds 계산
        // 간단한 구현: Paragraph의 전체 bounds 사용 (Phase 3에서 정확한 Run-level 계산)
        val paragraphBounds = getParagraphBounds(paragraph)

        if (paragraphBounds.isEmpty()) {
            Log.w(TAG, "calculateSelectionBoundsForStateMachine: empty paragraph bounds, using fallback")
            return android.graphics.RectF(0f, 0f, 100f, 20f)
        }

        // EMU → 픽셀 변환
        val dpi = (positionCalculator as? PositionCalculatorImpl)?.getDPI() ?: 160f
        val left = com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(paragraphBounds.left, dpi)
        val top = com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(paragraphBounds.top, dpi)
        val right = com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(paragraphBounds.right, dpi)
        val bottom = com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(paragraphBounds.bottom, dpi)

        val bounds = android.graphics.RectF(left, top, right, bottom)
        Log.d(TAG, "calculateSelectionBoundsForStateMachine: bounds=$bounds (Phase 2 임시 구현)")
        return bounds
    }

    /**
     * ViewModel 정리
     */
    override fun onCleared() {
        super.onCleared()
        cursorManager.release()
        renderingPipeline.cleanup()
        _inputHandlerManager?.cleanup()  // Phase 2: InputHandlerManager 정리
    }
}

/**
 * EditorViewModel Factory
 *
 * ViewModel 생성을 위한 Factory 클래스입니다.
 *
 * Clean Architecture 준수:
 * - DocumentRepository를 외부에서 주입받음 (Domain Layer 인터페이스)
 * - Presentation Layer → Domain Layer 의존성만 유지
 * - Data Layer 직접 생성하지 않음 (DI 준비)
 *
 * MVP Phase 1: 수동 DI (Application에서 주입)
 * Phase 2: Hilt/Koin 등 DI 프레임워크 사용
 *
 * Phase 2 재설계:
 * - TextInputViewProvider를 주입받아 InputHandlerManager 생성
 * - InputHandlerManager를 ViewModel에 설정
 * - 순환 참조 방지 (ViewModel 먼저 생성 → InputHandlerManager 생성 → 연결)
 *
 * @property context Application Context (화면 밀도 계산용)
 * @property documentRepository 문서 저장소 (Domain Layer 인터페이스)
 * @property viewProvider 텍스트 입력 View 제공자 (Activity에서 주입)
 */
class EditorViewModelFactory(
    private val context: Context,
    private val documentRepository: com.starpiece.docunote.domain.document.repository.DocumentRepository,
    private val viewProvider: com.starpiece.docunote.presentation.ui.input.TextInputViewProvider,
    private val editorView: android.view.View // DOCUNOTE-33 Phase 4: MainEditorView for Context Menu
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(EditorViewModel::class.java)) {
            // MVP Phase 1: 의존성 직접 생성 (DocumentRepository 제외)
            // Phase 2: DI 컨테이너에서 모든 의존성 주입

            // 빈 문서 생성
            val document = Document.createEmpty()

            // PositionCalculator 생성
            val screenDensity = context.resources.displayMetrics.density
            val positionCalculator = PositionCalculatorImpl(document, screenDensity)

            // TextRenderer 생성 (LayoutEngine에서 정밀 텍스트 폭 측정용)
            val textRenderer = com.starpiece.docunote.presentation.rendering.TextRenderer(positionCalculator)

            // LayoutEngine 생성 (DOCUNOTE-58: TextRenderer 주입)
            val layoutEngine = LayoutEngineImpl(textRenderer)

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

            // RenderingPipeline 생성 (Phase 2: HandwritingRenderer 추가)
            val dpi = context.resources.displayMetrics.densityDpi.toFloat()
            val handwritingRenderer = com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer(dpi)
            val renderingPipeline = RenderingPipeline(
                positionCalculator = positionCalculator,
                handwritingRenderer = handwritingRenderer
            )

            // StrokeEngine 생성 (Phase 2+)
            val strokeEngine = StrokeEngineImpl(document)

            // SelectionManager 생성 (DOCUNOTE-33)
            // DOCUNOTE-58 Fix: Inject LayoutEngine for getSelectionBounds()
            val selectionManager = SelectionManagerImpl(
                textEditorEngine = textEditorEngine,
                layoutEngine = layoutEngine
            )

            // DOCUNOTE-33 Phase 4: ContextMenuManager 생성
            // ContextMenuPresenter 생성 (위치 계산 담당)
            val contextMenuPresenter = com.starpiece.docunote.ui.contextmenu.ContextMenuPresenter(
                positionCalculator = positionCalculator,
                selectionManager = selectionManager
            )

            // ContextMenuManager 생성 (PopupWindow 관리)
            val contextMenuManager = com.starpiece.docunote.ui.contextmenu.ContextMenuManagerImpl(
                presenter = contextMenuPresenter,
                parent = editorView
            )

            // ViewModel 생성 (inputHandlerManager 없이)
            val viewModel = EditorViewModel(
                textEditorEngine = textEditorEngine,
                renderingPipeline = renderingPipeline,
                layoutEngine = layoutEngine,
                positionCalculator = positionCalculator,
                cursorManager = cursorManager,
                documentRepository = documentRepository,  // 외부에서 주입
                strokeEngine = strokeEngine,  // Phase 2+
                inputHandlerManager = null,  // 임시 null (순환 참조 방지)
                selectionManager = selectionManager,  // DOCUNOTE-33
                contextMenuManager = contextMenuManager  // DOCUNOTE-33 Phase 4
            )

            // InputHandlerManager 생성 (viewModel 참조 가능)
            val inputHandlerManager = com.starpiece.docunote.presentation.ui.input.InputHandlerManager(
                viewModel = viewModel,
                viewProvider = viewProvider
            )

            // ViewModel에 InputHandlerManager 설정
            viewModel.setInputHandlerManager(inputHandlerManager)

            // DocumentRepository는 주입받음 (Clean Architecture 준수)
            return viewModel as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
