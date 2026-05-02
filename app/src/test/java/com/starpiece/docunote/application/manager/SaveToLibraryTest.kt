package com.starpiece.docunote.application.manager

import com.starpiece.docunote.application.viewstate.SavingState
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.SafFileBridge
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.exception.IOException as DomainIOException
import com.starpiece.docunote.domain.layout.LayoutEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.OutputStream

/**
 * [DocumentManager.saveToLibrary] 검증 (DOCUNOTE-138, T3 + T4 + T5).
 *
 * # 검증 시나리오
 *
 * - T3: 정상 흐름 — serialize → writeAtomic → onSaved 콜백 호출 + Result.success
 * - T4: 검증 실패 (Document.validate() == false) — Result.failure + onSaved 미호출 + savingState=Error
 * - T5: writeAtomic 실패 — Result.failure + savingState=Error
 *
 * # 의도
 *
 * Library 통합 저장 흐름의 핵심 계약 — `onSaved` 콜백 호출 시점은 .dnote 파일이 디스크에
 * 영속화된 직후여야 한다 (썸네일 일관성). 실패 시 콜백 호출 금지.
 */
class SaveToLibraryTest {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var documentRepository: DocumentRepository
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var serializer: DocumentSerializer
    private lateinit var dnoteSerializer: DnoteDocumentSerializer
    private lateinit var fileManager: FileManager
    private lateinit var safFileBridge: SafFileBridge
    private lateinit var manager: DocumentManager

    @Before
    fun setUp() {
        textEditorEngine = mockk(relaxUnitFun = true)
        documentRepository = mockk(relaxUnitFun = true)
        layoutEngine = mockk(relaxUnitFun = true)
        serializer = mockk(relaxUnitFun = true)
        dnoteSerializer = mockk(relaxUnitFun = true)
        fileManager = mockk(relaxUnitFun = true)
        // DOCUNOTE-149 Stage 4: SafFileBridge 신규 의존성 (uri 모드 흐름은 본 테스트 미사용)
        safFileBridge = mockk(relaxUnitFun = true)

        // documentVersion StateFlow Mock — 본 테스트 미사용이지만 인터페이스 계약 충족
        every { textEditorEngine.documentVersion } returns MutableStateFlow(0L)

        manager = DocumentManager(
            textEditorEngine = textEditorEngine,
            documentRepository = documentRepository,
            layoutEngine = layoutEngine,
            onDocumentChanged = {},
            serializer = serializer,
            fileManager = fileManager,
            safFileBridge = safFileBridge,
            dnoteSerializer = dnoteSerializer,
        )
    }

    // ========================================================================
    // T3: 정상 흐름
    // ========================================================================

    @Test
    fun `saveToLibrary success calls serializer with displayName and invokes onSaved`() = runTest {
        // Given
        val document = Document.createEmpty()
        every { textEditorEngine.getDocument() } returns document

        // writeAtomic 의 writer 람다를 캡처하여 실제 호출 확인
        val writerSlot = slot<(OutputStream) -> Unit>()
        coEvery { fileManager.writeAtomic(any<String>(), capture(writerSlot)) } answers {
            // 실제 writer 람다 호출 — dnoteSerializer.serialize 가 호출되는지 검증용
            // OutputStream Mock 전달
            val osMock = mockk<OutputStream>(relaxed = true)
            writerSlot.captured.invoke(osMock)
        }

        var capturedDocument: Document? = null
        val onSaved: suspend (Document) -> Unit = { d -> capturedDocument = d }

        // When
        val result = manager.saveToLibrary(
            sourceUri = "/data/library/test.dnote",
            displayName = "Test Doc",
            onSaved = onSaved,
        )

        // Then: Result.success
        assertTrue("Expected success, got: $result", result.isSuccess)

        // dnoteSerializer.serialize(document, os, displayName="Test Doc") 호출 검증
        coVerify { fileManager.writeAtomic("/data/library/test.dnote", any()) }
        io.mockk.verify { dnoteSerializer.serialize(document, any(), "Test Doc") }

        // onSaved 콜백 호출 검증 — capturedDocument 가 동일 인스턴스
        assertNotNull("onSaved should have been invoked", capturedDocument)
        assertTrue(capturedDocument === document)

        // savingState = Idle, documentModified = false
        val state = manager.documentState.first()
        assertTrue(state.savingState is SavingState.Idle)
        assertFalse(state.documentModified)
    }

    // ========================================================================
    // T4: 검증 실패 — onSaved 미호출
    // ========================================================================

    @Test
    fun `saveToLibrary returns failure when document validation fails`() = runTest {
        // Given: validate() 가 false 반환하는 Document
        // Document 클래스 자체는 sealed 가 아니므로 mockk 사용
        val invalidDoc = mockk<Document>(relaxed = true)
        every { invalidDoc.validate() } returns false
        every { textEditorEngine.getDocument() } returns invalidDoc

        var onSavedCalled = false
        val onSaved: suspend (Document) -> Unit = { onSavedCalled = true }

        // When
        val result = manager.saveToLibrary(
            sourceUri = "/data/library/test.dnote",
            displayName = "Test",
            onSaved = onSaved,
        )

        // Then: Result.failure
        assertTrue("Expected failure", result.isFailure)
        assertFalse("onSaved must NOT be invoked when validation fails", onSavedCalled)

        // savingState = Error
        val state = manager.documentState.first()
        assertTrue(state.savingState is SavingState.Error)

        // writeAtomic 미호출
        coVerify(exactly = 0) { fileManager.writeAtomic(any<String>(), any()) }
    }

    // ========================================================================
    // T5: writeAtomic 실패 — savingState = Error
    // ========================================================================

    @Test
    fun `saveToLibrary returns failure when writeAtomic throws`() = runTest {
        // Given
        val document = Document.createEmpty()
        every { textEditorEngine.getDocument() } returns document

        coEvery { fileManager.writeAtomic(any<String>(), any()) } throws DomainIOException("disk full")

        var onSavedCalled = false
        val onSaved: suspend (Document) -> Unit = { onSavedCalled = true }

        // When
        val result = manager.saveToLibrary(
            sourceUri = "/data/library/test.dnote",
            displayName = "Test",
            onSaved = onSaved,
        )

        // Then: Result.failure
        assertTrue("Expected failure", result.isFailure)
        assertFalse("onSaved must NOT be invoked when writeAtomic fails", onSavedCalled)

        // savingState = Error
        val state = manager.documentState.first()
        assertTrue("Expected SavingState.Error, got ${state.savingState}", state.savingState is SavingState.Error)
    }

    // ========================================================================
    // 추가 검증: onSaved 콜백 자체 실패는 Result.success 유지
    // ========================================================================

    @Test
    fun `saveToLibrary returns success even when onSaved callback throws`() = runTest {
        // Given
        val document = Document.createEmpty()
        every { textEditorEngine.getDocument() } returns document

        val writerSlot = slot<(OutputStream) -> Unit>()
        coEvery { fileManager.writeAtomic(any<String>(), capture(writerSlot)) } answers {
            writerSlot.captured.invoke(mockk(relaxed = true))
        }

        // onSaved 가 예외 throw — 저장 자체는 성공
        val onSaved: suspend (Document) -> Unit = { throw RuntimeException("thumbnail failed") }

        // When
        val result = manager.saveToLibrary(
            sourceUri = "/data/library/test.dnote",
            displayName = "Test",
            onSaved = onSaved,
        )

        // Then: Result.success — 콜백 실패는 저장 결과에 영향 없음
        assertTrue("Save itself succeeded; onSaved failure must not propagate", result.isSuccess)
    }
}
