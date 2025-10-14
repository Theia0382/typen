package com.starpiece.docunote.presentation.ui

import android.content.Context
import android.net.Uri
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import app.cash.turbine.test
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.ui.input.InputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue

/**
 * EditorViewModel 단위 테스트
 *
 * 테스트 범위:
 * - 상태 관리 로직 (ViewState)
 * - 텍스트 편집 명령 (insert, delete)
 * - 커서 이동 (left, right, up, down)
 * - 서식 적용 (Bold, Italic, Underline, FontSize, FontFamily)
 * - 정렬 변경
 * - 입력 모드 전환 (TextInput ↔ HandwritingInput)
 * - 펜 설정 변경
 * - 저장/불러오기
 *
 * 아키텍처 패턴:
 * - MVVM + Clean Architecture
 * - Mock UseCase/Repository 사용
 * - Coroutine 테스트 환경 (TestDispatcher)
 * - Turbine 라이브러리로 Flow 테스트
 *
 * 참조:
 * - /Worklogs/20251014/20251014-204226-design-architect-UI모듈-테스트갭분석.md (섹션 2.1)
 */
@ExperimentalCoroutinesApi
class EditorViewModelTest {

    // Coroutine Test Dispatcher
    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    // Mocks
    private lateinit var mockTextEditorEngine: TextEditorEngine
    private lateinit var mockRenderingPipeline: RenderingPipeline
    private lateinit var mockLayoutEngine: LayoutEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockCursorManager: CursorManager
    private lateinit var mockDocumentRepository: DocumentRepository
    private lateinit var mockStrokeEngine: StrokeEngine

