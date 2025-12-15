package com.starpiece.docunote.presentation.rendering.factory

import android.content.Context
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.rendering.BackgroundRenderer
import com.starpiece.docunote.presentation.rendering.CursorRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.TextRenderer
import com.starpiece.docunote.presentation.rendering.ViewportManager
import com.starpiece.docunote.presentation.rendering.cache.RenderCache
import com.starpiece.docunote.presentation.rendering.layer.CompositeRenderer
import com.starpiece.docunote.presentation.rendering.layer.HandwritingLayer
import com.starpiece.docunote.presentation.rendering.layer.LayerManager
import com.starpiece.docunote.presentation.rendering.layer.TextLayer
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel

/**
 * RenderingPipeline Factory 기본 구현
 *
 * 책임:
 * - ViewportManager 단일 인스턴스 생성 및 관리
 * - RenderCache 단일 인스턴스 생성 및 관리
 * - LayerManager 생성 및 Layer 추가
 * - CompositeRenderer 생성
 * - RenderingPipeline 생성 및 조립
 *
 * DI 컨테이너 패턴:
 * - Factory가 모든 의존성의 Single Source of Truth
 * - 생성자 주입으로 의존성 전달
 * - 생명주기 관리 (create, cleanup)
 *
 * Phase 3 Stage 7: 직접 의존성 주입 (ISP 준수)
 * - EditorViewModel 의존성 제거
 * - 필요한 의존성만 정확히 주입받음
 *   - DocumentManager: getDocument()
 *   - CursorViewModel: positionCalculator
 *   - ParagraphViewModel: getParagraphBounds()
 *   - StrokeEngine: getCurrentStroke()
 *
 * Phase 3+: UseCase 레이어 도입 시 의존성 변경, DI 프레임워크 통합 (Hilt/Koin)
 *
 * @property context Android Context (DPI 조회용)
 * @property documentManager DocumentManager (Document 제공)
 * @property cursorViewModel CursorViewModel (PositionCalculator 제공)
 * @property paragraphViewModel ParagraphViewModel (ParagraphBounds 제공)
 * @property strokeEngine StrokeEngine (getCurrentStroke 제공)
 *
 * @see RenderingPipelineFactory
 * @see RenderingPipeline
 */
