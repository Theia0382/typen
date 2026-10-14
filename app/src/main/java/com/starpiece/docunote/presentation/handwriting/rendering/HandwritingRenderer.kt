package com.starpiece.docunote.presentation.handwriting.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.compose.screens.layers.BrushPathBuilder
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import com.starpiece.docunote.presentation.rendering.allowsLod
import com.starpiece.docunote.presentation.rendering.strokePointsToDraw

/**
 * 손글씨 렌더러 — Page-First Domain Model.
 *
 * Canvas 에 손글씨 [StrokeElement] (PageElement sealed 자식) 를 렌더링합니다.
 *
 * # 책임
 *
 * - [StrokeElement] → Android [Path] 변환 — 점은 원본(렌더 매체 문맥의 본문 조회)이 있으면 원본, 없으면 화면에서만 LOD
 * - 영구 스트로크 렌더링 (완성된 stroke)
 * - 펜 타입별 렌더링 (PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER)
 *
 * # 도메인 모델
 *
 * 본 renderer 는 [StrokeElement] 만 입력으로 받습니다 (PageElement 종류 분기는 페이지 렌더러가 한다).
 * DeterministicBrush 알고리즘 (Catmull-Rom + variable-width + tangent-continuous caps k=0.75
 * + 4 brush 종류) 을 사용하며, 각 손글씨 stroke 는 독립된 [StrokeElement] 로서
 * [Page.overlays] 안에 직접 보유됩니다 (Page-First 정합). 호출자 (DefaultPageRenderer) 는
 * [Page.overlays] 의 각 [StrokeElement] 마다 [render] 를 호출합니다.
 *
 * # 렌더링 파이프라인
 *
 * 1. [BrushPathBuilder.buildPath] — PenType 분기 Path 산출:
 *    - PEN / HIGHLIGHTER → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간)
 *    - PRESSURE_PEN → [StrokePathGenerator.generateOutlinePath] (variable-width outline,
 *      DeterministicBrush variable-width outline)
 *    - ERASER → null (영구 stroke 안 ERASER 자체 없음)
 * 2. [BrushPathBuilder.configureLivePaint] — Paint 풀 활용 + HIGHLIGHTER cap/join ROUND/ROUND.
 *
 * 본 path 는 [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]
 * 과 동일 helper 활용 — 영구 ↔ 실시간 시각 동등성 자동 보장.
 *
 * # 성능 목표
 *
 * - 60fps (16ms 레이턴시), 120Hz 환경에서 8.3ms 프레임 budget
 * - Paint 풀 (per-PenType reusable [Paint]) GC 압력 0
 * - [reusablePath] in-place reset 활용으로 Path 인스턴스 생성 0
 *
 * DPI 는 생성 인자로 받지 않는다 — 진입점마다 매체 문맥([RenderMediaContext.dpi])에서 읽는다(화면 · PDF ·
 * 썸네일이 같은 클래스를 쓰고, 한 프레임의 dpi 출처가 매체 문맥 하나다).
 *
 * @see StrokeElement
 * @see StrokeRenderer
 * @see BrushPathBuilder
 */
class HandwritingRenderer : StrokeRenderer {

