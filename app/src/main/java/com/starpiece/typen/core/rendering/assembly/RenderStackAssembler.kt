package com.starpiece.typen.core.rendering.assembly

import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.core.rendering.BackgroundRendererImpl
import com.starpiece.typen.core.rendering.DefaultPageRenderer
import com.starpiece.typen.core.rendering.FormulaRenderer
import com.starpiece.typen.core.rendering.ImageRenderer
import com.starpiece.typen.core.rendering.RenderingPipeline
import com.starpiece.typen.core.rendering.RenderingPipelineImpl
import com.starpiece.typen.core.rendering.ShapeRenderer
import com.starpiece.typen.core.rendering.StrokeRenderer
import com.starpiece.typen.core.rendering.TextRendererImpl
import com.starpiece.typen.core.rendering.handwriting.rendering.HandwritingRenderer
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import com.starpiece.typen.core.rendering.shape.rendering.ShapeRendererImpl
import com.starpiece.typen.typography.adapter.android.AndroidTextMeasurement
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.typography.adapter.android.PaintPool
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.document.FormulaFontIdentity
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ImageCropGeometry

/**
 * 렌더 스택 조립의 유일한 자리 — 측정 사슬 · 재-layout · sub-renderer 5종 · 페이지 렌더러 · 파이프라인을 한 구성으로 엮는다.
 *
 * 편집 화면 · PDF · 썸네일이 모두 이 클래스로 스택을 얻는다. 매체 사이의 차이는 이미지 비트맵 캐시 하나다 — 편집 화면은
 * 앱 수명 캐시를 넘기고([assemble]), PDF · 썸네일은 호출마다 새 캐시를 쓴다([assembleIsolated]). 구성이 한 곳에만 있으므로
 * 매체마다 다른 sub-renderer 구성이 생길 자리가 없고, 새 sub-renderer 는 [DefaultPageRenderer] 생성자 인자와 이 조립 하나에만
 * 더한다(인자에 기본값을 두지 않으면 여기서 컴파일 오류로 드러난다).
 *
 * # 조립 순서
 *
 * 1. 측정 Paint 풀([PaintPool.measurement] — 측정 정준 DPI 고정) → 텍스트 측정 → 줄바꿈([formulaFonts] 를 넘긴다)
 * 2. [LayoutEngineImpl] — [logger] · [formulaFonts] 를 넘긴다
 * 3. 입력 문서를 그 엔진으로 재-layout 한다 — 렌더러를 만들기 **전**이다. 이 산출이 스택의 유일한 렌더 대상([RenderStack.document])이다
 * 4. sub-renderer 5종 — 텍스트 렌더러는 렌더 시점 매체 문맥 dpi 로 래스터 풀을 만드는 공급 함수를 받고, 이미지 렌더러는 넘겨받은 캐시를 쓴다
 * 5. [DefaultPageRenderer] → [RenderingPipelineImpl]
 *
 * 렌더러는 dpi 를 생성 인자로 받지 않는다 — 래스터 dpi 는 렌더마다 매체 문맥에서 읽는다. 측정 격자는 매체와 무관한 정준 DPI 라
 * 같은 문서는 어느 매체에서도 같은 줄바꿈 · 쪽수를 낸다.
 *
 * # 격리
 *
 * 호출마다 측정 풀부터 파이프라인까지 새 인스턴스 그래프를 만든다. 두 호출이 공유하는 것은 생성 때 받은 [fontResolver] ·
 * [logger] · [formulaFonts] · [formulaRenderer] 와, [assemble] 에 같은 캐시를 넘긴 경우의 그 캐시뿐이다.
 *
 * @property fontResolver 앱 내장 폰트 해석기 — 측정 풀과 텍스트 렌더러의 래스터 풀이 함께 쓴다
 * @property logger 레이아웃 엔진의 진단 로그 출력처. 기본값이 없다 — 빠뜨리면 컴파일이 잡는다
 * @property formulaFonts 수식 엔진에 등록하는 폰트의 정체 — 줄바꿈기와 레이아웃 엔진이 수식의 저장 결과가 지금 폰트에
 *   유효한지 가를 때 쓴다(화면 · PDF · 썸네일 공통). 기본값이 없다
 * @property formulaRenderer 텍스트 렌더러가 수식 결과를 그리는 sub-renderer — 상태가 없어 호출 사이에 공유한다.
 *   기본값이 없다
 * @property cropGeometry 이미지 렌더러가 자른 이미지의 source 배치를 구하는 산식 — 상태가 없어 호출 사이에 공유한다.
 */
