package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.displayBoundsEmu
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.shape.model.FillStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import com.starpiece.docunote.presentation.rendering.strokePointsToDraw

/**
 * 되돌림(Undo/Redo) 강조가 element 종류별로 그리는 **표시 기하** — page-local EMU 좌표 전용
 * (Android 타입 의존 0).
 *
 * [PageElement] 의 표시 rect([displayBoundsEmu])는 뷰포트 착지에는 항상 충분하지만("전체가
 * 화면에 들어왔는가"), 강조가 "무엇이 바뀌었는지" 를 보여주려면 종류별 실제 윤곽이 필요하다 —
 * 획은 잉크 경로, 도형은 자기 윤곽, 이미지는 회전 사각형. 이 sealed type 이 그 형상 종류를
 * 표현하고, [revealBandShapes] 가 [PageElement] 로부터 이를 분류한다.
 *
 * @see revealBandShapes
 * @see buildRevealDrawItems
 */
internal sealed interface RevealBandShape {
    /** 단순 채움 사각형 — 텍스트 줄 rect · WholePage 본문 영역 · 형상 정책의 폴백. */
    data class Rect(val rect: RectEMU) : RevealBandShape

    /** 손글씨 스트로크 — 잉크 경로를 재사용해 글로우로 그린다. */
    data class Stroke(val element: StrokeElement) : RevealBandShape

    /**
     * 도형 — [ShapeRenderer.render] 에 강조 스타일 사본을 위임해 자기 윤곽으로 그린다.
     *
     * @property fallbackRect [element.geometry] 가 유효(`validate`)하지만 draw 시점에
     *   `shapeRenderer` 를 구할 수 없을 때 쓰는 폴백 — [element.displayBoundsEmu] 를
     *   분류 시점에 미리 실어 draw 람다 안 산식을 0으로 만든다.
     */
    data class Shape(val element: ShapeElement, val fallbackRect: RectEMU) : RevealBandShape

    /** 회전·스케일이 반영된 이미지 표시 윤곽(둘레 순서 4 꼭짓점). */
    data class Quad(val corners: List<PointEMU>) : RevealBandShape
}

/**
 * 강조 띠의 총 폭 가산량(pt, 편측 확장은 그 절반) — 획·도형 경로의 글로우 여유.
 *
 * 기본 펜 `baseWidth = 2.0pt` 기준 총 8pt(≈2.8mm) 띠가 되어, 잉크가 남은 되돌림(이동·스타일
 * undo)에서는 잉크 밖으로 띠가 보이고 잉크가 사라진 되돌림(삽입 Undo)에서도 인지 가능한 폭의
 * 발광 띠가 남는다. 획은 이 값을 draw 항의 선 두께에 직접 싣고([buildRevealDrawItems]), 도형은
 * 원본 스타일 그대로 [ShapeRenderer.render] 의 `strokeWidthMarginPt` 로 넘겨 렌더러가 두께에만
 * 더한다([drawRevealHighlightContent]). 본 파일이 단독 소유 — 실기기 검증 뒤 조정이 필요하면 이
 * 상수만 바꾸고, 같은 값을 손계산 리터럴로 봉인한 `RevealBandGeometryRenderTest` 의 기대값(획 두께
 * `8f`, 도형 렌더러에 넘기는 여유 `6f`, 실 렌더러로 그린 도형 두께 `8.0`, 상수 단언)과
 * renderer Spec §23.4 의 현행 값 문면을 함께 고친다.
 */
internal const val REVEAL_GLOW_MARGIN_PT: Float = 6f