    // System Under Test
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setup() {
        // Mock 초기화
        mockTextEditorEngine = mock()
        mockRenderingPipeline = mock()
        mockLayoutEngine = mock()
        mockPositionCalculator = mock()
        mockCursorManager = mock()
        mockDocumentRepository = mock()
        mockStrokeEngine = mock()

        // Mock 기본 동작 설정
        val document = Document.createEmpty()
        val section = document.sections.first()
        val paragraph = section.paragraphs.first()

        whenever(mockTextEditorEngine.getDocument()).thenReturn(document)
        whenever(mockTextEditorEngine.getCursorPosition()).thenReturn(
            CursorPosition(
                section = section,
                paragraph = paragraph,
                offset = 0
            )
        )

        // ViewModel 생성
        viewModel = EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine
        )
    }

    @After
    fun tearDown() {
        // ViewModel 정리 (onCleared는 protected이므로 자동 호출됨)
        // viewModel.onCleared()
    }

    // ===========================
    // 1. 상태 관리 테스트
    // ===========================

    @Test
    fun `viewState 초기 상태 검증`() = runTest {
        // When: 초기 상태 조회
        val initialState = viewModel.viewState.value

        // Then: 초기값 확인
        assertEquals(0, initialState.renderVersion)
        assertEquals(InputMode.TextInput, initialState.inputMode)
        assertNotNull(initialState.cursorPosition)
        assertEquals("", initialState.composingText)
        assertFalse(initialState.documentModified)
    }

    @Test
    fun `viewState Flow emits initial state`() = runTest {
        // Turbine을 사용한 Flow 테스트
        viewModel.viewState.test {
            val initialState = awaitItem()
            assertEquals(0, initialState.renderVersion)
            assertEquals(InputMode.TextInput, initialState.inputMode)
            assertNotNull(initialState.cursorPosition)
        }
    }

    @Test
    fun `insertText 시 renderVersion 증가 및 documentModified 변경`() = runTest {
        // Given: 초기 상태
        val initialRenderVersion = viewModel.viewState.value.renderVersion

        // When: 텍스트 입력
        viewModel.insertText("Hello")
        advanceUntilIdle()

        // Then: 상태 변경 확인
        val updatedState = viewModel.viewState.value
        assertTrue(updatedState.renderVersion > initialRenderVersion)
        assertTrue(updatedState.documentModified)

        // Verify: TextEditorEngine 호출 확인
        verify(mockTextEditorEngine).insertText("Hello")
    }

    @Test
    fun `insertText with newline calls createNewParagraph`() = runTest {
        // Given: 초기 상태

        // When: 줄바꿈 문자 입력
        viewModel.insertText("\n")
        advanceUntilIdle()

        // Then: createNewParagraph() 호출됨
        verify(mockTextEditorEngine).createNewParagraph()
    }

    @Test
    fun `deleteText 시 renderVersion 증가 및 documentModified 변경`() = runTest {
        // Given: 초기 상태
        val initialRenderVersion = viewModel.viewState.value.renderVersion

        // When: 텍스트 삭제
        viewModel.deleteText(DeleteDirection.BACKWARD)
        advanceUntilIdle()

        // Then: 상태 변경 확인
        val updatedState = viewModel.viewState.value
        assertTrue(updatedState.renderVersion > initialRenderVersion)
        assertTrue(updatedState.documentModified)

        // Verify: TextEditorEngine 호출 확인
        verify(mockTextEditorEngine).deleteText(DeleteDirection.BACKWARD)
    }

    @Test
    fun `deleteForward 시 TextEditorEngine 호출`() = runTest {
        // When: Delete 키 (Forward 삭제)
        viewModel.deleteForward()
        advanceUntilIdle()

        // Then: FORWARD 방향으로 삭제 호출
        verify(mockTextEditorEngine).deleteText(DeleteDirection.FORWARD)
    }

    // ===========================
    // 2. 커서 이동 테스트
    // ===========================

    @Test
    fun `moveCursorLeft 시 커서 왼쪽 이동`() = runTest {
        // When: 커서 왼쪽 이동
        viewModel.moveCursorLeft()
        advanceUntilIdle()

        // Then: TextEditorEngine.moveCursor() 호출 확인
        verify(mockTextEditorEngine).moveCursor(
            com.starpiece.docunote.domain.editor.model.CursorDirection.LEFT
        )
    }

    @Test
    fun `moveCursorRight 시 커서 오른쪽 이동`() = runTest {
        // When: 커서 오른쪽 이동
        viewModel.moveCursorRight()
        advanceUntilIdle()

        // Then: TextEditorEngine.moveCursor() 호출 확인
        verify(mockTextEditorEngine).moveCursor(
            com.starpiece.docunote.domain.editor.model.CursorDirection.RIGHT
        )
    }

    @Test
    fun `moveCursorUp 시 커서 위로 이동`() = runTest {
        // Given: 여러 Paragraph가 있는 문서
        val document = Document.createEmpty()
        val section = document.sections.first()

        // 두 번째 Paragraph 추가 (moveCursorUp 테스트용)
        section.addParagraph(section.paragraphs.first().copy())

        val secondParagraph = section.paragraphs[1]

        whenever(mockTextEditorEngine.getDocument()).thenReturn(document)
        whenever(mockTextEditorEngine.getCursorPosition()).thenReturn(
            CursorPosition(
                section = section,
                paragraph = secondParagraph,
                offset = 0
            )
        )

        // When: 커서 위로 이동
        viewModel.moveCursorUp()
        advanceUntilIdle()

        // Then: setCursorPosition 호출 확인 (이전 Paragraph로 이동)
        verify(mockTextEditorEngine).setCursorPosition(any())
    }

    @Test
    fun `moveCursorDown 시 커서 아래로 이동`() = runTest {
        // Given: 여러 Paragraph가 있는 문서
        val document = Document.createEmpty()
        val section = document.sections.first()

        // 두 번째 Paragraph 추가 (moveCursorDown 테스트용)
        section.addParagraph(section.paragraphs.first().copy())

        val firstParagraph = section.paragraphs[0]

        whenever(mockTextEditorEngine.getDocument()).thenReturn(document)
        whenever(mockTextEditorEngine.getCursorPosition()).thenReturn(
            CursorPosition(
                section = section,
                paragraph = firstParagraph,
                offset = 0
            )
        )

        // When: 커서 아래로 이동
        viewModel.moveCursorDown()
        advanceUntilIdle()

        // Then: setCursorPosition 호출 확인 (다음 Paragraph로 이동)
        verify(mockTextEditorEngine).setCursorPosition(any())
    }

    @Test
    fun `setCursorByScreenTouch 시 hitTest로 커서 위치 변경`() = runTest {
        // Given: Mock PositionCalculator hitTest 결과
        val document = Document.createEmpty()
        val section = document.sections.first()
        val paragraph = section.paragraphs.first()
        val run = paragraph.runs.first()

        val expectedPosition = DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = run,
            offset = 5
        )

        whenever(mockPositionCalculator.hitTest(100f, 200f)).thenReturn(expectedPosition)

        // When: 화면 터치로 커서 이동
        viewModel.setCursorByScreenTouch(100f, 200f)
        advanceUntilIdle()

        // Then: hitTest 호출 및 setCursorPosition 호출 확인
        verify(mockPositionCalculator).hitTest(100f, 200f)
        verify(mockTextEditorEngine).setCursorPosition(expectedPosition)
    }

    // ===========================
    // 3. 서식 적용 테스트
    // ===========================

    @Test
    fun `toggleBold 시 currentFormat 변경`() = runTest {
        // Given: 초기 서식 (Bold = false)
        val initialBold = viewModel.viewState.value.currentFormat.isBold

        // When: Bold 토글
        viewModel.toggleBold()
        advanceUntilIdle()

        // Then: Bold 상태 반전
        assertEquals(!initialBold, viewModel.viewState.value.currentFormat.isBold)

        // Verify: TextEditorEngine.applyFormat() 호출
        verify(mockTextEditorEngine).applyFormat(any())
    }

    @Test
    fun `toggleItalic 시 currentFormat 변경`() = runTest {
        // Given: 초기 서식 (Italic = false)
        val initialItalic = viewModel.viewState.value.currentFormat.isItalic

        // When: Italic 토글
        viewModel.toggleItalic()
        advanceUntilIdle()

        // Then: Italic 상태 반전
        assertEquals(!initialItalic, viewModel.viewState.value.currentFormat.isItalic)
    }

    @Test
    fun `toggleUnderline 시 currentFormat 변경`() = runTest {
        // Given: 초기 서식 (Underline = false)
        val initialUnderline = viewModel.viewState.value.currentFormat.isUnderline

        // When: Underline 토글
        viewModel.toggleUnderline()
        advanceUntilIdle()

        // Then: Underline 상태 반전
        assertEquals(!initialUnderline, viewModel.viewState.value.currentFormat.isUnderline)
    }

    @Test
    fun `setFontSize 시 currentFormat 변경`() = runTest {
        // Given: 초기 폰트 크기
        val newFontSize = FontSize.LARGE

        // When: 폰트 크기 변경
        viewModel.setFontSize(newFontSize)
        advanceUntilIdle()

        // Then: FontSize 변경 확인
        assertEquals(newFontSize, viewModel.viewState.value.currentFormat.fontSize)
    }

    @Test
    fun `setFontFamily 시 currentFormat 변경`() = runTest {
        // Given: 초기 폰트 패밀리
        val newFontFamily = FontFamily.SANS_SERIF

        // When: 폰트 패밀리 변경
        viewModel.setFontFamily(newFontFamily)
        advanceUntilIdle()

        // Then: FontFamily 변경 확인
        assertEquals(newFontFamily, viewModel.viewState.value.currentFormat.fontFamily)
    }

    // ===========================
    // 4. 정렬 변경 테스트
    // ===========================

    @Test
    fun `applyAlignment 시 currentAlignment 및 renderVersion 변경`() = runTest {
        // Given: 초기 정렬 (LEFT)
        val initialVersion = viewModel.viewState.value.renderVersion

        // When: 가운데 정렬 적용
        viewModel.applyAlignment(TextAlignment.CENTER)
        advanceUntilIdle()

        // Then: 정렬 상태 변경 확인
        assertEquals(TextAlignment.CENTER, viewModel.viewState.value.currentAlignment)
        assertTrue(viewModel.viewState.value.renderVersion > initialVersion)

        // Verify: TextEditorEngine.applyAlignment() 호출
        verify(mockTextEditorEngine).applyAlignment(TextAlignment.CENTER)
    }

    // ===========================
    // 5. 입력 모드 전환 테스트
    // ===========================

    @Test
    fun `setInputMode 시 inputMode 변경`() = runTest {
        // Given: 텍스트 모드
        assertEquals(InputMode.TextInput, viewModel.viewState.value.inputMode)

        // When: 손글씨 모드로 전환
        viewModel.setInputMode(InputMode.HandwritingInput)

        // Then: 모드 변경 확인
        assertEquals(InputMode.HandwritingInput, viewModel.viewState.value.inputMode)
    }

    @Test
    fun `setPenConfig 시 StrokeEngine에 전파`() = runTest {
        // Given: PenConfig 생성
        val penConfig = PenConfig(
            penType = PenType.PRESSURE_PEN,
            color = 0xFF0000FF.toInt(),
            baseWidth = 5.0f
        )

        // When: 펜 설정 변경
        viewModel.setPenConfig(penConfig)

        // Then: StrokeEngine에 전파 확인
        verify(mockStrokeEngine).setPenConfig(penConfig)
    }

    @Test
    fun `setStylusOnlyMode 시 viewState 변경`() = runTest {
        // Given: 초기 스타일러스 모드 (false)
        assertFalse(viewModel.viewState.value.stylusOnlyMode)

        // When: 스타일러스 전용 모드로 전환
        viewModel.setStylusOnlyMode(true)

        // Then: 모드 변경 확인
        assertTrue(viewModel.viewState.value.stylusOnlyMode)
    }

    @Test
    fun `getStylusOnlyMode 시 현재 모드 반환`() = runTest {
        // Given: 스타일러스 전용 모드 설정
        viewModel.setStylusOnlyMode(true)

        // When: 현재 모드 조회
        val stylusOnlyMode = viewModel.getStylusOnlyMode()

        // Then: true 반환
        assertTrue(stylusOnlyMode)
    }

    // ===========================
    // 6. Composing 텍스트 테스트
    // ===========================

    @Test
    fun `setComposingText 시 viewState 업데이트`() = runTest {
        // Given: 초기 composingText (빈 문자열)
        assertEquals("", viewModel.viewState.value.composingText)

        // When: Composing 텍스트 설정 (한글 조합 중)
        viewModel.setComposingText("ㄱ")

        // Then: composingText 변경 확인
        assertEquals("ㄱ", viewModel.viewState.value.composingText)
    }

    // ===========================
    // 7. 저장/불러오기 테스트
    // ===========================

    @Test
    fun `saveDocumentToUri 성공 시 Result_success 반환`() = runTest {
        // Given: Mock URI와 Context
        val mockUri: Uri = mock()
        val mockContext: Context = mock()
        val mockOutputStream = ByteArrayOutputStream()
        val mockContentResolver = mock<android.content.ContentResolver>()

        whenever(mockContext.contentResolver).thenReturn(mockContentResolver)
        whenever(mockContentResolver.openOutputStream(mockUri)).thenReturn(mockOutputStream)

        // Mock Document validation
        val document = Document.createEmpty()
        whenever(mockTextEditorEngine.getDocument()).thenReturn(document)

        // When: 저장 실행
        val result = viewModel.saveDocumentToUri(mockUri, mockContext)

        // Then: 성공 확인
        assertTrue(result.isSuccess)
    }

    @Test
    fun `loadDocumentFromUri 실패 시 Result_failure 반환`() = runTest {
        // Given: Mock URI (파일 없음)
        val mockUri: Uri = mock()
        val mockContext: Context = mock()
        val mockContentResolver = mock<android.content.ContentResolver>()

        whenever(mockContext.contentResolver).thenReturn(mockContentResolver)
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(null)

        // When: 불러오기 실행
        val result = viewModel.loadDocumentFromUri(mockUri, mockContext)

        // Then: 실패 확인
        assertTrue(result.isFailure)
    }

    // ===========================
    // 8. 렌더링 트리거 테스트
    // ===========================

    @Test
    fun `triggerRender 시 renderVersion 증가`() = runTest {
        // Given: 초기 renderVersion
        val initialVersion = viewModel.viewState.value.renderVersion

        // When: 렌더링 트리거
        viewModel.triggerRender()

        // Then: renderVersion 증가 확인
        assertTrue(viewModel.viewState.value.renderVersion > initialVersion)
    }

    @Test
    fun `createNewParagraph 시 renderVersion 증가 및 documentModified 변경`() = runTest {
        // Given: 초기 상태
        val initialVersion = viewModel.viewState.value.renderVersion

        // When: 새 단락 생성
        viewModel.createNewParagraph()
        advanceUntilIdle()

        // Then: 상태 변경 확인
        assertTrue(viewModel.viewState.value.renderVersion > initialVersion)
        assertTrue(viewModel.viewState.value.documentModified)

        // Verify: TextEditorEngine.createNewParagraph() 호출
        verify(mockTextEditorEngine).createNewParagraph()
    }
}

/**
 * Custom Rule for Main Dispatcher
 *
 * Coroutine 테스트를 위해 Main Dispatcher를 TestDispatcher로 교체합니다.
 */
@ExperimentalCoroutinesApi
class MainDispatcherRule(
    private val testDispatcher: kotlinx.coroutines.test.TestDispatcher = UnconfinedTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