class RenderingPipelineFactoryImpl(
    private val context: Context,
    private val documentManager: DocumentManager,
    private val cursorViewModel: CursorViewModel,
    private val paragraphViewModel: ParagraphViewModel,
    private val strokeEngine: StrokeEngine
) : RenderingPipelineFactory {

    companion object {
        private const val TAG = "RenderingPipelineFactory"
    }

    // Factory가 관리하는 공유 객체 (DI 컨테이너 역할)
    private var sharedViewportManager: ViewportManager? = null
    private var sharedRenderCache: RenderCache? = null
    private var sharedPaintPool: com.starpiece.docunote.presentation.layout.PaintPool? = null
    private var sharedBackgroundRenderer: BackgroundRenderer? = null

    /**
     * RenderingPipeline 생성
     *
     * 플로우:
     * 1. 공유 객체 생성 (ViewportManager, RenderCache)
     * 2. LayerManager 생성 및 Layer 추가
     * 3. CompositeRenderer 생성
     * 4. RenderingPipeline 생성 및 조립
     * 5. 공유 객체 참조 저장 (cleanup용)
     *
     * @return 완전히 초기화된 RenderingPipeline
     * @throws IllegalStateException PositionCalculator가 초기화되지 않은 경우
     */
    override fun create(): RenderingPipeline {
        Log.d(TAG, "create() - start")

        // 0. 필수 의존성 검증
        val positionCalculator = requireNotNull(cursorViewModel.positionCalculator) {
            "PositionCalculator must be initialized before creating RenderingPipeline"
        }

        val document = documentManager.getDocument()
        val dpi = context.resources.displayMetrics.densityDpi.toFloat()

        // 1. 공유 객체 생성 (DI 컨테이너 패턴)
        val viewportManager = ViewportManager().also {
            sharedViewportManager = it
            Log.d(TAG, "create() - ViewportManager created (single instance)")
        }

        val renderCache = RenderCache().also {
            sharedRenderCache = it
            Log.d(TAG, "create() - RenderCache created (single instance)")
        }

        val paintPool = com.starpiece.docunote.presentation.layout.PaintPool(dpi).also {
            sharedPaintPool = it
            Log.d(TAG, "create() - PaintPool created (single instance)")
        }

        val backgroundRenderer = BackgroundRenderer(positionCalculator).also {
            sharedBackgroundRenderer = it
            Log.d(TAG, "create() - BackgroundRenderer created (single instance)")
        }

        // 2. LayerManager 생성 및 Layer 추가
        val layerManager = createLayerManager(
            document = document,
            dpi = dpi,
            positionCalculator = positionCalculator,
            viewportManager = viewportManager,
            renderCache = renderCache,
            paintPool = paintPool,
            backgroundRenderer = backgroundRenderer
        )

        Log.d(TAG, "create() - LayerManager created with ${layerManager.getLayers().size} layers")

        // 3. CompositeRenderer 생성
        val compositeRenderer = CompositeRenderer(layerManager)

        Log.d(TAG, "create() - CompositeRenderer created")

        // 4. RenderingPipeline 생성 및 조립
        val handwritingRenderer = HandwritingRenderer(dpi)

        // DOCUNOTE-41 Stage 6: PaintPool을 RenderingPipeline에 주입 (SelectionRenderer용)
        val pipeline = RenderingPipeline(
            positionCalculator = positionCalculator,
            textRenderer = TextRenderer(dpi, paintPool),  // ✅ Phase 6 Iteration 2: DPI 주입
            cursorRenderer = CursorRenderer(),
            handwritingRenderer = handwritingRenderer,
            viewportManager = viewportManager,  // ✅ 공유 인스턴스
            renderCache = renderCache,           // ✅ 공유 인스턴스
            layerManager = layerManager,
            compositeRenderer = compositeRenderer,
            paintPool = paintPool,               // ✅ DOCUNOTE-41 Stage 6: SelectionRenderer에 PaintPool 주입
            backgroundRenderer = backgroundRenderer  // ✅ DOCUNOTE-41 Stage 3: 배경 렌더러 주입
        )

        Log.d(TAG, "create() - RenderingPipeline created successfully")

        return pipeline
    }

    /**
     * LayerManager 생성 및 Layer 추가
     *
     * 책임:
     * - LayerManager 생성
     * - TextLayer 생성 및 추가 (Z-Order 100)
     * - HandwritingLayer 생성 및 추가 (Z-Order 200)
     *
     * Phase 2: TextLayer, HandwritingLayer
     * Phase 3+: ShapeLayer, ImageLayer, FormulaLayer 추가
     *
     * DOCUNOTE-69 Stage 3:
     * - PaintPool을 TextRenderer에 주입
     *
     * DOCUNOTE-41 Stage 2:
     * - BackgroundRenderer를 TextLayer에 주입
     *
     * @param document 렌더링할 Document
     * @param dpi 화면 DPI
     * @param positionCalculator 좌표 변환기
     * @param viewportManager 공유 ViewportManager
     * @param renderCache 공유 RenderCache
     * @param paintPool 공유 PaintPool (DOCUNOTE-69)
     * @param backgroundRenderer 공유 BackgroundRenderer (DOCUNOTE-41)
     * @return 초기화된 LayerManager
     */
    private fun createLayerManager(
        document: Document,
        dpi: Float,
        positionCalculator: PositionCalculator,
        viewportManager: ViewportManager,
        renderCache: RenderCache,
        paintPool: com.starpiece.docunote.presentation.layout.PaintPool,
        backgroundRenderer: BackgroundRenderer
    ): LayerManager {
        val layerManager = LayerManager()

        // DOCUNOTE-41 Stage 4: BackgroundRenderer 주입 완료
        val textLayer = TextLayer(
            document = document,
            positionCalculator = positionCalculator,
            textRenderer = TextRenderer(dpi, paintPool),  // ✅ Phase 6 Iteration 2: DPI 주입
            viewportManager = viewportManager,  // ✅ 공유 인스턴스
            renderCache = renderCache,           // ✅ 공유 인스턴스
            backgroundRenderer = backgroundRenderer,  // ✅ DOCUNOTE-41 Stage 4: 배경 렌더러 주입
            getParagraphBounds = { paragraph: Paragraph ->
                paragraphViewModel.getParagraphBounds(paragraph)
            }
        )

        layerManager.addLayer(textLayer)
        Log.d(TAG, "createLayerManager() - TextLayer added")

        // HandwritingLayer 생성 및 추가
        val handwritingRenderer = HandwritingRenderer(dpi)

        val handwritingLayer = HandwritingLayer(
            document = document,
            handwritingRenderer = handwritingRenderer,
            positionCalculator = positionCalculator,
            getCurrentStroke = {
                strokeEngine.getCurrentStroke()
            }
        )

        layerManager.addLayer(handwritingLayer)
        Log.d(TAG, "createLayerManager() - HandwritingLayer added")

        return layerManager
    }

    /**
     * Factory 리소스 정리
     *
     * 책임:
     * - ViewportManager 리셋
     * - RenderCache 리셋
     * - PaintPool 정리 (DOCUNOTE-69)
     * - BackgroundRenderer 참조 해제 (DOCUNOTE-41)
     * - 참조 해제 (메모리 누수 방지)
     *
     * 호출 시점:
     * - EditorActivity.onDestroy()
     * - RenderingPipeline 재생성 전
     */
    override fun cleanup() {
        Log.d(TAG, "cleanup() - start")

        sharedViewportManager?.reset()
        sharedViewportManager = null

        sharedRenderCache?.reset()
        sharedRenderCache = null

        sharedPaintPool?.cleanup()
        sharedPaintPool = null

        sharedBackgroundRenderer = null

        Log.d(TAG, "cleanup() - completed")
    }
}