/**
 * [elements] 각각을 종류별 표시 형상으로 분류한다 — sealed `when` 에 `else` 가 없어 [PageElement]
 * 에 새 자식이 추가되면 컴파일이 실패한다(fail-loud, 표시 경로가 필요 없는 종류의 최소 구현은
 * `Rect(displayBoundsEmu())` 한 줄).
 *
 * - [StrokeElement] → [RevealBandShape.Stroke] (ERASER 등 path 산출 불가 종류의 폴백은
 *   [buildRevealDrawItems] 가 draw 시점 정보로 처리한다 — 여기서는 분류만).
 * - [ShapeElement] → `geometry.validate(shapeType)` 가 실패하면(예: `.dnote` 역직렬화로만 도달
 *   가능한 최소 꼭짓점 미달 도형) [RevealBandShape.Rect] 폴백, 통과하면 [RevealBandShape.Shape].
 *   `renderShapeElement` 가 실패 시 조용히 아무것도 그리지 않으므로(draw 결과로는 알 수 없다)
 *   호출 **전** 여기서 선판정한다.
 * - [ImageElement] → [RevealBandShape.Quad] — 꼭짓점 변환은
 *   [com.starpiece.docunote.domain.layout.model.ElementTransform.transformedCorners] 한 곳만
 *   소비한다(presentation 안 꼭짓점 변환 산식 0).
 *
 * @param elements 강조 대상 element list([com.starpiece.docunote.domain.editor.RevealArea.Overlays]
 *   가 싣는 값).
 * @return 종류별로 분류된 표시 형상 list, [elements] 와 순서·크기가 같다.
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
internal fun revealBandShapes(elements: List<PageElement>): List<RevealBandShape> =
    elements.map { element ->
        when (element) {
            is StrokeElement -> RevealBandShape.Stroke(element)
            is ShapeElement ->
                if (element.geometry.validate(element.shapeType)) {
                    RevealBandShape.Shape(element, fallbackRect = element.displayBoundsEmu())
                } else {
                    RevealBandShape.Rect(element.displayBoundsEmu())
                }
            is ImageElement -> RevealBandShape.Quad(element.transform.transformedCorners(element.bounds))
        }
    }

/**
 * 도형 강조의 스타일 사본 — 원본 [source] 위에 강조 색([argb], 알파 포함)만 얹은 새 [ShapeStyle] 을
 * 반환한다. 폭은 원본 그대로 두고, 글로우 여유([REVEAL_GLOW_MARGIN_PT])는
 * [ShapeRenderer.render] 의 `strokeWidthMarginPt` 입력으로 그릴 때만 더한다 — 경로 형상·화살촉
 * 길이·dash 간격 같은 폭 종속 기하가 이 스타일 사본의 가산된 폭을 삼켜 버리지 않도록, 여유의 통로를
 * 렌더러 입력 하나로 좁힌다.
 *
 * `dashPattern` 은 원본이 점선이라도 [LineDash.SOLID] 로 강제한다 — 강조는 끊기지 않는 면이어야
 * 하고, 점선을 유지하면 `LinePaintConfigurator.configure` 가 프레임마다 `DashPathEffect` 를 새로
 * 할당한다. `capStyle`/`joinStyle` 은 원본을 유지해 자기 윤곽을 그대로 따른다.
 *
 * `fillStyle.alpha` 는 [argb] 의 알파 성분을 그대로 옮긴다 — `configureFillPaint` 가 `color` 대입
 * 뒤 `alpha` 를 `fillStyle.alpha` 로 덮어쓰므로, 알파의 권위는 그 필드다. 열린 도형(LINE·ARROW)은
 * 채움이 그려지지 않으므로 이 필드는 무해하다.
 *
 * @param source 원본 [ShapeElement.style].
 * @param argb 강조 색(alpha 포함 ARGB) — 이번 프레임의 `PEAK_ALPHA × factor` 가 이미 반영된 값.
 * @return 강조용 스타일 사본.
 */
internal fun revealHighlightShapeStyle(source: ShapeStyle, argb: Int): ShapeStyle {
    val alpha = (argb ushr 24) and 0xFF
    return source.copy(
        lineStyle = source.lineStyle.copy(
            color = argb,
            dashPattern = LineDash.SOLID
        ),
        fillStyle = FillStyle(type = FillType.SOLID, color = argb, alpha = alpha)
    )
}

/**
 * [drawRevealHighlightContent] 가 그리는, page-local content pixel 로 이미 변환된 draw 항 —
 * [RevealBandShape] 를 [buildRevealDrawItems] 가 1회 변환한 결과([RevealHighlightLayer] 의
 * `remember` 가 보존해 프레임마다 재변환하지 않는다).
 *
 * [RectItem] 은 [rect] 에 owner page 원점이 이미 가산돼 있다([computePageLocalScreenRects] 와
 * 같은 관용구). [StrokeItem]/[QuadItem]/[ShapeItem] 의 `path`/`element` 좌표는 page-local(owner
 * page 원점 미가산)이며, [drawRevealHighlightContent] 가 `canvas.translate` 로 그 차이를 흡수한다
 * ([InkPreviewLayer]/[ShapeLayer] 와 같은 관용구).
 */
internal sealed interface RevealDrawItem {
    /** 텍스트 줄·WholePage 본문·형상 폴백 — 단순 채움 사각형(owner page 원점 가산 완료). */
    data class RectItem(val rect: RectPx) : RevealDrawItem