    /**
     * [StrokeRenderer] interface override — 영구 stroke 렌더링 진입점.
     *
     * Page-First Domain Model 의 [StrokeElement] 를 page-local 좌표계 안에서 단일 책임으로
     * 렌더링한다. 호출자 ([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer]) 는
     * 본 메서드 호출 전 [Canvas] 좌표계를 page-local origin 으로 정렬해 둔다.
     *
     * # 렌더링 흐름
     *
     * [BrushPathBuilder] 를 통해 InkPreviewLayer (실시간) 과 동일한 Path 산출 + Paint 설정을
     * 수행하여 영구 ↔ 실시간 시각 동등성을 자동 보장합니다.
     *
     * 1. [BrushPathBuilder.buildPath] — PenType 분기 Path 산출:
     *    - PEN / HIGHLIGHTER → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간)
     *    - PRESSURE_PEN → [StrokePathGenerator.generateOutlinePath] (variable-width outline path)
     *    - ERASER → null (영구 stroke 안 ERASER 자체 0)
     * 2. [BrushPathBuilder.configureLivePaint] — HIGHLIGHTER cap/join ROUND/ROUND.
     *
     * # Paint 풀 활용
     *
     * 본 클래스 안 [PenType] 별 reusable [Paint] 인스턴스를 풀로 활용. 매 frame 신규 [Paint]
     * 인스턴스 생성 0 (GC 압력 회피). [BrushPathBuilder.configureLivePaint] 가 in-place reset +
     * reconfigure.
     *
     * # ERASER 처리
     *
     * 영구 stroke 에서 ERASER stroke 자체 0 — HandwritingViewModel.endLiveStroke 의 ERASER
     * mutation 정합. [BrushPathBuilder.buildPath] / [BrushPathBuilder.configureLivePaint] 의
     * ERASER 분기 (null / false) 를 통해 자동 회피.
     *
     * # mediaContext 흡수
     *
     * [RenderMediaContext.dpi] 가 EMU → pixel 변환의 단일 스칼라다 — 경로 생성기([strokePathGeneratorFor])와
     * Paint 두께가 같은 값을 쓴다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * # 원본 / LOD
     *
     * 점은 [RenderMediaContext.bodies] 에 원본이 있으면 원본, 없으면 화면([RenderMediaContext.target] = Screen)에서만
     * 그 획의 LOD 다. PDF · 썸네일에서 원본이 없으면
     * [com.starpiece.docunote.domain.document.body.BodyUnavailableException] 을 던진다 — 그 매체는 언제나 원본으로
     * 그린다.
     *
     * @param element 렌더링할 [StrokeElement] (penType / color / baseWidth / 원본 키 / LOD).
     * @param mediaContext 매체별 DPI / 색상 공간 / target / 본문 조회.
     */
    override fun render(
        canvas: Canvas,
        element: StrokeElement,
        mediaContext: RenderMediaContext
    ) {
        val points = strokePointsToDraw(element, mediaContext.bodies, mediaContext.target.allowsLod)
        if (points.size == 0) return

        // Step 1 — Path 산출 (BrushPathBuilder helper).
        //   PEN / HIGHLIGHTER → generateCenterPath (Catmull-Rom)
        //   PRESSURE_PEN → generateOutlinePath (variable-width outline)
        //   ERASER → null (영구 stroke 안 ERASER 자체 0)
        //
        //   reusablePath in-place reset 활용 — GC 압력 최소화.
        val path = BrushPathBuilder.buildPath(
            points = points,
            penType = element.penType,
            baseWidth = element.baseWidth,
            strokePathGenerator = strokePathGeneratorFor(mediaContext.dpi),
            reusePath = reusablePath
        ) ?: return  // ERASER 분기 — buildPath null → 본 영구 stroke 진입점에서 도달 0.

        // Step 2 — PenConfig 변환.
        //   StrokeElement 의 penType / color / baseWidth → PenConfig 로 packing.
        //   BrushPathBuilder.configureLivePaint 인자 시그니처 정합.
        val penConfig = PenConfig(
            penType = element.penType,
            color = element.color,
            baseWidth = element.baseWidth
        )

        // Step 3 — Paint 풀 활용 (per-PenType reusable Paint, GC 압력 0).
        //   매 frame 신규 Paint 인스턴스 생성 0. configureLivePaint 가 in-place reset + reconfigure.
        val paint = acquirePaintForPenType(element.penType)
        val configured = BrushPathBuilder.configureLivePaint(
            paint = paint,
            penConfig = penConfig,
            dpi = mediaContext.dpi
        )
        if (!configured) return  // ERASER 분기 — configureLivePaint false → 본 진입점에서 도달 0.

        // Step 4 — 단일 Path drawPath.
        //   호출자 (DefaultPageRenderer) 가 canvas 를 page-local origin 으로 정렬한 상태.
        canvas.drawPath(path, paint)
    }

    /**
     * Paint 풀 — [PenType] 별 reusable [Paint] 인스턴스 반환.
     *
     * 본 클래스 안 미리 생성된 [PenType] 별 [Paint] 인스턴스를 반환.
     * [BrushPathBuilder.configureLivePaint] 가 in-place reset + reconfigure 하므로 호출자는
     * 별도 release 불요.
     *
     * @param penType [StrokeElement.penType].
     * @return 해당 [PenType] 의 reusable [Paint] 인스턴스 (in-place 변경 가능).
     */
    private fun acquirePaintForPenType(penType: PenType): Paint {
        return when (penType) {
            PenType.PEN -> penPaint
            PenType.PRESSURE_PEN -> pressurePenPaint
            PenType.HIGHLIGHTER -> highlighterPaint
            PenType.ERASER -> eraserPaint
        }
    }

    /**
     * 재사용 [Path] 인스턴스 ([render] override 진입점 전용).
     *
     * [BrushPathBuilder.buildPath] 의 `reusePath` 인자로 전달되어 in-place reset + reconfigure
     * 활용. 매 frame 신규 [Path] 인스턴스 생성 0 — GC 압력 최소화.
     */
    private val reusablePath: Path = Path()

    /**
     * Catmull-Rom 보간 + variable-width outline Path 생성기 — 마지막으로 쓴 매체 dpi 의 인스턴스.
     *
     * [BrushPathBuilder.buildPath] 에 전달되어 PenType 별 Path 를 생성합니다. 생성기는 dpi 를 생성 인자로
     * 받으므로, 매체 문맥의 dpi 가 바뀔 때만 다시 만든다([strokePathGeneratorFor]) — 프레임마다 할당하지 않는다.
     *
     * @see StrokePathGenerator
     */
    private var strokePathGenerator: StrokePathGenerator? = null
    private var strokePathGeneratorDpi: Float = Float.NaN

    /** [dpi] 의 [StrokePathGenerator] — 직전과 같은 dpi 면 그 인스턴스를 그대로 쓴다. */
    private fun strokePathGeneratorFor(dpi: Float): StrokePathGenerator {
        val cached = strokePathGenerator
        if (cached != null && strokePathGeneratorDpi == dpi) return cached
        return StrokePathGenerator(dpi).also {
            strokePathGenerator = it
            strokePathGeneratorDpi = dpi
        }
    }

    /**
     * Paint 객체 풀 (재사용).
     *
     * Paint 생성 비용을 줄이기 위해 펜 타입별로 미리 생성해둡니다.
     * [BrushPathBuilder.configureLivePaint] 가 in-place reset + reconfigure 하므로
     * 초기 속성 설정은 사실상 무관하지만, 기본 STROKE 모드로 초기화합니다.
     */
    private val penPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }

    private val pressurePenPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }

    private val highlighterPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
        strokeJoin = Paint.Join.MITER
        isAntiAlias = true
        alpha = 128
    }

    private val eraserPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }
}
