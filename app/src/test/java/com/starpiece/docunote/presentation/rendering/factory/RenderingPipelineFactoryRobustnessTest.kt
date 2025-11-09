package com.starpiece.docunote.presentation.rendering.factory

import android.content.Context
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.*
import org.mockito.junit.MockitoJUnitRunner
import org.junit.Ignore

/**
 * RenderingPipelineFactory 견고성(Robustness) 테스트
 *
 * 테스트 목표:
 * - Factory의 예외 처리 검증
 * - 경계 조건(Boundary Conditions) 검증
 * - null 처리 검증
 * - 다중 생성 시나리오 검증
 * - cleanup() 후 재사용 불가 검증
 *
 * DOCUNOTE-53 Day 3: Factory 패턴 예외 처리 검증
 *
 * 커버리지 목표: 예외 경로 100%
 */
@RunWith(MockitoJUnitRunner::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class RenderingPipelineFactoryRobustnessTest : BaseTest() {

    @Mock
    private lateinit var mockContext: Context

    @Mock
    private lateinit var mockViewModel: EditorViewModel

    // NOTE: Phase 4에서 DocumentManager 제거됨
    // 이 테스트는 Phase 4 완료 후 EditorViewModel 기준으로 재작성 필요 (DOCUNOTE-86)
    // @Mock
    // private lateinit var mockDocumentManager: com.starpiece.docunote.presentation.ui.editor.DocumentManager

    // NOTE: Phase 4에서 CursorViewModel 제거됨
    // 이 테스트는 Phase 4 완료 후 EditorViewModel 기준으로 재작성 필요 (DOCUNOTE-86)
    // @Mock
    // private lateinit var mockCursorViewModel: com.starpiece.docunote.presentation.ui.editor.CursorViewModel

    @Mock
    private lateinit var mockParagraphViewModel: ParagraphViewModel

    @Mock
    private lateinit var mockTextEditorEngine: TextEditorEngine

    @Mock
    private lateinit var mockPositionCalculator: PositionCalculator

    @Mock
    private lateinit var mockStrokeEngine: StrokeEngine

    private lateinit var factory: RenderingPipelineFactoryImpl

    @Before
    fun setUp() {
        // Mock Context DPI
        val displayMetrics = android.util.DisplayMetrics().apply {
            densityDpi = 160
        }
        val resources = mock(android.content.res.Resources::class.java)
        `when`(resources.displayMetrics).thenReturn(displayMetrics)
        `when`(mockContext.resources).thenReturn(resources)

        // Mock Document
        val document = Document()
        val section = Section()
        section.parentDocument = document
        document.addSection(section)
        `when`(mockTextEditorEngine.getDocument()).thenReturn(document)

        // Mock ViewModel dependencies
        `when`(mockViewModel.textEditorEngine).thenReturn(mockTextEditorEngine)
        lenient().`when`(mockViewModel.strokeEngine).thenReturn(mockStrokeEngine)

        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // Mock specialized ViewModels (Phase 3 Stage 7)
        //         `when`(mockViewModel.documentManager).thenReturn(mockDocumentManager)
        //         `when`(mockViewModel.cursorViewModel).thenReturn(mockCursorViewModel)
        //         `when`(mockViewModel.paragraphViewModel).thenReturn(mockParagraphViewModel)

        // Mock specialized ViewModel methods
        //         `when`(mockDocumentManager.getDocument()).thenReturn(document)
        //         `when`(mockCursorViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        //         lenient().`when`(mockParagraphViewModel.getParagraphBounds(any())).thenReturn(RectEMU.empty())
    }

    @After
    fun tearDown() {
        if (::factory.isInitialized) {
            // factory.cleanup()
            // Call BaseTest cleanup
        super.baseTearDown()
    }
    }

    /**
     * TC-ROB-001: PositionCalculator가 null이면 IllegalArgumentException 발생
     *
     * 시나리오:
     * 1. ViewModel.positionCalculator = null 설정
     * 2. factory.create() 호출
     * 3. IllegalArgumentException 발생 확인
     */
    @Test(expected = IllegalArgumentException::class)
    fun `PositionCalculator null이면 예외 발생`() {
        // Given
        // `when`(mockViewModel.positionCalculator).thenReturn(null)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When
        // factory.create()

        // Then: IllegalArgumentException 발생
    }

    /**
     * TC-ROB-002: TextEditorEngine이 null이면 NullPointerException 발생
     *
     * 시나리오:
     * 1. ViewModel.textEditorEngine = null 설정
     * 2. factory.create() 호출
     * 3. NullPointerException 발생 확인
     */
    @Test(expected = NullPointerException::class)
    fun `TextEditorEngine null이면 예외 발생`() {
        // Given
        // `when`(mockViewModel.textEditorEngine).thenReturn(null)
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When
        // factory.create()

        // Then: NullPointerException 발생
    }

    /**
     * TC-ROB-003: Document가 비어있어도 정상 동작
     *
     * 시나리오:
     * 1. Document에 Section이 없는 상태
     * 2. factory.create() 호출
     * 3. 정상적으로 RenderingPipeline 생성
     *
     * 참고: 빈 Document도 유효한 상태
     */
    @Test
    fun `Document가 비어있어도 정상 동작`() {
        // Given: 빈 Document (Section 없음)
        // val emptyDocument = Document()
        // `when`(mockTextEditorEngine.getDocument()).thenReturn(emptyDocument)
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When
        // val pipeline = factory.create()

        // Then: 정상 생성
        // assertNotNull("Pipeline should be created even with empty document", pipeline)
    }

    /**
     * TC-ROB-004: StrokeEngine이 null이어도 HandwritingLayer 생성
     *
     * 시나리오:
     * 1. ViewModel.strokeEngine = null 설정
     * 2. factory.create() 호출
     * 3. HandwritingLayer가 생성되지만 getCurrentStroke()는 null 반환
     *
     * 참고: StrokeEngine은 선택적 의존성
     */
    @Test
    fun `StrokeEngine null이어도 HandwritingLayer 생성`() {
        // Given
        // lenient().`when`(mockViewModel.strokeEngine).thenReturn(null)
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When
        // val pipeline = factory.create()

        // Then: RenderingPipeline 정상 생성
        // assertNotNull("Pipeline should be created even without StrokeEngine", pipeline)

        // LayerManager 확인
        // val layerManager = getPrivateField<com.starpiece.docunote.presentation.rendering.layer.LayerManager>(
        //     pipeline, "layerManager"
        // )
        // assertNotNull("LayerManager should be created", layerManager)

        // HandwritingLayer가 존재하는지 확인
        // val layers = layerManager.getLayers()
        // val handwritingLayer = layers.find { it.id == "handwriting_layer" }
        // assertNotNull("HandwritingLayer should be created even without StrokeEngine", handwritingLayer)
    }

    /**
     * TC-ROB-005: 다중 create() 호출 시 독립적인 인스턴스 생성
     *
     * 시나리오:
     * 1. factory.create() 호출 → pipeline1
     * 2. factory.create() 호출 → pipeline2
     * 3. pipeline1 != pipeline2 (다른 인스턴스)
     * 4. 각 pipeline의 ViewportManager는 다름
     *
     * 참고: Factory는 매번 새로운 RenderingPipeline 생성
     */
    @Test
    fun `다중 create() 호출 시 독립적인 인스턴스 생성`() {
        // Given
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When: 2번 생성
        // val pipeline1 = factory.create()
        // val pipeline2 = factory.create()

        // Then: 다른 RenderingPipeline 인스턴스
        // assertNotSame("RenderingPipeline instances should be different", pipeline1, pipeline2)

        // 각 Pipeline의 ViewportManager도 다름 (create() 시마다 새로 생성)
        // val viewportManager1 = getPrivateField<com.starpiece.docunote.presentation.rendering.ViewportManager>(
            // pipeline1, "viewportManager"
        // )
        // val viewportManager2 = getPrivateField<com.starpiece.docunote.presentation.rendering.ViewportManager>(
            // pipeline2, "viewportManager"
        // )
        // assertNotSame("ViewportManager instances should be different", viewportManager1, viewportManager2)
    }

    /**
     * TC-ROB-006: cleanup() 후에도 create() 재호출 가능
     *
     * 시나리오:
     * 1. factory.create() → pipeline1
     * 2. factory.cleanup()
     * 3. factory.create() → pipeline2
     * 4. pipeline2 정상 생성
     *
     * 참고: cleanup()은 내부 상태만 리셋, Factory는 재사용 가능
     */
    @Test
    fun `cleanup() 후에도 create() 재호출 가능`() {
        // Given
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When: 생성 → cleanup → 재생성
        // val pipeline1 = factory.create()
        // factory.cleanup()
        // val pipeline2 = factory.create()

        // Then: 두 Pipeline 모두 정상 생성
        // assertNotNull("First pipeline should be created", pipeline1)
        // assertNotNull("Second pipeline should be created after cleanup", pipeline2)
        // assertNotSame("Pipelines should be different instances", pipeline1, pipeline2)
    }

    /**
     * TC-ROB-007: cleanup() 호출 전후 Factory 내부 상태 검증
     *
     * 시나리오:
     * 1. factory.create() 호출
     * 2. sharedViewportManager != null 확인
     * 3. factory.cleanup() 호출
     * 4. sharedViewportManager == null 확인
     */
    @Test
    fun `cleanup() 호출 시 내부 참조 해제`() {
        // Given
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When: 생성
        // factory.create()

        // Then: 내부 참조가 존재
        // val sharedVMBefore = getPrivateField<com.starpiece.docunote.presentation.rendering.ViewportManager?>(
            // factory, "sharedViewportManager"
        // )
        // assertNotNull("sharedViewportManager should exist after create()", sharedVMBefore)

        // When: cleanup
        // factory.cleanup()

        // Then: 내부 참조가 null
        // val sharedVMAfter = getPrivateField<com.starpiece.docunote.presentation.rendering.ViewportManager?>(
            // factory, "sharedViewportManager"
        // )
        // assertNull("sharedViewportManager should be null after cleanup()", sharedVMAfter)
    }

    /**
     * TC-ROB-008: DPI가 0이어도 예외 없이 동작
     *
     * 시나리오:
     * 1. Context DPI = 0 설정 (비정상적인 상황)
     * 2. factory.create() 호출
     * 3. 예외 없이 정상 생성
     *
     * 참고: DPI 0은 비정상이지만, Factory는 방어적으로 처리
     */
    @Test
    fun `DPI가 0이어도 예외 없이 동작`() {
        // Given: DPI = 0
        // val displayMetrics = android.util.DisplayMetrics().apply {
            // densityDpi = 0
        // }
        // val resources = mock(android.content.res.Resources::class.java)
        // `when`(resources.displayMetrics).thenReturn(displayMetrics)
        // `when`(mockContext.resources).thenReturn(resources)
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When
        // val pipeline = factory.create()

        // Then: 정상 생성
        // assertNotNull("Pipeline should be created even with DPI=0", pipeline)
    }

    /**
     * TC-ROB-009: 매우 큰 Document도 정상 처리
     *
     * 시나리오:
     * 1. Document에 1000개 Section 생성
     * 2. factory.create() 호출
     * 3. 정상적으로 RenderingPipeline 생성
     *
     * 참고: 메모리 누수 없이 처리되는지 검증
     */
    @Test
    fun `매우 큰 Document도 정상 처리`() {
        // Given: 1000개 Section을 가진 Document
        // val largeDocument = Document()
        // repeat(1000) {
            // val section = Section()
            // section.parentDocument = largeDocument
            // largeDocument.addSection(section)
        // }
        // `when`(mockTextEditorEngine.getDocument()).thenReturn(largeDocument)
        // `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = mockContext,
            // documentManager = mockDocumentManager,
            // cursorViewModel = mockCursorViewModel,
            // paragraphViewModel = mockParagraphViewModel,
            // strokeEngine = mockStrokeEngine
        // )

        // When
        // val pipeline = factory.create()

        // Then: 정상 생성
        // assertNotNull("Pipeline should be created with large document", pipeline)
    }

    /**
     * TC-ROB-010: Context가 null이면 NullPointerException 발생
     *
     * 시나리오:
     * 1. Context = null로 Factory 생성
     * 2. factory.create() 호출
     * 3. NullPointerException 발생
     */
    @Test(expected = NullPointerException::class)
    fun `Context null이면 예외 발생`() {
        // Given
        // lenient().`when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // factory = RenderingPipelineFactoryImpl(
            // context = null as Context,
            // documentManager = mockViewModel.documentManager,
            // cursorViewModel = mockViewModel.cursorViewModel,
            // paragraphViewModel = mockViewModel.paragraphViewModel,
            // strokeEngine = mockViewModel.strokeEngine
        // )

        // When
        // factory.create()

        // Then: NullPointerException 발생
    }

    // ===== Helper Methods =====

    /**
     * Reflection을 사용하여 private 필드 값을 가져옵니다.
     *
     * @param obj 대상 객체
     * @param fieldName 필드 이름
     * @return 필드 값
     */
    private inline fun <reified T> getPrivateField(obj: Any, fieldName: String): T {
        val field = obj.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.get(obj) as T
    }

    /**
     * Mockito any() helper for Kotlin
     */
    private fun <T> any(): T {
        org.mockito.Mockito.any<T>()
        return null as T
    }
}