    /**
     * 획 글로우 — 잉크 path 를 [paintStyle]/[strokeWidthPx] 로 그린다(PEN/HIGHLIGHTER 는
     * `STROKE` + 잉크 폭 + 여유, PRESSURE_PEN 은 이미 필압이 인코딩된 outline path 를
     * `FILL_AND_STROKE` + 여유 폭만으로 바깥으로 부풀린다).
     */
    data class StrokeItem(
        val path: Path,
        val paintStyle: Paint.Style,
        val strokeWidthPx: Float,
        val ownerPageOriginContentPx: PointPx
    ) : RevealDrawItem

    /**
     * 도형 — draw 시점에 [ShapeRenderer.render] 로 위임한다. `shapeRenderer` 가 없으면
     * [fallbackRect](owner page 원점 가산 완료)로 대신 채운다.
     */
    data class ShapeItem(
        val element: ShapeElement,
        val fallbackRect: RectPx,
        val ownerPageOriginContentPx: PointPx
    ) : RevealDrawItem

    /** 이미지 회전 사각형 — 이미 변환된 4 꼭짓점을 잇는 닫힌 path(page-local px). */
    data class QuadItem(val path: Path, val ownerPageOriginContentPx: PointPx) : RevealDrawItem
}

/**
 * page-local EMU 좌표 [bands] 를 [drawRevealHighlightContent] 가 그릴 수 있는 content pixel
 * 항([RevealDrawItem])으로 1회 변환한다 — [RevealHighlightLayer] 의 `remember` 가 호출해 프레임마다
 * 재변환하지 않는다.
 *
 * page-local EMU → content pixel 변환의 dpi 권위는 두 갈래다 — rect 항·이미지 quad 꼭짓점은
 * [PositionCalculator.getDPI], 획 path·글로우 폭은 [dpi] 파라미터([StrokePathGenerator]·
 * [CoordinateSystem.pointToPixel]). 두 값은 구성상 같다 — [dpi] 는 호출자가
 * `DpiConstants.densityToDpi(LocalDensity.current.density)` 로 얻고 [PositionCalculator.getDPI] 는
 * 같은 함수에 `resources.displayMetrics.density` 를 넣은 값이라 같은 화면 density 에서 유래한다.
 * 도형 항은 [ShapeRenderer] 가 자기 dpi 로 변환하므로 여기서 변환하지 않는다.
 *
 * rect·quad 항은 [PositionCalculator.documentToScreenRect]/[PositionCalculator.documentToScreenPixel]
 * (및 그것을 쓰는 [computePageLocalScreenRects])를 거치지 않고 [CoordinateSystem.emuToPixel] 에
 * [PositionCalculator.getDPI] 를 넣어 직접 변환한다 — 산식은 같지만, 저 경로는 page-local EMU 가
 * 음수가 아님을 전제로 음수를 `IllegalArgumentException` 으로 거부한다. 강조 대상 element 는 이동·
 * 회전에 clamp 가 없어 owner page 왼쪽·위로 돌출할 수 있고(표시 rect·회전 꼭짓점·폴백 사각형이 음수
 * page-local EMU), 그 예외는 Layer 의 `remember` 안에서 앱을 멈춘다. 텍스트 줄·본문 영역 rect 는
 * 음수가 되지 않으므로 이 경로로도 결과가 같다.
 *
 * [RevealBandShape.Stroke] 가 [BrushPathBuilder.buildPath] 로 path 산출에 실패하면(ERASER —
 * outline/center path 어느 것도 정의되지 않는다) 그 항은 [element] 의 [displayBoundsEmu] 사각형
 * 폴백([RevealDrawItem.RectItem])으로 대체된다. 대상 [PageId][com.starpiece.docunote.domain.document.model.PageId]
 * 가 [pageViewports] 에 없으면(뷰포트 밖 page — culling) 그 band 는 빈 항 목록을 낸다.
 *
 * @param bands 산출된 강조 대상(page-local EMU).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list.
 * @param positionCalculator rect·quad 항 변환의 dpi 권위([PositionCalculator.getDPI]).
 * @param dpi 매체 dpi — 획 path 경로([StrokePathGenerator]/[CoordinateSystem.pointToPixel])의 권위.
 * @param bodies 강조하는 획의 원본 조회 — 현재 문서의 위임 조회. 지운 획을 되돌린 강조처럼 지금 문서에 없는 획도
 *   Undo/Redo 이력이 그 원본 키를 쥐어 원본이 남는다. 원본이 없으면 화면 규칙대로 그 획의 LOD 로 그린다.
 * @return 변환된 draw 항 list.
 */
