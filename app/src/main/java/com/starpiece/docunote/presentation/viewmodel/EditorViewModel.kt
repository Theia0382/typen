package com.starpiece.docunote.presentation.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import com.starpiece.docunote.BuildConfig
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
import com.starpiece.docunote.domain.editor.model.Selection as SelectionInfo
import com.starpiece.docunote.ui.selection.SelectionState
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
import com.starpiece.docunote.presentation.viewstate.EditorViewState
import com.starpiece.docunote.presentation.input.InputMode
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
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel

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
 * Hit test 결과 컨텍스트 (DOCUNOTE-63 Phase 1)
 *
 * hitTest 결과의 Paragraph/Section 정보를 후속 처리에 전달하기 위한 데이터 클래스입니다.
 * Paragraph 정보 손실을 방지하고 일관된 문서 구조 참조를 보장합니다.
 *
 * @property paragraph Hit test로 찾은 Paragraph
 * @property section Hit test로 찾은 Section
 * @property offset Paragraph 내 offset
 */
private data class HitContext(
    val paragraph: Paragraph,
    val section: Section,
    val offset: Int
)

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
    inputHandlerManager: com.starpiece.docunote.presentation.input.InputHandlerManager? = null, // Phase 2: 지연 초기화
    val selectionManager: SelectionManager, // Phase 5: MainEditorView에서 getSelection() 접근 필요
    private val contextMenuManager: com.starpiece.docunote.ui.contextmenu.ContextMenuManager, // DOCUNOTE-33 Phase 4: Context Menu 관리자
    private val _documentManager: com.starpiece.docunote.presentation.manager.DocumentManager, // DOCUNOTE-64 Stage 1: 문서 관리자
    private val _cursorViewModel: CursorViewModel, // DOCUNOTE-64 Stage 2: 커서 관리자
    private val _textInputViewModel: com.starpiece.docunote.presentation.viewmodel.TextInputViewModel, // DOCUNOTE-64 Stage 3: 텍스트 입력 관리자
    private val _formattingViewModel: com.starpiece.docunote.presentation.viewmodel.FormattingViewModel, // DOCUNOTE-64 Stage 4: 서식 관리자
    private val _paragraphViewModel: ParagraphViewModel // DOCUNOTE-64 Stage 5: 단락 관리자
) : ViewModel() {

    // Phase 3 Stage 5: Internal getter로 6개 ViewModel 노출 (EditorActivity에서 접근)
    internal val documentManager: com.starpiece.docunote.presentation.manager.DocumentManager
        get() = _documentManager
    internal val cursorViewModel: CursorViewModel
        get() = _cursorViewModel
    internal val textInputViewModel: com.starpiece.docunote.presentation.viewmodel.TextInputViewModel
        get() = _textInputViewModel
    internal val formattingViewModel: com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
        get() = _formattingViewModel
    internal val paragraphViewModel: ParagraphViewModel
        get() = _paragraphViewModel

    // InputHandlerManager (지연 초기화 - 순환 참조 방지)
    private var _inputHandlerManager: com.starpiece.docunote.presentation.input.InputHandlerManager? = inputHandlerManager
    private val inputHandlerManager: com.starpiece.docunote.presentation.input.InputHandlerManager
        get() = _inputHandlerManager ?: error("InputHandlerManager not initialized. Call setInputHandlerManager() first.")

    // DOCUNOTE-87 Stage 6: RenderingViewModel 연결을 위한 참조
    // internal: Factory의 콜백에서 접근 가능하도록 (Factory는 같은 패키지)
    internal var renderingViewModel: RenderingViewModel? = null

    /**
     * RenderingViewModel 참조 설정 (DOCUNOTE-87 Stage 6)
     *
     * EditorViewModel과 RenderingViewModel을 연결하여 Document 업데이트 시
     * 렌더링이 트리거되도록 합니다.
     *
     * 호출 위치: EditorActivity.onCreate()에서 ViewModel 초기화 후
     *
     * @param viewModel RenderingViewModel 인스턴스
     */
    fun setRenderingViewModel(viewModel: RenderingViewModel) {
        renderingViewModel = viewModel
    }

    // 문서 상태
    private val _document = MutableStateFlow(textEditorEngine.getCursorPosition().section.parentDocument ?: Document())
    val document: StateFlow<Document> = _document.asStateFlow()

    /**
     * 문서 상태 업데이트 (DOCUNOTE-64 Stage 1)
     *
     * DocumentManager에서 문서가 변경되었을 때 호출됩니다.
     * Factory에서 설정한 콜백을 통해 호출됩니다.
     *
     * @param document 새로운 Document 객체
     */
    internal fun updateDocument(document: Document) {
        _document.value = document
    }

    // 커서 위치 상태 (내부용 - CursorPosition)
    private val _cursorPosition = MutableStateFlow<CursorPosition?>(null)

    // DOCUNOTE-64 Stage 8-1: selectionStateFlow는 ParagraphViewModel로 마이그레이션됨
    // 하위 호환성을 위해 유지하지만, 새 코드는 paragraphViewModel.selectionStateFlow 사용 권장
    @Deprecated(
        message = "Use paragraphViewModel.selectionStateFlow instead",
        replaceWith = ReplaceWith("paragraphViewModel.selectionStateFlow"),
        level = DeprecationLevel.WARNING
    )
    val selectionStateFlow: StateFlow<com.starpiece.docunote.ui.selection.SelectionState>
        get() = (selectionManager as? SelectionManagerImpl)?.selectionState
            ?: MutableStateFlow(com.starpiece.docunote.ui.selection.SelectionState.None).asStateFlow()

    // DOCUNOTE-64 Stage 8-1: clipboardEvent는 ParagraphViewModel로 마이그레이션됨
    // 하위 호환성을 위해 유지하지만, 새 코드는 paragraphViewModel.clipboardEvent 사용 권장
    @Deprecated(
        message = "Use paragraphViewModel.clipboardEvent instead",
        replaceWith = ReplaceWith("paragraphViewModel.clipboardEvent"),
        level = DeprecationLevel.WARNING
    )
    private val _clipboardEvent = MutableSharedFlow<ClipboardEvent>()

    @Deprecated(
        message = "Use paragraphViewModel.clipboardEvent instead",
        replaceWith = ReplaceWith("paragraphViewModel.clipboardEvent"),
        level = DeprecationLevel.WARNING
    )
    val clipboardEvent: SharedFlow<ClipboardEvent> = _clipboardEvent.asSharedFlow()

    // 통합 ViewState (개별 StateFlow → 단일 ViewState)
    private val _viewState = MutableStateFlow(
        EditorViewState(
            renderVersion = 0,
            currentFormat = SimpleTextFormat(),
            currentAlignment = TextAlignment.LEFT,
            cursorPosition = null,
            composingText = ""
        )
    )
    val viewState: StateFlow<EditorViewState> = _viewState.asStateFlow()

    /**
     * ViewState 업데이트 헬퍼 메서드
     *
     * StateFlow.update {}를 사용하여 불필요한 상태 복사 방지
     */
    internal fun updateViewState(block: EditorViewState.() -> EditorViewState) {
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
        // DOCUNOTE-64 Stage 1: DocumentManager로 위임
        _documentManager.createNewDocument()
        updateCursorPosition()
        viewModelScope.launch {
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
        // DOCUNOTE-64 Stage 1: DocumentManager로 위임
        _documentManager.saveDocument(path)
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
        // DOCUNOTE-64 Stage 1: DocumentManager로 위임
        _documentManager.loadDocument(path)
        updateCursorPosition()
        viewModelScope.launch {
            updateViewState {
                copy(renderVersion = renderVersion + 1)
            }
        }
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
        // DOCUNOTE-64 Stage 1: DocumentManager로 위임
        return _documentManager.saveDocumentToUri(uri, context)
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
        // DOCUNOTE-64 Stage 1: DocumentManager로 위임
        val result = _documentManager.loadDocumentFromUri(uri, context)
        if (result.isSuccess) {
            updateCursorPosition()
            viewModelScope.launch {
                updateViewState {
                    copy(renderVersion = renderVersion + 1)
                }
            }
        }
        return result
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
    fun setInputHandlerManager(manager: com.starpiece.docunote.presentation.input.InputHandlerManager) {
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
     * 텍스트 입력 (DOCUNOTE-64 Stage 3: TextInputViewModel로 위임)
     *
     * @param text 삽입할 텍스트
     */
    fun insertText(text: String) = _textInputViewModel.insertText(text)

    /**
     * 텍스트 삭제 (Backspace) (DOCUNOTE-64 Stage 3: TextInputViewModel로 위임)
     *
     * @param direction 삭제 방향 (기본값: BACKWARD)
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD) = _textInputViewModel.deleteText(direction)

    /**
     * 커서 뒤 텍스트 삭제 (Delete 키) (DOCUNOTE-64 Stage 3: TextInputViewModel로 위임)
     */
    fun deleteForward() = _textInputViewModel.deleteForward()

    /**
     * 화면 터치로 커서 위치 설정 (DOCUNOTE-64 Stage 2: CursorViewModel로 위임)
     *
     * @param screenX 화면 X 좌표 (픽셀)
     * @param screenY 화면 Y 좌표 (픽셀)
     * @param viewportState 현재 viewport 상태
     */
    fun setCursorByScreenTouch(screenX: Float, screenY: Float, viewportState: ViewportState) =
        _cursorViewModel.setCursorByScreenTouch(screenX, screenY, viewportState)

    /**
     * 커서를 왼쪽으로 한 문자 이동 (DOCUNOTE-64 Stage 2: CursorViewModel로 위임)
     */
    fun moveCursorLeft() = _cursorViewModel.moveCursorLeft()

    /**
     * 커서를 오른쪽으로 한 문자 이동 (DOCUNOTE-64 Stage 2: CursorViewModel로 위임)
     */
    fun moveCursorRight() = _cursorViewModel.moveCursorRight()

    /**
     * 커서를 위로 한 줄 이동 (DOCUNOTE-64 Stage 2: CursorViewModel로 위임)
     *
     * MVP Phase 1 간단한 구현:
     * - 이전 Paragraph의 맨 앞(offset=0)으로 이동
     * - 한 Paragraph = 한 줄로 간주
     * - 첫 줄이면 이동하지 않음
     *
     * Phase 2: X 좌표 유지하며 정확한 위치로 이동
     */
    fun moveCursorUp() = _cursorViewModel.moveCursorUp()

    /**
     * 커서를 아래로 한 줄 이동 (DOCUNOTE-64 Stage 2: CursorViewModel로 위임)
     *
     * MVP Phase 1 간단한 구현:
     * - 다음 Paragraph의 맨 앞(offset=0)으로 이동
     * - 한 Paragraph = 한 줄로 간주
     * - 마지막 줄이면 이동하지 않음
     *
     * Phase 2: X 좌표 유지하며 정확한 위치로 이동
     */
    fun moveCursorDown() = _cursorViewModel.moveCursorDown()

    /**
     * 커서를 문서 끝으로 이동 (DOCUNOTE-88 Stage 4: CursorViewModel로 위임)
     */
    fun moveCursorToEnd() = _cursorViewModel.moveCursorToEnd()

    /**
     * 서식 적용
     *
     * MVP Phase 1: 다음 입력에만 적용
     * Phase 2: 선택 영역에 적용
     *
     * @param format 적용할 서식
     */
    /**
     * 서식 적용 (DOCUNOTE-64 Stage 4: FormattingViewModel로 위임)
     */
    fun applyFormat(format: SimpleTextFormat) = _formattingViewModel.applyFormat(format)

    /**
     * Bold 토글 (DOCUNOTE-64 Stage 4: FormattingViewModel로 위임)
     */
    fun toggleBold() = _formattingViewModel.toggleBold()

    /**
     * Italic 토글 (DOCUNOTE-64 Stage 4: FormattingViewModel로 위임)
     */
    fun toggleItalic() = _formattingViewModel.toggleItalic()

    /**
     * Underline 토글 (DOCUNOTE-64 Stage 4: FormattingViewModel로 위임)
     */
    fun toggleUnderline() = _formattingViewModel.toggleUnderline()

    /**
     * 폰트 크기 설정 (DOCUNOTE-64 Stage 4: FormattingViewModel로 위임)
     *
     * @param fontSize 폰트 크기
     */
    fun setFontSize(fontSize: FontSize) = _formattingViewModel.setFontSize(fontSize)

    /**
     * 폰트 패밀리 설정 (DOCUNOTE-64 Stage 4: FormattingViewModel로 위임)
     *
     * @param fontFamily 폰트 패밀리
     */
    fun setFontFamily(fontFamily: FontFamily) = _formattingViewModel.setFontFamily(fontFamily)

    /**
     * 정렬 적용 (DOCUNOTE-64 Stage 5: ParagraphViewModel로 위임)
     *
     * 단락 수준의 정렬 속성을 변경합니다.
     * Stage 4에서 FormattingViewModel로 이동 → Stage 5에서 ParagraphViewModel로 재이동
     *
     * MVP Phase 1: 현재 커서가 있는 Paragraph의 정렬 변경
     * Phase 2: 선택된 여러 Paragraph에 적용
     *
     * @param alignment 정렬 방식
     */
    fun applyAlignment(alignment: TextAlignment) = _paragraphViewModel.applyAlignment(alignment)

    /**
     * 새 단락 생성 (Enter 키 처리) (DOCUNOTE-64 Stage 3: TextInputViewModel로 위임)
     */
    fun createNewParagraph() = _textInputViewModel.createNewParagraph()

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

    // ===== DOCUNOTE-70 Phase 1-2: Facade 메서드 추가 (Law of Demeter 준수) =====

    /**
     * 현재 Document 조회 (Facade 메서드)
     *
     * DOCUNOTE-70 Phase 1-2: Law of Demeter 준수
     * - View가 textEditorEngine에 직접 접근하지 않도록 Facade 제공
     * - 2-depth chaining 제거: vm.textEditorEngine.getDocument() → vm.getDocument()
     *
     * @return 현재 Document 인스턴스
     */
    fun getDocument(): Document {
        return textEditorEngine.getDocument()
    }

    /**
     * 현재 선택 영역 조회 (Facade 메서드)
     *
     * DOCUNOTE-70 Phase 1-2: Law of Demeter 준수
     * - View가 selectionManager에 직접 접근하지 않도록 Facade 제공
     * - 2-depth chaining 제거: vm.selectionManager.getSelection() → vm.getCurrentSelection()
     *
     * Phase 6: State Machine API (deprecated wrapper)
     * - 하위 호환성 유지를 위한 deprecated 메서드
     * - 새 코드는 selectionStateFlow 사용 권장
     *
     * @return 현재 선택 영역 (Selection) 또는 null
     */
    @Suppress("DEPRECATION")
    fun getCurrentSelection(): SelectionInfo? {
        return selectionManager.getSelection()
    }

    /**
     * 현재 커서 위치 조회 (Facade 메서드)
     *
     * DOCUNOTE-70 Phase 1-2: Law of Demeter 준수
     * - Renderer가 textEditorEngine에 직접 접근하지 않도록 Facade 제공
     * - 2-depth chaining 제거: vm.textEditorEngine.getCursorPosition() → vm.getCursorPosition()
     *
     * @return 현재 커서 위치 (CursorPosition)
     */
    fun getCursorPosition(): CursorPosition {
        return textEditorEngine.getCursorPosition()
    }

    /**
     * 현재 커서 위치 업데이트 (DOCUNOTE-64 Stage 2: internal로 변경 - CursorViewModel 콜백용)
     */
    internal fun updateCursorPosition() {
        val position = textEditorEngine.getCursorPosition()
        _cursorPosition.value = position
        cursorManager.updatePosition(position)

        // DOCUNOTE-90: 가설 C 검증 - insertText 직후 paragraph.runs 상태
        if (BuildConfig.DEBUG) {
            Log.d("UPDATE_CURSOR", "[updateCursorPosition] paragraph.id=${position.paragraph.id}, runs=${position.paragraph.runs.map { it.text }}, runs.size=${position.paragraph.runs.size}")
        }

        // Phase 1.5: CursorPosition (Paragraph 기반) → DocumentPosition (Run 기반) 변환
        val (run, runOffset) = position.paragraph.mapToRun(position.offset)
        val documentPosition = DocumentPosition(
            section = position.section,
            paragraph = position.paragraph,
            run = run,
            offset = runOffset
        )

        // DOCUNOTE-90: 가설 C 검증 - DocumentPosition 생성 후 상태
        if (BuildConfig.DEBUG) {
            Log.d("UPDATE_CURSOR", "[DocumentPosition created] paragraph.id=${documentPosition.paragraph.id}, run.text='${documentPosition.run?.text}', runs=${documentPosition.paragraph.runs.map { it.text }}")
        }

        if (BuildConfig.DEBUG) {
            Log.d("CursorDebug", """
                ===== updateCursorPosition() 호출 =====
                position: $documentPosition
                position.run: ${documentPosition.run}
                position.offset: ${documentPosition.offset}
                ========================================
            """.trimIndent())
        }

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
    @Deprecated(
        message = "Use RenderingViewModel.setPenConfig instead",
        replaceWith = ReplaceWith("renderingViewModel.setPenConfig(config)"),
        level = DeprecationLevel.WARNING
    )
    fun setPenConfig(config: PenConfig) {
        strokeEngine.setPenConfig(config)
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Pen config changed: penType=${config.penType}, color=${config.color}, width=${config.baseWidth}")
        }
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
    @Deprecated(
        message = "Use RenderingViewModel.setStylusOnlyMode instead",
        replaceWith = ReplaceWith("renderingViewModel.setStylusOnlyMode(enabled)"),
        level = DeprecationLevel.WARNING
    )
    fun setStylusOnlyMode(enabled: Boolean) {
        updateViewState {
            copy(stylusOnlyMode = enabled)
        }
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Stylus only mode: $enabled")
        }
    }

    /**
     * 현재 스타일러스 모드 조회
     *
     * @return true: 스타일러스 전용, false: 혼합 모드
     */
    @Deprecated(
        message = "Use RenderingViewModel.getStylusOnlyMode instead",
        replaceWith = ReplaceWith("renderingViewModel.getStylusOnlyMode()"),
        level = DeprecationLevel.WARNING
    )
    fun getStylusOnlyMode(): Boolean {
        return _viewState.value.stylusOnlyMode
    }

    /**
     * 렌더링 트리거
     *
     * HandwritingInputHandler에서 실시간 렌더링을 요청할 때 호출됩니다.
     * ViewState의 renderVersion을 증가시켜 MainEditorView가 invalidate()하도록 합니다.
     */
    @Deprecated(
        message = "Use RenderingViewModel.triggerRender instead",
        replaceWith = ReplaceWith("renderingViewModel.triggerRender()"),
        level = DeprecationLevel.WARNING
    )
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
                        // DOCUNOTE-90: calculateSelectionBounds()로 실제 bounds 계산 후 transitionToRange() 직접 호출
                        val bounds = calculateSelectionBounds(
                            paragraph = result.paragraph,
                            startOffset = wordBounds.start,
                            endOffset = wordBounds.end
                        )
                        (selectionManager as? SelectionManagerImpl)?.transitionToRange(
                            paragraph = result.paragraph,
                            start = wordBounds.start,
                            end = wordBounds.end,
                            bounds = bounds
                        )

                        // 5. 선택 상태 업데이트 - Phase 5: State Machine이 자동 관리

                        // 6. 화면 갱신
                        triggerRender()

                        if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Selection started: word='${result.paragraph.getText().substring(wordBounds.start, wordBounds.end)}', bounds=[${wordBounds.start}, ${wordBounds.end}), original offset=$paragraphOffset")
                        }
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
                                // DOCUNOTE-90: calculateSelectionBounds()로 실제 bounds 계산 후 transitionToRange() 직접 호출
                                val bounds = calculateSelectionBounds(
                                    paragraph = firstParagraph,
                                    startOffset = 0,
                                    endOffset = 0
                                )
                                (selectionManager as? SelectionManagerImpl)?.transitionToRange(
                                    paragraph = firstParagraph,
                                    start = 0,
                                    end = 0,
                                    bounds = bounds
                                )
                                // Phase 5: State Machine이 자동 관리
                                triggerRender()
                                if (BuildConfig.DEBUG) {
                                Log.d(TAG, "Fallback: started selection at first paragraph")
                                }
                            }
                        }
                    }

                    is com.starpiece.docunote.domain.layout.HitTestResult.NoRunFound -> {
                        Log.w(TAG, "Cannot start selection: no run found in paragraph ${result.paragraph.id}")
                        // Fallback: Paragraph 끝으로 선택
                        val paragraphLength = result.paragraph.runs.sumOf { it.text.length }
                        // DOCUNOTE-90: calculateSelectionBounds()로 실제 bounds 계산 후 transitionToRange() 직접 호출
                        val bounds = calculateSelectionBounds(
                            paragraph = result.paragraph,
                            startOffset = paragraphLength,
                            endOffset = paragraphLength
                        )
                        (selectionManager as? SelectionManagerImpl)?.transitionToRange(
                            paragraph = result.paragraph,
                            start = paragraphLength,
                            end = paragraphLength,
                            bounds = bounds
                        )
                        // Phase 5: State Machine이 자동 관리
                        triggerRender()
                        if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Fallback: started selection at paragraph end (offset=$paragraphLength)")
                        }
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
            // Stage 21: 성능 측정 시작
            val startTime = System.nanoTime()

            try {
                // 1. 현재 선택 영역 조회 (Phase 6: State Machine via deprecated wrapper)
                @Suppress("DEPRECATION")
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
                            if (BuildConfig.DEBUG) {
                                Log.d(TAG, "updateSelection: No position change detected - preserving selection " +
                                    "[paragraph=${result.paragraph.id}, offset=$paragraphOffset]")
                            }
                            return@launch
                        }

                        // 5. start/end offset 정렬
                        val newStart = minOf(currentSelection.startOffset, paragraphOffset)
                        val newEnd = maxOf(currentSelection.startOffset, paragraphOffset)

                        // 6. 실제 bounds 계산 (Stage 21 helper)
                        val bounds = calculateSelectionBounds(
                            currentSelection.paragraph,
                            newStart,
                            newEnd
                        )

                        // 7. 선택 영역 업데이트 with 실제 bounds (Stage 23)
                        // transitionToRange는 SelectionManagerImpl에만 존재 (인터페이스 미포함)
                        (selectionManager as? SelectionManagerImpl)?.transitionToRange(
                            currentSelection.paragraph,
                            newStart,
                            newEnd,
                            bounds
                        )

                        // 8. 화면 갱신
                        triggerRender()

                        if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Selection updated to offset $paragraphOffset (run='${result.run?.text}')")
                        }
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

                // Stage 21: 성능 측정 종료
                val elapsedMs = (System.nanoTime() - startTime) / 1_000_000.0
                if (BuildConfig.DEBUG) {
                    if (elapsedMs > 16.0) { // 60fps 기준 16ms 초과 시 경고
                        Log.w(TAG, "[Stage 21] updateSelection SLOW: ${elapsedMs}ms (>16ms threshold)")
                    } else {
                        Log.d(TAG, "[Stage 21] updateSelection: ${elapsedMs}ms")
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Failed to update selection", e)

                // Stage 21: 예외 발생 시에도 시간 측정 (디버깅용)
                val elapsedMs = (System.nanoTime() - startTime) / 1_000_000.0
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "[Stage 21] updateSelection failed after ${elapsedMs}ms", e)
                }
            }
        }
    }

    /**
     * 선택 영역 해제
     *
     * 선택 모드 종료 시 호출됩니다.
     * 선택 영역을 제거하고 화면을 갱신합니다.
     *
     * Phase 6: State Machine API 사용 (transitionToNone)
     */
    fun clearSelection() {
        viewModelScope.launch {
            try {
                // 1. SelectionManager 선택 해제 (Phase 6: State Machine via deprecated wrapper)
                @Suppress("DEPRECATION")
                selectionManager.clearSelection()

                // 2. 선택 상태 초기화 - Phase 6: State Machine이 자동 관리

                // 3. 화면 갱신
                triggerRender()

                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Selection cleared")
                }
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
                    // Phase 5: State Machine이 자동 관리
                    updateCursorPosition()
                    triggerRender()
                    success = true
                    if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Selection deleted")
                    }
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
                // Phase 5: State Machine이 자동 관리
                updateCursorPosition()
                triggerRender()
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Text pasted: $text")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to paste text", e)
            }
        }
    }

    /**
     * Clipboard 복사 요청 (DOCUNOTE-33 Phase 1, Stage 8-1)
     *
     * ClipboardEvent.Copy 이벤트를 발행하여 Activity에서 ClipboardManager를 통해
     * 실제 복사를 수행하도록 요청합니다.
     *
     * @deprecated Use paragraphViewModel.requestCopy() instead (DOCUNOTE-64 Stage 8-1)
     *
     * 사용 예시:
     * ```kotlin
     * // MainEditorView Context Menu
     * paragraphViewModel.requestCopy()  // 권장
     * ```
     */
    @Deprecated(
        message = "Use paragraphViewModel.requestCopy() instead",
        replaceWith = ReplaceWith("paragraphViewModel.requestCopy()"),
        level = DeprecationLevel.WARNING
    )
    fun requestCopy() {
        viewModelScope.launch {
            _clipboardEvent.emit(ClipboardEvent.Copy)
        }
    }

    /**
     * Clipboard 붙여넣기 요청 (DOCUNOTE-33 Phase 1, Stage 8-1)
     *
     * ClipboardEvent.Paste 이벤트를 발행하여 Activity에서 ClipboardManager를 통해
     * 텍스트를 가져와 pasteAtSelection()을 호출하도록 요청합니다.
     *
     * @deprecated Use paragraphViewModel.requestPaste() instead (DOCUNOTE-64 Stage 8-1)
     *
     * 사용 예시:
     * ```kotlin
     * // MainEditorView Context Menu
     * paragraphViewModel.requestPaste()  // 권장
     * ```
     */
    @Deprecated(
        message = "Use paragraphViewModel.requestPaste() instead",
        replaceWith = ReplaceWith("paragraphViewModel.requestPaste()"),
        level = DeprecationLevel.WARNING
    )
    fun requestPaste() {
        viewModelScope.launch {
            _clipboardEvent.emit(ClipboardEvent.Paste)
        }
    }

    /**
     * 선택 영역 삭제 요청 (DOCUNOTE-33 Phase 1, Stage 8-1)
     *
     * ClipboardEvent.Delete 이벤트를 발행하여 Activity에서 Toast를 표시하도록 요청합니다.
     * 실제 삭제는 deleteSelection()에서 이미 수행됩니다.
     *
     * @deprecated Use paragraphViewModel.requestDelete() instead (DOCUNOTE-64 Stage 8-1)
     *
     * 사용 예시:
     * ```kotlin
     * // MainEditorView Context Menu
     * paragraphViewModel.requestDelete()  // 권장
     * ```
     */
    @Deprecated(
        message = "Use paragraphViewModel.requestDelete() instead",
        replaceWith = ReplaceWith("paragraphViewModel.requestDelete()"),
        level = DeprecationLevel.WARNING
    )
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
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "hasSelection (ViewModel): $result")
        }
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
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "showContextMenu() called with anchorView=$anchorView")
        }
        viewModelScope.launch {
            try {
                // 1. 선택 영역 bounds 가져오기
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: calling selectionManager.getSelectionBounds()")
                }
                val selectionBoundsEMU = selectionManager.getSelectionBounds()
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: selectionBoundsEMU=$selectionBoundsEMU")
                }
                if (selectionBoundsEMU == null) {
                    Log.w(TAG, "showContextMenu: No selection bounds available")
                    return@launch
                }

                // 2. 문서 좌표(EMU) → 화면 좌표(픽셀) 변환
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: converting EMU bounds to screen coordinates")
                }
                val selectionBoundsScreen = positionCalculator.documentToScreenRect(selectionBoundsEMU)
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: selectionBoundsScreen=$selectionBoundsScreen")
                }

                // 3. 메뉴 항목 생성
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: building menu items")
                }
                val menuItems = buildMenuItems()
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: menuItems count=${menuItems.size}")
                }

                // 4. Context Menu 표시
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: calling contextMenuManager.showContextMenu()")
                }
                contextMenuManager.showContextMenu(
                    anchor = anchorView,
                    x = selectionBoundsScreen.centerX,
                    y = selectionBoundsScreen.centerY,
                    selectionBounds = selectionBoundsScreen.toAndroidRectF(),
                    menuItems = menuItems,
                    onAction = { action -> handleMenuAction(action) }
                )

                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu displayed at bounds=$selectionBoundsScreen")
                }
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
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu: Copy action executed")
                }
            }
            is com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Paste -> {
                requestPaste()
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu: Paste action executed")
                }
            }
            is com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Delete -> {
                requestDelete()
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu: Delete action executed")
                }
            }
            is com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.ApplyFormat -> {
                // Phase 4+: 서식 적용 구현
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Context Menu: ApplyFormat action not implemented yet")
                }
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
    /**
     * 선택 영역에 서식 적용 (DOCUNOTE-64 Stage 4: FormattingViewModel로 위임)
     */
    fun applyFormatToSelection(format: SimpleTextFormat) = _formattingViewModel.applyFormatToSelection(format)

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
            if (BuildConfig.DEBUG) {
            Log.d(TAG, "findWordBoundaries: empty paragraph")
            }
            return WordBounds(0, 0)
        }

        // Edge case: offset out of bounds
        if (offset < 0) {
            Log.w(TAG, "findWordBoundaries: negative offset $offset")
            return WordBounds(0, 0)
        }

        // Edge case: offset at or beyond text end
        if (offset >= text.length) {
            if (BuildConfig.DEBUG) {
            Log.d(TAG, "findWordBoundaries: offset $offset at/beyond end (length=${text.length})")
            }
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
            if (BuildConfig.DEBUG) {
            Log.d(TAG, "findWordBoundaries: on non-word character at $offset")
            }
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

        if (BuildConfig.DEBUG) {
        Log.d(TAG, "findWordBoundaries: offset=$offset, word='${text.substring(start, end)}', bounds=[$start, $end)")
        }
        return WordBounds(start, end)
    }

    /**
     * 문자가 단어를 구성하는 문자인지 확인합니다 (DOCUNOTE-33 Phase 1)
     *
     * 단어 문자: 알파벳, 숫자, 언더스코어, 한글 등 (Char.isLetterOrDigit)
     *
     * CJK 처리 검증 완료 (DOCUNOTE-88 Stage 24):
     * - Kotlin의 Char.isLetterOrDigit()는 Unicode 카테고리 기반으로 동작
     * - Hangul syllables (U+AC00-U+D7AF): Letter 카테고리 → true 반환 ✓
     * - CJK punctuation (U+3000-U+303F): Punctuation 카테고리 → false 반환 ✓
     * - Fullwidth punctuation (U+FF00-U+FFEF): Punctuation 카테고리 → false 반환 ✓
     * - CJK space (U+3000): Separator 카테고리 → false 반환 ✓
     *
     * 현재 구현으로 CJK 단어 경계를 정확히 인식합니다.
     * 추가 CJK 처리 로직 불필요.
     *
     * @param char 확인할 문자
     * @return 단어 문자 여부 (알파벳, 숫자, 언더스코어, 한글 등)
     */
    private fun isWordCharacter(char: Char): Boolean {
        return char.isLetterOrDigit() || char == '_'
    }

    // ===== DOCUNOTE-58 Phase 2: State Machine 이벤트 핸들러 =====

    /**
     * Tap 이벤트 처리 (DOCUNOTE-63 Stage 3: SSoT 재설계)
     *
     * 간소화된 2단계 처리:
     * 1. 선택 해제 (항상 None으로)
     * 2. 커서 이동 (TextEditorEngine SSoT 업데이트)
     *
     * @param tapOffset 터치 위치 (화면 좌표)
     */
    fun handleTap(tapOffset: android.graphics.PointF) {
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleTap() called at ($tapOffset)")
        }

        // 1. Clear selection (항상 None으로)
        selectionManager.clearSelection()
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Selection cleared")
        }

        // 2. Hit test로 tap 위치 찾기
        val viewportState = createCurrentViewportState()
        val hitResult = positionCalculator.hitTest(tapOffset.x, tapOffset.y, viewportState)

        when (hitResult) {
            is HitTestResult.Success -> {
                // 3. Move cursor via TextEditorEngine (SSoT 업데이트)
                val position = hitResult.toDocumentPositionOrNull()
                if (position != null) {
                    textEditorEngine.setCursorPosition(position)
                    if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Cursor moved to paragraph=${hitResult.paragraph.id}, offset=${hitResult.localOffset}")
                    }
                } else {
                    Log.w(TAG, "Failed to convert hit result to DocumentPosition")
                }
            }
            is HitTestResult.OutOfBounds -> {
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Tap out of bounds at ${hitResult.clickedPoint}, ignoring")
                }
            }
            is HitTestResult.NoParagraphFound -> {
                Log.w(TAG, "No paragraph found at tap position")
            }
            is HitTestResult.NoRunFound -> {
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "No run found, cursor remains at current position")
                }
            }
        }

        // 4. Request redraw
        updateViewState { copy(renderVersion = renderVersion + 1) }
    }

    /**
     * Long Press 이벤트 처리: 텍스트 선택 (단어 단위) (DOCUNOTE-63 Phase 1)
     *
     * 워크플로우:
     * 1. Hit test로 paragraph 찾기 (Paragraph 정보 보존)
     * 2. 단어 경계 계산
     * 3. 빈 paragraph 검증 (UI 정책: empty paragraph는 context menu 표시 안 함)
     * 4. Selection bounds 계산 (LayoutEngine + PositionCalculator 위임)
     * 5. Range 상태로 전이
     *
     * @param pressOffset 터치 위치 (화면 좌표)
     */
    fun handleStateMachineLongPress(pressOffset: android.graphics.PointF) {
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleStateMachineLongPress() called at ($pressOffset)")
        }

        // 1. ✅ Hit test (paragraph 정보 보존)
        val hitContext = hitTestAtScreenPosition(pressOffset)
        if (hitContext == null) {
            Log.w(TAG, "handleStateMachineLongPress: hitTest failed")
            return
        }

        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Hit test success: paragraph=${hitContext.paragraph.id}, offset=${hitContext.offset}")
        }

        // 2. 단어 경계 계산
        val wordRange = findWordBoundaries(hitContext.paragraph, hitContext.offset)
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Word range: [${wordRange.start}, ${wordRange.end})")
        }

        // 3. ✅ UI 정책: 빈 paragraph long press는 context menu 표시 안 함
        if (wordRange.start == wordRange.end) {
            if (BuildConfig.DEBUG) {
            Log.d(TAG, "Long press on empty paragraph, no context menu (UI policy)")
            }
            return
        }

        // 4. ✅ Selection bounds 계산 (hitTest의 paragraph 사용)
        val selectionBounds = getSelectionBounds(
            paragraph = hitContext.paragraph,
            start = wordRange.start,
            end = wordRange.end
        )
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Selection bounds: $selectionBounds")
        }

        // 5. Range 상태로 전이
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Transition: Any → Range (paragraph=${hitContext.paragraph.id})")
        }
        (selectionManager as? SelectionManagerImpl)?.transitionToRange(
            paragraph = hitContext.paragraph,  // ✅ 동일한 paragraph 사용
            start = wordRange.start,
            end = wordRange.end,
            bounds = selectionBounds
        )
    }

    /**
     * Handle Drag Start 이벤트 처리 (DOCUNOTE-63 Stage 3: SSoT 재설계)
     *
     * - Range → Hidden: Menu를 숨기되 Range 정보 보존
     * - None → Hidden: 새 Range 선택 시작
     *
     * @param dragStartOffset 드래그 시작 위치 (화면 좌표, Optional)
     */
    fun handleDragStart(dragStartOffset: android.graphics.PointF? = null) {
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleDragStart() called at ($dragStartOffset)")
        }

        val currentState = selectionStateFlow.value
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Current state: $currentState")
        }

        when (currentState) {
            is com.starpiece.docunote.ui.selection.SelectionState.None -> {
                // None → Hidden: 새 Range 선택 시작
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Transition: None → Hidden (new selection)")
                }
                (selectionManager as? SelectionManagerImpl)?.transitionToHidden(preserveRange = null)
            }
            is com.starpiece.docunote.ui.selection.SelectionState.Range -> {
                // Range → Hidden (previousRange 보존)
                if (BuildConfig.DEBUG) {
                Log.d(TAG, "Transition: Range → Hidden")
                }
                (selectionManager as? SelectionManagerImpl)?.transitionToHidden(preserveRange = currentState)
            }
            else -> {
                // Hidden 상태에서는 무시
                Log.w(TAG, "handleDragStart called in ${currentState::class.simpleName} state")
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
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleStateMachineDragUpdate() called with newStart=$newStart, newEnd=$newEnd")
        }

        val currentState = selectionStateFlow.value

        if (currentState is com.starpiece.docunote.ui.selection.SelectionState.Hidden) {
            // Hidden 상태 유지하면서 previousRange 업데이트
            val paragraph = cursorManager.getPosition()?.paragraph
            if (paragraph == null) {
                Log.w(TAG, "handleStateMachineDragUpdate: paragraph is null")
                return
            }

            val newBounds = getSelectionBounds(paragraph, newStart, newEnd)
            val updatedRange = com.starpiece.docunote.ui.selection.SelectionState.Range(newStart, newEnd, newBounds)

            if (BuildConfig.DEBUG) {
            Log.d(TAG, "Updating Hidden state with new range: [${newStart}, ${newEnd})")
            }
            (selectionManager as? SelectionManagerImpl)?.transitionToHidden(preserveRange = updatedRange)
        } else {
            Log.w(TAG, "handleStateMachineDragUpdate called in non-Hidden state")
        }
    }

    /**
     * Handle Drag End 이벤트 처리 (DOCUNOTE-63 Stage 3: SSoT 재설계)
     *
     * - Hidden → Range (start != end): 선택 영역 설정
     * - Hidden → None (start == end): 선택 해제 + 커서 이동
     *
     * @param finalStart 최종 Selection 시작 offset
     * @param finalEnd 최종 Selection 끝 offset
     */
    fun handleDragEnd(finalStart: Int, finalEnd: Int) {
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleDragEnd() called with finalStart=$finalStart, finalEnd=$finalEnd")
        }

        val currentState = selectionStateFlow.value

        if (currentState is com.starpiece.docunote.ui.selection.SelectionState.Hidden) {
            // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 가져오기
            val paragraph = cursorManager.getPosition()?.paragraph
            if (paragraph == null) {
                Log.w(TAG, "handleDragEnd: paragraph is null, cannot transition")
                return
            }

            // 최종 Selection bounds 계산
            val finalBounds = getSelectionBounds(paragraph, finalStart, finalEnd)

            // Hidden → Range/None 전이 (SSoT 재설계)
            if (BuildConfig.DEBUG) {
            Log.d(TAG, "Transition: Hidden → Range/None (paragraph=${paragraph.id})")
            }
            (selectionManager as? SelectionManagerImpl)?.transitionFromHidden(
                paragraph = paragraph,
                finalStart = finalStart,
                finalEnd = finalEnd,
                bounds = finalBounds
            )

            // finalStart == finalEnd 시 커서 이동 (SSoT)
            if (finalStart == finalEnd) {
                val section = textEditorEngine.getDocument().sections.find { section ->
                    section.paragraphs.contains(paragraph)
                }
                if (section != null) {
                    val run = paragraph.runs.filterIsInstance<Run>().firstOrNull()
                    val position = DocumentPosition(
                        section = section,
                        paragraph = paragraph,
                        run = run,
                        offset = finalStart
                    )
                    textEditorEngine.setCursorPosition(position)
                    if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Cursor moved to offset=$finalStart (SSoT update)")
                    }
                }
            }
        } else {
            Log.w(TAG, "handleDragEnd called in non-Hidden state")
        }
    }

    /**
     * Scroll Start 이벤트 처리: Menu 숨김 (DOCUNOTE-58 Phase 2)
     *
     * Range → Hidden
     */
    fun handleStateMachineScrollStart() {
        // viewModelScope는 사용하지 않음 (동기 호출)
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleStateMachineScrollStart() called")
        }

        val currentState = selectionStateFlow.value

        if (currentState is com.starpiece.docunote.ui.selection.SelectionState.Range) {
            if (BuildConfig.DEBUG) {
            Log.d(TAG, "Transition: Range → Hidden (scroll)")
            }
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
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleStateMachineScrollEnd() called")
        }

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
            if (BuildConfig.DEBUG) {
            Log.d(TAG, "Transition: Hidden → Range (scroll end, paragraph=${paragraph.id})")
            }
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
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "handleStateMachineTextChange() called")
        }

        if (BuildConfig.DEBUG) {
        Log.d(TAG, "Transition: Any → None (text changed)")
        }
        (selectionManager as? SelectionManagerImpl)?.transitionToNone("Text changed")
    }

    // ===== DOCUNOTE-58 Phase 2: Helper 함수 (기존 Phase 1/1.5 로직 재사용) =====

    /**
     * 화면 좌표로 hit test 수행하여 문서 위치 찾기 (DOCUNOTE-63 Phase 1)
     *
     * PositionCalculator.hitTest()를 호출하여 터치 위치의 Paragraph/Section 정보를 획득합니다.
     * Paragraph 정보를 HitContext로 반환하여 후속 처리에서 일관된 참조를 보장합니다.
     *
     * 아키텍처 원칙:
     * - ViewModel은 오케스트레이션만 수행 (계산 로직은 PositionCalculator에 위임)
     * - Paragraph 정보 손실 방지 (HitContext로 보존)
     * - 명시적 실패 표현 (null 반환)
     *
     * @param screenPos 화면 터치 좌표 (픽셀)
     * @return HitContext (paragraph, section, offset) 또는 null (hit test 실패)
     */
    private fun hitTestAtScreenPosition(screenPos: android.graphics.PointF): HitContext? {
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "hitTestAtScreenPosition: screenPos=$screenPos")
        }

        try {
            val viewportState = createCurrentViewportState()
            val hitResult = positionCalculator.hitTest(screenPos.x, screenPos.y, viewportState)

            return when (hitResult) {
                is HitTestResult.Success -> {
                    // ✅ Paragraph 정보 보존
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Hit test SUCCESS: section=${hitResult.section.id}, " +
                                   "paragraph=${hitResult.paragraph.id}, offset=${hitResult.localOffset}")
                    }
                    HitContext(
                        paragraph = hitResult.paragraph,
                        section = hitResult.section,
                        offset = hitResult.localOffset
                    )
                }
                is HitTestResult.NoParagraphFound,
                is HitTestResult.NoRunFound,
                is HitTestResult.OutOfBounds -> {
                    Log.w(TAG, "Hit test failed: $hitResult")
                    null  // ✅ 명시적 실패 표현
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in hitTestAtScreenPosition", e)
            return null
        }
    }

    /**
     * ViewportState 생성 (DOCUNOTE-58 Phase 3.1 헬퍼)
     *
     * v1.0 단순 버전: 전체 화면 viewport, DPI만 설정
     * v2.0 (Phase 3.3): ViewportManager 연동하여 실제 줌/스크롤 사용
     *
     * Stage 17: TextGestureLayer에서 접근 가능하도록 public으로 변경
     *
     * @return ViewportState (viewport 및 DPI)
     */
    fun createCurrentViewportState(): ViewportState {
        // v1.0 단순 버전: 전체 화면 viewport
        // Phase 3.3에서 ViewportManager 구현 후 실제 값 사용
        val dpi = (positionCalculator as? PositionCalculatorImpl)?.getDPI() ?: 160f

        // 임시 viewport (실제 화면 크기는 MainEditorView에서 가져와야 하지만,
        // v1.0에서는 큰 값으로 설정하여 hitTest가 작동하도록 함)
        val viewport = android.graphics.Rect(0, 0, 10000, 10000)

        return ViewportState(
            viewport = com.starpiece.docunote.domain.layout.model.Rectangle2D.from(viewport),
            dpi = dpi
        )
    }

    /**
     * Gesture 처리용 ViewportState 생성 (Stage 17 헬퍼)
     *
     * createCurrentViewportState()의 별칭 메서드.
     * TextGestureLayer에서 가독성을 위해 사용.
     *
     * @return ViewportState (viewport 및 DPI)
     */
    fun createViewportStateForGesture(): ViewportState = createCurrentViewportState()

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
     * Selection 영역의 화면 좌표 bounds 계산 (DOCUNOTE-63 Phase 1)
     *
     * LayoutEngine에서 Run-level 정밀 bounds를 계산하고
     * PositionCalculator로 화면 좌표 변환을 위임합니다.
     *
     * 아키텍처 원칙:
     * - ViewModel은 오케스트레이션만 수행
     * - LayoutEngine: 레이아웃 계산 담당 (EMU bounds)
     * - PositionCalculator: 좌표 변환 담당 (EMU → Pixel)
     * - 수동 좌표 변환 제거 (Clean Architecture 준수)
     *
     * @param paragraph Selection이 속한 Paragraph (hitTest 결과)
     * @param start Selection 시작 offset
     * @param end Selection 끝 offset
     * @return Selection 영역의 화면 bounds (픽셀)
     */
    private fun getSelectionBounds(paragraph: Paragraph, start: Int, end: Int): android.graphics.RectF {
        if (BuildConfig.DEBUG) {
        Log.d(TAG, "getSelectionBounds: paragraph=${paragraph.id}, range=[$start, $end)")
        }

        try {
            // ✅ LayoutEngine에서 정밀 selection bounds 계산 (EMU)
            val selectionBoundsEMU = layoutEngine.getSelectionBounds(
                paragraph = paragraph,
                startOffset = start,
                endOffset = end
            )

            if (selectionBoundsEMU == null || selectionBoundsEMU.isEmpty()) {
                Log.w(TAG, "getSelectionBounds: invalid bounds from LayoutEngine, using fallback")
                return android.graphics.RectF(0f, 0f, 100f, 20f)
            }

            // ✅ PositionCalculator로 화면 좌표 변환 위임 (Rectangle2D 반환)
            val screenBounds = positionCalculator.documentToScreenRect(selectionBoundsEMU)

            if (BuildConfig.DEBUG) {
            Log.d(TAG, "getSelectionBounds: EMU=$selectionBoundsEMU → Screen=$screenBounds")
            }

            // ✅ Rectangle2D → RectF 변환
            return screenBounds.toAndroidRectF()

        } catch (e: Exception) {
            Log.e(TAG, "Error in getSelectionBounds", e)
            return android.graphics.RectF(0f, 0f, 100f, 20f)
        }
    }

    /**
     * 선택 영역의 화면 좌표 bounds를 계산합니다.
     *
     * LayoutEngine.getSelectionBounds()로 Run-level 정밀 계산을 시도하고,
     * 실패 시 getParagraphBounds()를 Fallback으로 사용합니다.
     *
     * 좌표계 변환 체인:
     * 1. RectEMU (문서 좌표, EMU 단위)
     * 2. Rectangle2D (화면 좌표, 픽셀 단위, Domain 타입)
     * 3. RectF (화면 좌표, Android 타입)
     *
     * @param paragraph 선택된 Paragraph
     * @param startOffset 시작 오프셋
     * @param endOffset 끝 오프셋
     * @return 화면 좌표 RectF
     */
    private fun calculateSelectionBounds(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int
    ): android.graphics.RectF {
        // 1. LayoutEngine에서 문서 좌표(RectEMU) 가져오기
        val rectEMU = layoutEngine.getSelectionBounds(paragraph, startOffset, endOffset)
            ?: layoutEngine.getParagraphBounds(paragraph)  // Fallback

        // 2. 문서 좌표 → 화면 좌표(Rectangle2D) 변환
        val rect2D = positionCalculator.documentToScreenRect(rectEMU)

        // 3. Rectangle2D → Android RectF 변환
        return rect2D.toAndroidRectF()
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
 * - InputHandlerManager를 ViewModel에 설정
 * - 순환 참조 방지 (ViewModel 먼저 생성 → InputHandlerManager 생성 → 연결)
 *
 * Phase 4:
 * - TextInputViewProvider 제거 (BasicTextField로 대체)
 * - InvisibleIMEEditText 삭제
 *
 * @property context Application Context (화면 밀도 계산용)
 * @property documentRepository 문서 저장소 (Domain Layer 인터페이스)
 */
class EditorViewModelFactory(
    private val context: Context,
    private val documentRepository: com.starpiece.docunote.domain.document.repository.DocumentRepository,
    private val editorView: android.view.View // DOCUNOTE-33 Phase 4: MainEditorView for Context Menu
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(EditorViewModel::class.java)) {
            // MVP Phase 1: 의존성 직접 생성 (DocumentRepository 제외)
            // Phase 2: DI 컨테이너에서 모든 의존성 주입

            // 빈 문서 생성
            val document = Document.createEmpty()

            // PositionCalculator 생성 (DOCUNOTE-70 Phase 0: Clean Architecture)
            val screenDensity = context.resources.displayMetrics.density

            // Phase 6 Iteration 2: 순환 의존성 제거
            // - PaintPool과 AndroidTextMeasurement는 DPI만 의존
            // - 명확한 의존성 그래프: dpi → paintPool → textMeasurement → positionCalculator

            // DPI 계산 (Android density는 160 DPI 기준 비율)
            val dpi = screenDensity * 160f

            // 의존성 순서대로 생성 (순환 없음)
            val paintPool = com.starpiece.docunote.presentation.layout.PaintPool(dpi)
            val textMeasurement: com.starpiece.docunote.domain.layout.ITextMeasurement =
                com.starpiece.docunote.presentation.layout.AndroidTextMeasurement(paintPool)
            val positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement)

            // TextRenderer 생성 (LayoutEngine에서 정밀 텍스트 폭 측정용)
            val textRenderer = com.starpiece.docunote.presentation.rendering.TextRenderer(dpi, paintPool)

            // DPI 추출 (DOCUNOTE-70 Step 4: LayoutEngine에 주입)
            val densityDpi = context.resources.displayMetrics.densityDpi.toFloat()

            // LayoutEngine 생성 (DOCUNOTE-58: TextRenderer 주입, DOCUNOTE-70: DPI 주입)
            val layoutEngine = LayoutEngineImpl(textRenderer, densityDpi)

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
            val handwritingRenderer = com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer(dpi)
            val renderingPipeline = RenderingPipeline(
                positionCalculator = positionCalculator,
                textRenderer = textRenderer,  // DOCUNOTE-69: TextRenderer 명시적 전달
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

            // DOCUNOTE-64 Stage 1: DocumentManager 생성
            // _document StateFlow를 업데이트하기 위한 콜백 준비 (나중에 ViewModel에서 설정)
            var documentChangedCallback: (Document) -> Unit = { }
            val documentManager = com.starpiece.docunote.presentation.manager.DocumentManager(
                textEditorEngine = textEditorEngine,
                documentRepository = documentRepository,
                layoutEngine = layoutEngine,
                onDocumentChanged = { document -> documentChangedCallback(document) }
            )

            // DOCUNOTE-64 Stage 2: CursorViewModel 생성
            // 콜백 준비 (나중에 ViewModel에서 설정)
            var cursorPositionUpdatedCallback: () -> Unit = { }
            var renderRequestedCallback: () -> Unit = { }
            var viewStateUpdatedCallback: () -> Unit = { }

            // viewModelScope는 나중에 ViewModel 생성 후 설정되므로 임시 람다로 전달
            lateinit var viewModel: EditorViewModel
            val cursorViewModel = CursorViewModel(
                textEditorEngine = textEditorEngine,
                cursorManager = cursorManager,
                positionCalculator = positionCalculator,
                viewModelScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main),
                onCursorPositionUpdated = { cursorPositionUpdatedCallback() },
                onRenderRequested = { renderRequestedCallback() }
            )

            // DOCUNOTE-64 Stage 3: TextInputViewModel 생성
            // Phase 3 Stage 4: onComposingTextUpdated 콜백 추가 (한글 입력 중 조합 표시)
            var composingTextUpdatedCallback: (String) -> Unit = { }
            val textInputViewModel = com.starpiece.docunote.presentation.viewmodel.TextInputViewModel(
                textEditorEngine = textEditorEngine,
                layoutEngine = layoutEngine,
                viewModelScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main),
                onCursorPositionUpdated = { cursorPositionUpdatedCallback() },
                onViewStateUpdated = { viewStateUpdatedCallback() },
                onComposingTextUpdated = { text -> composingTextUpdatedCallback(text) }
            )

            // DOCUNOTE-64 Stage 4: FormattingViewModel 생성
            var formattingViewStateUpdatedCallback: (SimpleTextFormat?, Boolean) -> Unit = { _, _ -> }
            val formattingViewModel = com.starpiece.docunote.presentation.viewmodel.FormattingViewModel(
                textEditorEngine = textEditorEngine,
                selectionManager = selectionManager,
                viewModelScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main),
                getCurrentFormat = { viewModel.viewState.value.currentFormat },
                onViewStateUpdated = { format, triggerRender ->
                    formattingViewStateUpdatedCallback(format, triggerRender)
                },
                onRenderRequested = { renderRequestedCallback() }
            )

            // DOCUNOTE-64 Stage 5, Stage 8-1: ParagraphViewModel 생성
            var paragraphViewStateUpdatedCallback: (TextAlignment?, Boolean) -> Unit = { _, _ -> }
            val paragraphViewModel = ParagraphViewModel(
                textEditorEngine = textEditorEngine,
                layoutEngine = layoutEngine,
                viewModelScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main),
                getCurrentAlignment = { viewModel.viewState.value.currentAlignment },
                onViewStateUpdated = { alignment, triggerRender ->
                    paragraphViewStateUpdatedCallback(alignment, triggerRender)
                },
                selectionManager = selectionManager  // Stage 8-1: SelectionManager 전달 (Fix: use local variable)
            )

            // ViewModel 생성 (inputHandlerManager 없이)
            viewModel = EditorViewModel(
                textEditorEngine = textEditorEngine,
                renderingPipeline = renderingPipeline,
                layoutEngine = layoutEngine,
                positionCalculator = positionCalculator,
                cursorManager = cursorManager,
                documentRepository = documentRepository,  // 외부에서 주입
                strokeEngine = strokeEngine,  // Phase 2+
                inputHandlerManager = null,  // 임시 null (순환 참조 방지)
                selectionManager = selectionManager,  // DOCUNOTE-33
                contextMenuManager = contextMenuManager,  // DOCUNOTE-33 Phase 4
                _documentManager = documentManager,  // DOCUNOTE-64 Stage 1
                _cursorViewModel = cursorViewModel,  // DOCUNOTE-64 Stage 2
                _textInputViewModel = textInputViewModel,  // DOCUNOTE-64 Stage 3
                _formattingViewModel = formattingViewModel,  // DOCUNOTE-64 Stage 4
                _paragraphViewModel = paragraphViewModel  // DOCUNOTE-64 Stage 5
            )

            // DocumentManager 콜백을 ViewModel의 _document 업데이트로 연결
            documentChangedCallback = { document ->
                viewModel.updateDocument(document)
            }

            // DOCUNOTE-64 Stage 2: CursorViewModel 콜백 연결
            cursorPositionUpdatedCallback = {
                viewModel.updateCursorPosition()
            }
            renderRequestedCallback = {
                viewModel.updateViewState {
                    copy(renderVersion = renderVersion + 1)
                }
                // DOCUNOTE-87 Stage 6: RenderingViewModel에 렌더링 요청
                viewModel.renderingViewModel?.triggerRender()
            }

            // DOCUNOTE-64 Stage 3: TextInputViewModel 콜백 연결
            viewStateUpdatedCallback = {
                viewModel.updateViewState {
                    copy(
                        renderVersion = renderVersion + 1,
                        documentModified = true
                    )
                }
                // DOCUNOTE-87 Stage 6: RenderingViewModel에 렌더링 요청
                viewModel.renderingViewModel?.triggerRender()
            }

            // Phase 3 Stage 4: ComposingText 콜백 연결 (한글 입력 중 조합 표시)
            composingTextUpdatedCallback = { text ->
                viewModel.updateViewState {
                    copy(
                        composingText = text,
                        renderVersion = renderVersion + 1
                    )
                }
                // DOCUNOTE-87 Stage 6: RenderingViewModel에 렌더링 요청
                viewModel.renderingViewModel?.triggerRender()
            }

            // DOCUNOTE-64 Stage 4: FormattingViewModel 콜백 연결
            formattingViewStateUpdatedCallback = { format, triggerRender ->
                viewModel.updateViewState {
                    var state = this
                    if (format != null) {
                        state = state.copy(currentFormat = format)
                    }
                    if (triggerRender) {
                        state = state.copy(renderVersion = renderVersion + 1)
                    }
                    state
                }
                // DOCUNOTE-87 Stage 6: RenderingViewModel에 렌더링 요청
                if (triggerRender) {
                    viewModel.renderingViewModel?.triggerRender()
                }
            }

            // DOCUNOTE-64 Stage 5: ParagraphViewModel 콜백 연결
            paragraphViewStateUpdatedCallback = { alignment, triggerRender ->
                viewModel.updateViewState {
                    var state = this
                    if (alignment != null) {
                        state = state.copy(currentAlignment = alignment, documentModified = true)
                    }
                    if (triggerRender) {
                        state = state.copy(renderVersion = renderVersion + 1)
                    }
                    state
                }
            }

            // Phase 3 Stage 3: InputHandlerManager 생성을 EditorActivity로 이동
            // (renderingViewModel 전달을 위해)
            // viewModel.setInputHandlerManager()는 EditorActivity에서 호출

            // DocumentRepository는 주입받음 (Clean Architecture 준수)
            return viewModel as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
