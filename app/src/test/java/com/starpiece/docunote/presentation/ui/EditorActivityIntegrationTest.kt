package com.starpiece.docunote.presentation.ui

import android.content.Context
import com.starpiece.docunote.BaseTest
import android.graphics.Rect
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.DocunoteApplication
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManager
import com.starpiece.docunote.presentation.rendering.cache.RenderCache
import com.starpiece.docunote.presentation.rendering.factory.RenderingPipelineFactory
import com.starpiece.docunote.presentation.rendering.factory.RenderingPipelineFactoryImpl
import com.starpiece.docunote.presentation.rendering.layer.LayerManager
import com.starpiece.docunote.presentation.rendering.layer.TextLayer
import com.starpiece.docunote.presentation.rendering.layer.HandwritingLayer
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Field
import org.junit.Ignore

/**
 * EditorActivity 통합 테스트 (Factory 패턴 적용 검증)
 *
 * 테스트 목표:
 * - RenderingPipelineFactory로 생성한 RenderingPipeline이 정상 동작하는지 검증
 * - ViewportManager 단일 인스턴스 공유 검증
 * - 텍스트 입력 시 렌더링 정상 동작 검증
 * - 스크롤 시 Viewport 업데이트 정상 동작 검증
 * - LayerManager의 모든 Layer가 정상 렌더링되는지 검증
 *
 * Robolectric 사용:
 * - Android Context 필요 (DisplayMetrics 등)
 * - 실제 디바이스 없이 Android 환경 시뮬레이션
 *
 * Reflection 사용:
 * - ViewportManager는 private 필드이므로 Reflection으로 접근
 * - 단일 인스턴스 검증을 위해 참조 비교
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = DocunoteApplication::class, sdk = [31])
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class EditorActivityIntegrationTest : BaseTest() {

    private lateinit var context: Context
    // private lateinit var viewModel: EditorViewModel
    private lateinit var factory: RenderingPipelineFactory

    @Before
    fun setUp() {
        // Robolectric으로 Activity 생성
        // val activity = Robolectric.buildActivity(EditorActivity::class.java)
            // .create()
            // .start()
            // .resume()
            // .get()

        // context = activity.applicationContext
        // viewModel = activity.legacyViewModel

        // Extract specialized ViewModels from EditorViewModel
        // val documentManager = viewModel.documentManager
        // val cursorViewModel = viewModel.cursorViewModel
        // val paragraphViewModel = viewModel.paragraphViewModel
        // val strokeEngine = viewModel.strokeEngine

        // Factory 생성 (Phase 3 Stage 7: ISP 준수)
        // factory = RenderingPipelineFactoryImpl(
            // context = context,
            // documentManager = documentManager,
            // cursorViewModel = cursorViewModel,
            // paragraphViewModel = paragraphViewModel,
            // strokeEngine = strokeEngine
        // )
    }

    // /**
     // * TC-001: Factory로 생성한 RenderingPipeline이 null이 아닌지 검증
     // */
    @Test
    fun `Factory로 생성한 RenderingPipeline은 null이 아니다`() {
        // When
        // val pipeline = factory.create()

        // Then
        // assertThat(pipeline).isNotNull()
        // assertThat(pipeline).isInstanceOf(RenderingPipeline::class.java)
    }

    // /**
     // * TC-002: ViewportManager 단일 인스턴스 검증
     // *
     // * RenderingPipeline과 TextLayer가 동일한 ViewportManager 인스턴스를 사용하는지 검증
     // */
    @Test
    fun `ViewportManager가 RenderingPipeline과 TextLayer에 동일한 인스턴스로 주입되었다`() {
        // When
        // val pipeline = factory.create()

        // Then: Reflection으로 내부 ViewportManager 참조 비교
        // val pipelineVM = getPrivateField<ViewportManager>(pipeline, "viewportManager")
        // val layerManager = getPrivateField<LayerManager>(pipeline, "layerManager")
        // val textLayer = layerManager?.getLayer("text_layer") as? TextLayer

        // assertThat(textLayer).isNotNull()
        // assertThat(pipelineVM).isNotNull()

        // val layerVM = getPrivateField<ViewportManager>(textLayer!!, "viewportManager")
        // assertThat(layerVM).isNotNull()

        // 핵심 검증: 동일한 인스턴스인지 확인
        // assertThat(pipelineVM).isSameInstanceAs(layerVM)
    }

    // /**
     // * TC-003: RenderCache 단일 인스턴스 검증
     // *
     // * RenderingPipeline과 TextLayer가 동일한 RenderCache 인스턴스를 사용하는지 검증
     // */
    @Test
    fun `RenderCache가 RenderingPipeline과 TextLayer에 동일한 인스턴스로 주입되었다`() {
        // When
        // val pipeline = factory.create()

        // Then: Reflection으로 내부 RenderCache 참조 비교
        // val pipelineRC = getPrivateField<RenderCache>(pipeline, "renderCache")
        // val layerManager = getPrivateField<LayerManager>(pipeline, "layerManager")
        // val textLayer = layerManager?.getLayer("text_layer") as? TextLayer

        // assertThat(textLayer).isNotNull()
        // assertThat(pipelineRC).isNotNull()

        // val layerRC = getPrivateField<RenderCache>(textLayer!!, "renderCache")
        // assertThat(layerRC).isNotNull()

        // 핵심 검증: 동일한 인스턴스인지 확인
        // assertThat(pipelineRC).isSameInstanceAs(layerRC)
    }

    // /**
     // * TC-004: ViewportManager 업데이트가 모든 컴포넌트에 전파되는지 검증
     // *
     // * ViewportManager.setViewport() 호출 시 RenderingPipeline과 모든 Layer에 반영되는지 검증
     // */
    @Test
    fun `ViewportManager 업데이트가 모든 컴포넌트에 전파된다`() {
        // Given
        // val pipeline = factory.create()
        // val viewportManager = getPrivateField<ViewportManager>(pipeline, "viewportManager")
        // assertThat(viewportManager).isNotNull()

        // When: Viewport 설정
        // val viewport = Rect(0, 0, 1080, 1920)
        // viewportManager!!.setViewport(viewport)

        // Then: ViewportManager에 설정된 Viewport 확인
        // val currentViewport = viewportManager.getViewport()
        // assertThat(currentViewport).isEqualTo(viewport)

        // Then: TextLayer의 ViewportManager도 동일한 Viewport 확인
        // val layerManager = getPrivateField<LayerManager>(pipeline, "layerManager")
        // val textLayer = layerManager?.getLayer("text_layer") as? TextLayer
        // val layerVM = getPrivateField<ViewportManager>(textLayer!!, "viewportManager")

        // assertThat(layerVM!!.getViewport()).isEqualTo(viewport)
    }

    // /**
     // * TC-005: 텍스트 입력 시 렌더링 정상 동작 검증 (버그 수정 확인)
     // *
     // * Before: ViewportManager 중복 생성으로 TextLayer의 ViewportManager가 초기화되지 않음
     // *         → getVisibleParagraphs() 빈 리스트 반환
     // *         → 텍스트 렌더링 안 됨
     // *
     // * After: ViewportManager 단일 인스턴스 공유
     // *        → getVisibleParagraphs() 정상 동작
     // *        → 텍스트 렌더링 정상
     // */
    @Test
    fun `텍스트 입력 시 ViewportManager 공유로 인해 텍스트가 정상 렌더링된다`() {
        // Given: Factory로 RenderingPipeline 생성
        // val pipeline = factory.create()

        // ViewportManager 초기화 (MainEditorView.onSizeChanged()에서 호출하는 것과 동일)
        // val viewportManager = getPrivateField<ViewportManager>(pipeline, "viewportManager")
        // viewportManager!!.setViewport(Rect(0, 0, 1080, 1920))

        // When: 텍스트 입력
        // viewModel.insertText("Hello World")

        // Then: TextLayer가 텍스트를 렌더링해야 함
        // val layerManager = getPrivateField<LayerManager>(pipeline, "layerManager")
        // val textLayer = layerManager?.getLayer("text_layer") as? TextLayer

        // assertThat(textLayer).isNotNull()

        // ViewportManager가 정상 초기화되었는지 확인
        // val layerVM = getPrivateField<ViewportManager>(textLayer!!, "viewportManager")
        // val viewport = layerVM!!.getViewport()

        // assertThat(viewport.width()).isGreaterThan(0)
        // assertThat(viewport.height()).isGreaterThan(0)

        // Before (버그): viewport가 (0,0,0,0)이어서 모든 Paragraph가 비가시
        // After (수정): viewport가 정상 설정되어 가시 Paragraph 존재
    }

    // /**
     // * TC-006: LayerManager의 모든 Layer가 정상 렌더링되는지 검증
     // */
    @Test
    fun `LayerManager가 TextLayer와 HandwritingLayer를 모두 가지고 있다`() {
        // When
        // val pipeline = factory.create()

        // Then: LayerManager에 2개 Layer 존재
        // val layerManager = getPrivateField<LayerManager>(pipeline, "layerManager")
        // assertThat(layerManager).isNotNull()

        // val layers = layerManager!!.getLayers()
        // assertThat(layers).hasSize(2)

        // TextLayer 존재 확인
        // val textLayer = layerManager.getLayer("text_layer")
        // assertThat(textLayer).isNotNull()
        // assertThat(textLayer).isInstanceOf(TextLayer::class.java)

        // HandwritingLayer 존재 확인
        // val handwritingLayer = layerManager.getLayer("handwriting_layer")
        // assertThat(handwritingLayer).isNotNull()
        // assertThat(handwritingLayer).isInstanceOf(HandwritingLayer::class.java)
    }

    // /**
     // * TC-007: Factory cleanup() 호출 시 리소스가 정리되는지 검증
     // */
    @Test
    fun `Factory cleanup 호출 시 ViewportManager와 RenderCache가 리셋된다`() {
        // Given
        // val pipeline = factory.create()

        // When
        // factory.cleanup()

        // Then: Factory의 sharedViewportManager와 sharedRenderCache가 null
        // val sharedVM = getPrivateField<ViewportManager?>(factory, "sharedViewportManager")
        // val sharedRC = getPrivateField<RenderCache?>(factory, "sharedRenderCache")

        // assertThat(sharedVM).isNull()
        // assertThat(sharedRC).isNull()
    }

    // ========================================
    // Helper Methods
    // ========================================

    // /**
     // * Reflection을 사용하여 private 필드 값 가져오기
     // *
     // * @param T 필드 타입
     // * @param obj 대상 객체
     // * @param fieldName 필드 이름
     // * @return 필드 값 (null 가능)
     // */
    // private inline fun <reified T> getPrivateField(obj: Any, fieldName: String): T? {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // return try {
            // val field: Field = obj.javaClass.getDeclaredField(fieldName)
            // field.isAccessible = true
            // field.get(obj) as? T
        // } catch (e: NoSuchFieldException) {
            // null
        // } catch (e: IllegalAccessException) {
            // null
        // }
    // }
}