internal fun buildRevealDrawItems(
    bands: List<RevealHighlightBand>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator,
    dpi: Float,
    bodies: BodyLookup
): List<RevealDrawItem> {
    val strokePathGenerator = StrokePathGenerator(dpi)
    val items = mutableListOf<RevealDrawItem>()

    // rect·quad 항의 dpi 권위 — PositionCalculator. 음수 page-local EMU(owner page 밖 돌출)를 거부하지
    // 않도록 documentToScreen* 대신 같은 산식(emuToPixel)을 직접 쓴다(위 KDoc).
    val positionDpi = positionCalculator.getDPI()
    fun emuToPx(emu: Long): Float = CoordinateSystem.emuToPixel(emu, positionDpi)

    fun toScreenRect(rect: RectEMU, origin: PointPx): RectPx = RectPx(
        left = emuToPx(rect.left) + origin.x,
        top = emuToPx(rect.top) + origin.y,
        right = emuToPx(rect.right) + origin.x,
        bottom = emuToPx(rect.bottom) + origin.y
    )

    bands.forEach { band ->
        val origin = pageViewports.firstOrNull { it.page.id == band.pageId }?.pageOriginContentPx
            ?: return@forEach
        band.shapes.forEach { shape ->
            when (shape) {
                is RevealBandShape.Rect ->
                    items += RevealDrawItem.RectItem(toScreenRect(shape.rect, origin))

                is RevealBandShape.Stroke -> {
                    val element = shape.element
                    val points = strokePointsToDraw(element, bodies, lodAllowed = true)
                    val path = BrushPathBuilder.buildPath(
                        points, element.penType, element.baseWidth, strokePathGenerator, Path()
                    )
                    items += if (path == null) {
                        // ERASER — outline/center path 어느 것도 없다(BrushPathBuilder.buildPath
                        // KDoc). 표시 rect 사각형으로 대체한다.
                        RevealDrawItem.RectItem(toScreenRect(element.displayBoundsEmu(), origin))
                    } else if (element.penType == PenType.PRESSURE_PEN) {
                        // 이미 필압이 인코딩된 outline path — FILL_AND_STROKE + 여유 폭만으로
                        // 바깥으로 부풀린다(편측 확장량을 PEN/HIGHLIGHTER 경로와 맞춘다).
                        RevealDrawItem.StrokeItem(
                            path = path,
                            paintStyle = Paint.Style.FILL_AND_STROKE,
                            strokeWidthPx = CoordinateSystem.pointToPixel(REVEAL_GLOW_MARGIN_PT, dpi),
                            ownerPageOriginContentPx = origin
                        )
                    } else {
                        val profile = DeterministicBrush.getProfile(element.penType)
                        val inkWidth = DeterministicBrush.calculateWidth(profile, element.baseWidth, 0f)
                        RevealDrawItem.StrokeItem(
                            path = path,
                            paintStyle = Paint.Style.STROKE,
                            strokeWidthPx = CoordinateSystem.pointToPixel(inkWidth + REVEAL_GLOW_MARGIN_PT, dpi),
                            ownerPageOriginContentPx = origin
                        )
                    }
                }

                is RevealBandShape.Shape ->
                    items += RevealDrawItem.ShapeItem(
                        element = shape.element,
                        fallbackRect = toScreenRect(shape.fallbackRect, origin),
                        ownerPageOriginContentPx = origin
                    )

                is RevealBandShape.Quad -> {
                    val path = Path()
                    shape.corners.forEachIndexed { index, corner ->
                        val x = emuToPx(corner.x)
                        val y = emuToPx(corner.y)
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    items += RevealDrawItem.QuadItem(path, origin)
                }
            }
        }
    }
    return items
}

/**
 * [items] 를 native [canvas] 에 실제로 그리는 draw 본체 — [RevealHighlightLayer] 의 draw 람다가
 * 매 프레임 호출한다(항 자체는 [buildRevealDrawItems] 가 이미 1회 산출해 둔 값).
 *
 * `factor <= 0f` 이면(페이드 종료 이후) 아무것도 그리지 않는다(draw 호출 0 —
 * `RevealBandGeometryRenderTest` 의 `L-S5` 가 봉인한다). [peakArgb] 의 알파 성분에 [factor] 를 곱해
 * 이번 프레임의 최종 alpha 를 산출하고, rect·quad·획 항은 재사용 [paint] 의 필드만 in-place 갱신해
 * 그린다(할당 0). 도형 항은
 * [ShapeRenderer] 가 자기 `Paint` 를 소유하므로 스타일 사본([revealHighlightShapeStyle])과 그것을
 * 실은 [ShapeElement] 사본(명시 생성자 — `id`/`bounds`/`zOrder`/`shapeType`/`geometry`/`transform`
 * 은 원본 인스턴스 그대로, `style` 만 교체)을 프레임마다 구성한다 — `geometry` 인스턴스가 원본과
 * 같으므로 [ShapeRenderer] 의 path 캐시(geometry 서명 key)가 HIT 한다(`Path` 재생성 0). 글로우 여유는
 * [ShapeRenderer.render] 의 `strokeWidthMarginPt` 인자로 전달한다 — 스타일 사본 폭은 원본 그대로다.
 *
 * `shapeRenderer == null` 인 도형 항은 [RevealDrawItem.ShapeItem.fallbackRect] 사각형으로 대신
 * 채운다(draw 람다 안에서 표시 rect 를 다시 계산하지 않는다).
 *
 * @param canvas draw 대상 native [Canvas].
 * @param items [buildRevealDrawItems] 가 산출한 draw 항.
 * @param factor 이번 프레임의 페이드 계수(`0f`..`1f`, [revealFadeFactor] 산출).
 * @param peakArgb 강조 피크 색(alpha 포함 ARGB, `factor` 미반영 — 본 함수가 반영한다).
 * @param paint 재사용 [Paint] 인스턴스(호출자의 `remember` 소유 — 매 프레임 신규 할당 0).
 * @param shapeRenderer 도형 항 렌더 위임 대상. `null` 이면 도형도 사각형 폴백으로 그린다.
 * @param mediaContext [ShapeRenderer.render] 에 그대로 전달하는 매체 컨텍스트.
 */
internal fun drawRevealHighlightContent(
    canvas: Canvas,
    items: List<RevealDrawItem>,
    factor: Float,
    peakArgb: Int,
    paint: Paint,
    shapeRenderer: ShapeRenderer?,
    mediaContext: RenderMediaContext
) {
    if (factor <= 0f) return
    val peakAlpha = (peakArgb ushr 24) and 0xFF
    val scaledAlpha = (peakAlpha * factor).toInt()
    val scaledArgb = (peakArgb and 0x00FFFFFF) or (scaledAlpha shl 24)

    items.forEach { item ->
        when (item) {
            is RevealDrawItem.RectItem -> {
                paint.reset()
                paint.isAntiAlias = true
                paint.style = Paint.Style.FILL
                paint.color = scaledArgb
                paint.alpha = scaledAlpha
                canvas.drawRect(item.rect.left, item.rect.top, item.rect.right, item.rect.bottom, paint)
            }

            is RevealDrawItem.StrokeItem -> {
                canvas.save()
                canvas.translate(item.ownerPageOriginContentPx.x, item.ownerPageOriginContentPx.y)
                paint.reset()
                paint.isAntiAlias = true
                paint.style = item.paintStyle
                paint.strokeWidth = item.strokeWidthPx
                // 잉크(BrushPathBuilder.configureLivePaint — PEN·HIGHLIGHTER ROUND/ROUND)와 같은
                // 끝단·꺾임 — BUTT 이면 글로우가 center path 끝점에서 잘려 잉크의 둥근 끝이 밖으로
                // 튀어나오고, MITER 이면 PRESSURE_PEN outline 모서리에 가시가 돋는다.
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = scaledArgb
                paint.alpha = scaledAlpha
                canvas.drawPath(item.path, paint)
                canvas.restore()
            }

            is RevealDrawItem.QuadItem -> {
                canvas.save()
                canvas.translate(item.ownerPageOriginContentPx.x, item.ownerPageOriginContentPx.y)
                paint.reset()
                paint.isAntiAlias = true
                paint.style = Paint.Style.FILL
                paint.color = scaledArgb
                paint.alpha = scaledAlpha
                canvas.drawPath(item.path, paint)
                canvas.restore()
            }

            is RevealDrawItem.ShapeItem -> {
                if (shapeRenderer == null) {
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.FILL
                    paint.color = scaledArgb
                    paint.alpha = scaledAlpha
                    canvas.drawRect(
                        item.fallbackRect.left,
                        item.fallbackRect.top,
                        item.fallbackRect.right,
                        item.fallbackRect.bottom,
                        paint
                    )
                } else {
                    canvas.save()
                    canvas.translate(item.ownerPageOriginContentPx.x, item.ownerPageOriginContentPx.y)
                    val original = item.element
                    val highlighted = ShapeElement(
                        id = original.id,
                        bounds = original.bounds,
                        zOrder = original.zOrder,
                        shapeType = original.shapeType,
                        geometry = original.geometry,
                        style = revealHighlightShapeStyle(original.style, scaledArgb),
                        transform = original.transform
                    )
                    shapeRenderer.render(
                        canvas, highlighted, mediaContext,
                        strokeWidthMarginPt = REVEAL_GLOW_MARGIN_PT
                    )
                    canvas.restore()
                }
            }
        }
    }
}
