package com.starpiece.docunote.presentation.rendering.factory

import android.content.Context
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManager
import com.starpiece.docunote.presentation.rendering.cache.RenderCache
import com.starpiece.docunote.presentation.rendering.layer.LayerManager
import com.starpiece.docunote.presentation.rendering.layer.TextLayer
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
 * RenderingPipelineFactory 단위 테스트
 *
 * 테스트 목표:
 * - create()가 RenderingPipeline을 반환하는지 검증
 * - ViewportManager 단일 인스턴스가 공유되는지 검증
 * - RenderCache 단일 인스턴스가 공유되는지 검증
 * - cleanup()이 리소스를 정리하는지 검증
 *
 * 커버리지 목표: 100%
 */
@RunWith(MockitoJUnitRunner::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class RenderingPipelineFactoryTest : BaseTest() {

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

        // Mock ViewModel dependencies
        `when`(mockViewModel.textEditorEngine).thenReturn(mockTextEditorEngine)
        `when`(mockViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        lenient().`when`(mockViewModel.strokeEngine).thenReturn(mockStrokeEngine)

        // Mock Document
        val document = Document()
        val section = Section()
        section.parentDocument = document
        document.addSection(section)
        `when`(mockTextEditorEngine.getDocument()).thenReturn(document)

        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // Mock specialized ViewModels (Phase 3 Stage 7)
        // `when`(mockViewModel.documentManager).thenReturn(mockDocumentManager)
        // `when`(mockViewModel.cursorViewModel).thenReturn(mockCursorViewModel)
        // `when`(mockViewModel.paragraphViewModel).thenReturn(mockParagraphViewModel)

        // Mock specialized ViewModel methods
        // `when`(mockDocumentManager.getDocument()).thenReturn(document)
        // `when`(mockCursorViewModel.positionCalculator).thenReturn(mockPositionCalculator)
        // lenient().`when`(mockParagraphViewModel.getParagraphBounds(any())).thenReturn(RectEMU.empty())

        // Factory 생성 (Phase 3 Stage 7: ISP 준수)
        // factory = RenderingPipelineFactoryImpl(
        //     context = mockContext,
        //     documentManager = mockDocumentManager,
        //     cursorViewModel = mockCursorViewModel,
        //     paragraphViewModel = mockParagraphViewModel,
        //     strokeEngine = mockStrokeEngine
        // )
    }

    @After
    fun tearDown() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // factory.cleanup()
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    /**
     * TC-001: create()는 RenderingPipeline을 반환한다
     */
    @Test
    fun `create returns RenderingPipeline`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // When
        // val pipeline = factory.create()

        // // Then
        // assertNotNull(pipeline)
        // assertTrue(pipeline is RenderingPipeline)
    }

    /**
     * TC-002: create()는 ViewportManager 단일 인스턴스를 생성한다
     *
     * Reflection을 사용하여 내부 ViewportManager 참조를 비교합니다.
     */
    @Test
    fun `create creates single ViewportManager instance`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // When
        // val pipeline = factory.create()

        // // Then: Reflection으로 내부 ViewportManager 참조 확인
        // val pipelineVM = getPrivateField<ViewportManager>(pipeline, "viewportManager")
        // val layerManager = getPrivateField<LayerManager?>(pipeline, "layerManager")

        // assertNotNull("ViewportManager should not be null", pipelineVM)
        // assertNotNull("LayerManager should not be null", layerManager)

        // // LayerManager에서 TextLayer 가져오기
        // val textLayer = layerManager!!.getLayers().find { it.id == "text_layer" } as? TextLayer
        // assertNotNull("TextLayer should not be null", textLayer)

        // // TextLayer의 ViewportManager 가져오기
        // val layerVM = getPrivateField<ViewportManager>(textLayer!!, "viewportManager")

        // // 동일한 인스턴스인지 확인
        // assertSame("ViewportManager instances should be the same", pipelineVM, layerVM)
    }

    /**
     * TC-003: create()는 RenderCache 단일 인스턴스를 생성한다
     *
     * Reflection을 사용하여 내부 RenderCache 참조를 비교합니다.
     */
    @Test
    fun `create creates single RenderCache instance`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // When
        // val pipeline = factory.create()

        // // Then: Reflection으로 내부 RenderCache 참조 확인
        // val pipelineRC = getPrivateField<RenderCache>(pipeline, "renderCache")
        // val layerManager = getPrivateField<LayerManager?>(pipeline, "layerManager")

        // assertNotNull("RenderCache should not be null", pipelineRC)
        // assertNotNull("LayerManager should not be null", layerManager)

        // // LayerManager에서 TextLayer 가져오기
        // val textLayer = layerManager!!.getLayers().find { it.id == "text_layer" } as? TextLayer
        // assertNotNull("TextLayer should not be null", textLayer)

        // // TextLayer의 RenderCache 가져오기
        // val layerRC = getPrivateField<RenderCache>(textLayer!!, "renderCache")

        // // 동일한 인스턴스인지 확인
        // assertSame("RenderCache instances should be the same", pipelineRC, layerRC)
    }

    /**
     * TC-004: cleanup()은 ViewportManager를 리셋한다
     */
    @Test
    fun `cleanup resets ViewportManager`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // Given
        // factory.create()

        // // When
        // factory.cleanup()

        // // Then: Factory의 sharedViewportManager가 null
        // val sharedVM = getPrivateField<ViewportManager?>(factory, "sharedViewportManager")
        // assertNull("sharedViewportManager should be null after cleanup", sharedVM)
    }

    /**
     * TC-005: cleanup()은 RenderCache를 리셋한다
     */
    @Test
    fun `cleanup resets RenderCache`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // Given
        // factory.create()

        // // When
        // factory.cleanup()

        // // Then: Factory의 sharedRenderCache가 null
        // val sharedRC = getPrivateField<RenderCache?>(factory, "sharedRenderCache")
        // assertNull("sharedRenderCache should be null after cleanup", sharedRC)
    }

    /**
     * TC-006: create()는 LayerManager를 생성한다
     */
    @Test
    fun `create creates LayerManager with layers`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // When
        // val pipeline = factory.create()

        // // Then
        // val layerManager = getPrivateField<LayerManager?>(pipeline, "layerManager")
        // assertNotNull("LayerManager should not be null", layerManager)

        // val layers = layerManager!!.getLayers()
        // assertTrue("LayerManager should have at least 2 layers (TextLayer, HandwritingLayer)", layers.size >= 2)

        // // TextLayer 확인
        // val textLayer = layers.find { it.id == "text_layer" }
        // assertNotNull("TextLayer should not be null", textLayer)
        // assertEquals("TextLayer Z-Order should be 100", 100, textLayer!!.zOrder)

        // // HandwritingLayer 확인
        // val handwritingLayer = layers.find { it.id == "handwriting_layer" }
        // assertNotNull("HandwritingLayer should not be null", handwritingLayer)
        // assertEquals("HandwritingLayer Z-Order should be 200", 200, handwritingLayer!!.zOrder)
    }

    /**
     * TC-007: create()는 CompositeRenderer를 생성한다
     */
    @Test
    fun `create creates CompositeRenderer`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // When
        // val pipeline = factory.create()

        // // Then
        // val compositeRenderer = getPrivateField<Any?>(pipeline, "compositeRenderer")
        // assertNotNull("CompositeRenderer should not be null", compositeRenderer)
    }

    /**
     * TC-008: PositionCalculator가 null이면 예외 발생
     */
    @Test(expected = IllegalArgumentException::class)
    fun `create throws exception when PositionCalculator is null`() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // // Given
        // `when`(mockViewModel.positionCalculator).thenReturn(null)

        // // When
        // factory.create()

        // // Then: IllegalArgumentException 발생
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