class RenderStackAssembler(
    private val fontResolver: FontResolver,
    private val logger: Logger,
    private val formulaFonts: FormulaFontIdentity,
    private val formulaRenderer: FormulaRenderer,
    private val cropGeometry: ImageCropGeometry,
) {

    /**
     * [document] 를 재-layout 하고 그 문서를 그리는 스택을 만든다.
     *
     * 편집 화면이 쓴다 — [imageBitmapCache] 는 앱 수명 캐시로, 편집 화면의 원본 비트맵 준비 · 보존과 같은 인스턴스다.
     *
     * @param document 렌더할 문서 — 이 스택의 엔진으로 재-layout 한 산출이 [RenderStack.document] 가 된다
     * @param imageBitmapCache 이미지 렌더러가 원본 · LOD 비트맵을 디코딩해 담는 캐시
     * @return 새 렌더 스택 — 렌더 대상은 [RenderStack.document] 뿐이다
     */
    fun assemble(document: Document, imageBitmapCache: ImageBitmapCache): RenderStack {
        val measurementPaintPool = PaintPool.measurement(fontResolver)
        val textMeasurement = AndroidTextMeasurement(measurementPaintPool)
        val lineBreaker = LineBreaker(textMeasurement, formulaFonts)
        val layoutEngine: LayoutEngine = LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker,
            logger = logger,
            formulaFonts = formulaFonts,
        )
        val laidOutDocument = layoutEngine.layoutDocument(document)

        val textRenderer = TextRendererImpl(rasterPoolFor = { dpi -> PaintPool.raster(dpi, fontResolver) }, formulaRenderer = formulaRenderer)
        val handwritingRenderer = HandwritingRenderer()
        val shapeRenderer = ShapeRendererImpl()
        val imageRenderer = ImageRendererImpl(imageBitmapCache, cropGeometry)
        val backgroundRenderer = BackgroundRendererImpl()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = layoutEngine,
            textRenderer = textRenderer,
            strokeRenderer = handwritingRenderer,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            backgroundRenderer = backgroundRenderer,
        )

        return RenderStack(
            document = laidOutDocument,
            layoutEngine = layoutEngine,
            pipeline = RenderingPipelineImpl(pageRenderer),
            strokeRenderer = handwritingRenderer,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            measurementPaintPool = measurementPaintPool,
        )
    }

    /**
     * 호출마다 새 이미지 비트맵 캐시로 [assemble] 한다 — PDF 내보내기 · 썸네일 생성처럼 한 번 그리고 버리는 매체가 쓴다.
     *
     * 호출 사이에 공유되는 렌더 · 레이아웃 인스턴스가 없고, 편집 화면의 캐시와 세션을 건드리지 않는다.
     *
     * @param document 렌더할 문서
     * @return 새 렌더 스택
     */
    fun assembleIsolated(document: Document): RenderStack = assemble(document, ImageBitmapCache())
}

/**
 * [RenderStackAssembler] 가 만든 렌더 스택 — 렌더 대상 문서와 그 문서를 그리는 인스턴스 묶음.
 *
 * 렌더할 문서는 [document] 뿐이다. 조립 함수에 넘긴 원본은 이 스택의 엔진으로 재-layout 되기 전의 문서라 그 안의 line 경계 ·
 * `flowRange` 는 다른 엔진의 산출일 수 있다 — 그대로 그리면 엔진 사이 경계 불일치가 생긴다.
 *
 * @property document 입력 문서를 [layoutEngine] 으로 재-layout 한 산출 — 이 스택의 유일한 렌더 대상
 * @property layoutEngine 재-layout · 렌더 · 질의가 함께 쓰는 엔진(합성 타입 그대로 쥔다)
 * @property pipeline 매체 무관 렌더 진입점
 * @property strokeRenderer 파이프라인 안의 획 렌더러와 같은 인스턴스 — 편집 화면이 올가미 묶음 이동 미리보기에 쓴다
 * @property shapeRenderer 파이프라인 안의 도형 렌더러와 같은 인스턴스 — 편집 화면이 미리보기 · 핸들 · 되돌림 강조에 쓴다
 * @property imageRenderer 파이프라인 안의 이미지 렌더러와 같은 인스턴스 — 편집 화면이 핸들 · crop 미리보기 · 배치 고스트에 쓴다
 * @property measurementPaintPool 측정 Paint 풀 — 가드 관측 전용이다. 측정은 [layoutEngine] 의 텍스트 측정 경유로만 하고, 이
 *   필드에서 Paint 를 꺼내 쓰는 소비자를 붙이지 않는다
 */
class RenderStack internal constructor(
    val document: Document,
    val layoutEngine: LayoutEngine,
    val pipeline: RenderingPipeline,
    val strokeRenderer: StrokeRenderer,
    val shapeRenderer: ShapeRenderer,
    val imageRenderer: ImageRenderer,
    internal val measurementPaintPool: PaintPool,
)
