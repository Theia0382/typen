package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.RectF
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * [PageRenderer] 의 표준 구현 — Renderer spec v0.11 §3.3 / §11.2 정합.
 *
 * # 책임
 *
 * 한 [Page] 의 합성 (Background → TextFlow → overlays) 을 결정론적 순서로 sub-renderer
 * 들에게 위임한다. `PermanentPage` / `EphemeralPage` sealed match 후 각 분기의 합성 정책을
 * 적용하며, sub-renderer 5 종 ([TextRenderer] / [StrokeRenderer] / [ShapeRenderer] /
 * [ImageRenderer] / [BackgroundRenderer]) 은 constructor injection 으로 주입된다.
 *
 * # 합성 순서 (결정론, Renderer spec v0.11 §3.3 / §11.2)
 *
 * 1. **Background** — [BackgroundRenderer.render] 호출 (Plain 흰색 fallback).
 * 2. **TextFlow** — Page 종류별 분기:
 *    - [PermanentPage]: 자기 [PermanentPage.flow] 의 모든 paragraph 그리기.
 *    - [EphemeralPage]: 부모 [PermanentPage] lookup ([findParentPermanentPage]) 후
 *      [EphemeralPage.flowRange] 가 가리키는 paragraph 슬라이스만 viewport 처럼 그리기.
 *      orphan EphemeralPage (부모 lookup 실패) 는 [RenderingException] 을 throw 한다.
 * 3. **Overlays** — [Page.overlays] 를 zOrder ascending 으로 정렬 (Kotlin stable sort 의
 *    안정 tiebreaker = 입력 list 순서) 후 sub-renderer 분배:
 *    - [StrokeElement] → [StrokeRenderer.render]
 *    - [ShapeElement] → [ShapeRenderer.render]
 *    - [ImageElement] → [ImageRenderer.render]
 *    `EphemeralPage` 는 `overlays.isEmpty()` 가 invariant (I-EP1) 이므로 본 단계는
 *    자연 skip 된다. `skipElementIds` 에 포함된 element 는 Editor 가 ephemeral 소스로
 *    직접 그리는 중이므로 이중 렌더 방지를 위해 합성에서 제외된다 (Screen 매체 전용).
 *
 * # dirtyRect culling
 *
 * [RenderMediaContext.dirtyRect] 가 non-null 이면 paragraph / overlay 각각의 page-local
 * bounds 와 dirtyRect 의 교차를 검사하여 미교차 시 sub-renderer 호출을 skip 한다.
 * - **paragraph**: 본 메서드 내부에서 paragraph 의 page-local bounds 를 산출 후 dirtyRect
 *   교차 검사. paragraph 미교차 시에도 누적 Y advance 는 정확히 진행하여 후속 paragraph
 *   배치가 정합된다 ("미교차 paragraph 위에 후속 paragraph 가 그려지지 않도록").
 * - **overlay**: [PageElement.bounds] 와 dirtyRect 교차 검사 후 미교차 시 skip.
 *
 * dirtyRect 가 null 이면 culling 없이 모든 paragraph / overlay 를 그린다.
 *
 * # clip 정책 — 순차 2블록
 *
 * `canvas.clipRect` 는 텍스트와 element(overlay) 를 **서로 다른 범위**로 순차 clip 한다 —
 * 중첩이 아니라 완전히 벗은 뒤 재-clip 하는 2블록이다:
 *
 * 1. **텍스트 블록** — [LayoutEngine.computeContentArea] 로 산출한 contentArea 로 clip 한
 *    뒤 TextFlow 를 그리고 restore 한다. margin 영역 침범 방지 (defense-in-depth).
 * 2. **element 블록** — [PageSettings.pageSize] 의 `toRectEMU()` 가 주는 page 전체 extent 로 clip 한 뒤
 *    overlays 를 그리고 restore 한다. 텍스트용 margin 은 overlay 에 적용되지 않는다 —
 *    이미지 / 손글씨 / 도형은 페이지 경계까지 온전히 표시된다.
 *
 * 두 블록은 항상 완전히 분리된 save/clip/restore 쌍이다 (교집합 유지 목적의 중첩 clip
 * 없음) — element 의 실효 clip 이 항상 page bounds 이도록 보장한다. `withClip` private
 * 헬퍼가 이 쌍을 담당하며 try/finally 로 예외 경로에서도 restore 를 보장한다.
 *
 * EMU → pixel 변환에는 [toMediaRect] private 헬퍼를 사용한다. 스칼라 변환 패턴
 * (EMU × dpi / EMU_PER_INCH) 을 채택한 이유: Android [android.graphics.Paint] API 의
 * `textSize` / `strokeWidth` 는 pixel 단위만 지원하므로, `canvas.scale` 로 EMU
 * 좌표계를 그대로 사용하는 buildMediaMatrix 접근은 Paint 속성과 충돌한다.
 *
 * 이 거부는 본 클래스가 EMU→px 변환 **자체**를 `canvas.scale` 로 수행하지 않는다는
 * 것이지, 호출자가 이미 px 로 그려진 페이지 표면을 다른 표면에 맞춰 넣기 위해 추가하는
 * 변환(예: 썸네일 생성기의 표면-정합 `translate`/`scale`, Editor 의 viewport pan/zoom)
 * 까지 금지하는 것은 아니다 — 그런 호출자 층위 변환이 적용된 뒤에도 본 클래스는 여전히
 * `toMediaRect` 스칼라 변환만으로 그린다(내부 산식 자체는 불변).
 *
 * # orphan EphemeralPage 처리 (selective catch)
 *
 * [EphemeralPage] 의 부모 [PermanentPage] 가 [findParentPermanentPage] 로 lookup 되지
 * 않는 경우 (Domain invariant I-D3 위반 — 정상 상태에서는 발생 안 함) [RenderingException]
 * 을 throw 한다. 매체별 호출자 (PdfExporter / Screen / Thumbnail) 가 selective catch
 * 정책에 따라 fail-loud / fail-soft 를 결정한다.
 *
 * # 도메인 명명 — `DefaultPageRenderer`
 *
 * 약식 식별자 (`DPR`, `Renderer`) 사용 금지. Renderer spec v0.11 §11.2 의 도메인 명명 강제.
 *
 * @property layoutEngine [LayoutEngine] 의존성. [LayoutEngine.computeContentArea] /
 *                        [LayoutEngine.getLineLayout] 만 사용한다.
 * @property textRenderer paragraph 단위 sub-renderer.
 * @property strokeRenderer 손글씨 sub-renderer.
 * @property shapeRenderer 도형 sub-renderer.
 * @property imageRenderer 이미지 sub-renderer.
 * @property backgroundRenderer 페이지 배경 sub-renderer.
 *
 * @see PageRenderer
 * @see RenderingPipelineImpl
 * @see RenderMediaContext
 * @see TextRenderer
 * @see StrokeRenderer
 * @see ShapeRenderer
 * @see ImageRenderer
 * @see BackgroundRenderer
 * @see findParentPermanentPage
 */
class DefaultPageRenderer(
    private val layoutEngine: LayoutEngine,
    private val textRenderer: TextRenderer,
    private val strokeRenderer: StrokeRenderer,
    private val shapeRenderer: ShapeRenderer,
    private val imageRenderer: ImageRenderer,
    private val backgroundRenderer: BackgroundRenderer
) : PageRenderer {

    override fun render(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId>
    ) {
        // 1. Background 합성 (Plain 흰색 fallback)
        // Background 는 페이지 전체 영역(그림자 포함, page 밖으로 확장)을 커버하므로
        // Renderer 가 분배하는 어떤 clip 블록보다도 먼저 그린다 (합성층 viewport clip 은 별개 —
        // 소유자는 Editor 합성층이며 Renderer 는 분배하지 않는다).
        backgroundRenderer.render(canvas, page.pageSettings, mediaContext)

        val dpi = mediaContext.dpi
        val contentAreaPixel = toMediaRect(layoutEngine.computeContentArea(page.pageSettings), dpi)
        val pageBoundsPixel = toMediaRect(page.pageSettings.pageSize.toRectEMU(), dpi)

        // 2. 텍스트 블록 — contentArea clip (margin 바깥 렌더링 방지, defense-in-depth).
        withClip(canvas, contentAreaPixel) {
            when (page) {
                is PermanentPage -> {
                    renderTextFlow(
                        canvas = canvas,
                        document = document,
                        paragraphs = page.flow.paragraphs,
                        pageSettings = page.pageSettings,
                        mediaContext = mediaContext
                    )
                }
                is EphemeralPage -> {
                    val parent = document.findParentPermanentPage(page.id)
                        ?: throw RenderingException(
                            "Orphan EphemeralPage ${page.id.raw} — " +
                                "no parent PermanentPage found in Document ${document.id.raw}. " +
                                "Domain invariant I-D3 violated."
                        )
                    val viewportParagraphs = sliceViewportParagraphs(
                        parentParagraphs = parent.flow.paragraphs,
                        flowRange = page.flowRange
                    )
                    renderTextFlow(
                        canvas = canvas,
                        document = document,
                        paragraphs = viewportParagraphs,
                        pageSettings = page.pageSettings,
                        mediaContext = mediaContext
                    )
                }
            }
        }

        // 3. element 블록 — page-bounds clip (무조건 실행, overlays 0 이어도 계약 균일).
        // 텍스트 블록을 완전히 벗은(restore) 뒤 재-clip 하는 것이지 중첩이 아니다 — element 의
        // 실효 clip 이 항상 page bounds 하나이도록 보장한다 (zOrder ascending — Kotlin stable
        // sort 안정 tiebreaker = list 순서). EphemeralPage 는 overlays.isEmpty() (I-EP1) 이므로
        // sub-renderer 호출은 자연 skip 되지만 clip 계약 자체는 균일하다. skipElementIds 에
        // 포함된 element 는 Editor 가 ephemeral 소스로 직접 그리는 중이므로 이중 렌더 방지를
        // 위해 합성에서 제외한다 (Screen 매체 전용, default emptySet).
        withClip(canvas, pageBoundsPixel) {
            renderOverlays(canvas, page.overlays, mediaContext, skipElementIds)
        }
    }

    /**
     * `canvas.save()` → `canvas.clipRect(clip)` → [block] → `canvas.restore()` 쌍을
     * 예외 안전하게 실행한다.
     *
     * [block] 안에서 예외가 발생해도 `finally` 가 restore 를 보장한다 — save 스택 불균형을
     * 원천 차단한다 (orphan EphemeralPage 의 [RenderingException] 전파 경로 포함).
     */
    private inline fun withClip(canvas: Canvas, clip: RectF, block: () -> Unit) {
        canvas.save()
        canvas.clipRect(clip)
        try {
            block()
        } finally {
            canvas.restore()
        }
    }

    /**
     * [EphemeralPage.flowRange] 가 가리키는 부모 [PermanentPage.flow] 의 paragraph 슬라이스
     * 를 추출한다.
     *
     * # 슬라이스 정책
     *
     * [com.starpiece.docunote.domain.document.model.FlowRange] 는 char-level 4 필드를
     * 보유하나, 현재 [TextRenderer] interface 는 paragraph 단위 진입점만 노출한다.
     * 따라서 본 메서드는 paragraph-level 슬라이스만 추출한다:
     *
     * - **endCharInPara == 0** 케이스 (paragraph 경계 자연 정렬):
     *   `[startParaIndex, endParaIndex)` 의 paragraph 들을 반환.
     * - **endCharInPara > 0** 케이스 (paragraph 가 여러 EphemeralPage 에 걸침):
     *   endParaIndex 에 위치한 paragraph 도 포함하여 `[startParaIndex, endParaIndex + 1)` 반환.
     *   paragraph 안 char-level clipping 은 향후 [TextRenderer] 가 line-by-line 진입점을
     *   추가할 때 적용된다.
     *
     * # 안전성
     *
     * 결과 인덱스가 부모 paragraph list 의 size 를 초과하지 않도록 [coerceAtMost] 로 클램프
     * 한다. invariant I-EP4 가 성립한 정상 Document 에서는 클램프가 발생하지 않으나,
     * defensive copy 정책으로 안전 영역을 보장한다.
     */
    private fun sliceViewportParagraphs(
        parentParagraphs: List<Paragraph>,
        flowRange: com.starpiece.docunote.domain.document.model.FlowRange
    ): List<Paragraph> {
        val effectiveEndParaIndex = if (flowRange.endCharInPara > 0) {
            (flowRange.endParaIndex + 1).coerceAtMost(parentParagraphs.size)
        } else {
            flowRange.endParaIndex.coerceAtMost(parentParagraphs.size)
        }
        val effectiveStartParaIndex = flowRange.startParaIndex
            .coerceAtLeast(0)
            .coerceAtMost(effectiveEndParaIndex)
        return parentParagraphs.subList(effectiveStartParaIndex, effectiveEndParaIndex)
    }

    /**
     * [paragraphs] 시퀀스를 [pageSettings] 의 contentArea 안에 누적 배치하여 그린다.
     *
     * # 누적 좌표 산출
     *
     * - contentArea = [LayoutEngine.computeContentArea] (page-local EMU, margins 적용 후).
     * - paragraph 의 page-local top Y = `contentArea.top + accumulatedY + spaceBefore` (EMU).
     * - paragraph 의 page-local bottom Y = top + lineLayout.totalHeight.
     * - 다음 paragraph 의 누적 Y advance = spaceBefore + totalHeight + spaceAfter
     *   (spec v0.3 §3.3: paraHeightTotal = spaceBefore + totalHeight + spaceAfter).
     *
     * # cache miss 정책
     *
     * [LayoutEngine.getLineLayout] 가 null 을 반환하면 (Tier 1 캐시 miss + Document 안
     * paragraph 미발견 케이스) Renderer 는 강제 산출하지 않고 paragraph 자체를 skip 한다 —
     * 호출자 (RenderingPipeline 의 layout 단계) 가 layout 을 사전 계산할 책임이 있다.
     *
     * # dirtyRect culling
     *
     * [RenderMediaContext.dirtyRect] 가 non-null 이면 paragraph 의 page-local bounds 와
     * 교차 검사 후 미교차 시 [TextRenderer.renderParagraph] 호출을 skip 한다. 누적 Y
     * advance 는 정확히 진행한다 (후속 paragraph 배치 정합).
     */
    private fun renderTextFlow(
        canvas: Canvas,
        document: Document,
        paragraphs: List<Paragraph>,
        pageSettings: PageSettings,
        mediaContext: RenderMediaContext
    ) {
        val contentArea = layoutEngine.computeContentArea(pageSettings)
        val contentWidthEmu = contentArea.width
        val dirtyRect = mediaContext.dirtyRect
        // ParagraphLineLayout.totalHeight 가 Long 이므로 accumulatedY 도 Long 으로 widening
        // (paragraph 합산 누적이 Int.MAX 안전 영역 초과 가능).
        var accumulatedY = 0L  // EMU, contentArea.top 기준 누적 advance

        for (paragraph in paragraphs) {
            // LayoutEngine.getLineLayout(contentWidthEmu: Long) 시그니처 정합.
            val lineLayout = layoutEngine.getLineLayout(
                document = document,
                paragraphId = paragraph.id,
                contentWidthEmu = contentWidthEmu
            ) ?: continue  // cache miss — 호출자 책임 (강제 산출 안 함)

            val fmt = paragraph.format
            // spec v0.3 §3.3: spaceBefore 는 paragraph 텍스트 영역 이전에 가산
            accumulatedY += fmt.spaceBefore

            val paragraphTopY = contentArea.top + accumulatedY
            val paragraphHeight = lineLayout.totalHeight
            val paragraphBottomY = paragraphTopY + paragraphHeight

            // dirtyRect culling — paragraph 의 page-local bounds 산출 후 교차 검사
            if (dirtyRect != null) {
                val paragraphBounds = RectEMU(
                    left = contentArea.left,
                    top = paragraphTopY,
                    right = contentArea.left + contentWidthEmu,
                    bottom = paragraphBottomY
                )
                if (!paragraphBounds.intersects(dirtyRect)) {
                    accumulatedY += paragraphHeight + fmt.spaceAfter
                    continue
                }
            }

            val paragraphTopPageLocal = PointEMU(
                x = contentArea.left,
                y = paragraphTopY
            )

            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = paragraph,
                lineLayout = lineLayout,
                visibleLines = 0..lineLayout.lines.lastIndex,
                paragraphTopPageLocal = paragraphTopPageLocal,
                mediaContext = mediaContext
            )

            accumulatedY += paragraphHeight + fmt.spaceAfter
        }
    }

    /**
     * [overlays] 를 zOrder ascending 순서로 정렬한 뒤 sub-renderer 5 종에 분배한다.
     *
     * # zOrder 정렬 안정 tiebreaker
     *
     * Kotlin 의 [sortedBy] 는 stable sort 이므로 같은 zOrder 의 element 들은 입력 list
     * 순서를 그대로 보존한다 (Renderer spec v0.11 §11.2 의 안정 tiebreaker 정합).
     *
     * # dirtyRect culling
     *
     * [RenderMediaContext.dirtyRect] 가 non-null 이면 [PageElement.bounds] 와 교차 검사
     * 후 미교차 시 sub-renderer 호출을 skip 한다.
     *
     * # skipElementIds 제외
     *
     * [skipElementIds] 에 포함된 [ElementId] 를 가진 element 는 합성에서 제외한다. Editor 가
     * 조작 중인 element 의 본체를 ephemeral 소스로 직접 그리는 동안 committed document 의
     * 동일 element 가 이중 렌더되지 않도록 하는 Screen 매체 전용 제외다. 기본값 `emptySet()`
     * 이면 제외 없이 모든 overlay 를 그린다 (PDF / Thumbnail 매체 무영향).
     */
    private fun renderOverlays(
        canvas: Canvas,
        overlays: List<PageElement>,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId>
    ) {
        val sortedOverlays = overlays.sortedBy { it.zOrder }
        val dirtyRect = mediaContext.dirtyRect
        for (element in sortedOverlays) {
            if (element.id in skipElementIds) {
                continue
            }
            if (dirtyRect != null && !element.bounds.intersects(dirtyRect)) {
                continue
            }
            dispatchOverlayElement(canvas, element, mediaContext)
        }
    }

    /**
     * [element] 의 sealed 자식 종류에 따라 sub-renderer 를 분배 호출한다.
     *
     * - [StrokeElement] → [StrokeRenderer.render]
     * - [ShapeElement] → [ShapeRenderer.render]
     * - [ImageElement] → [ImageRenderer.render]
     *
     * `when` 식이 [PageElement] sealed interface 의 모든 자식 (3 종) 을 망라하므로
     * exhaustive 다 — 신규 sealed 자식 추가 시 컴파일 에러로 자연 강제된다.
     */
    private fun dispatchOverlayElement(
        canvas: Canvas,
        element: PageElement,
        mediaContext: RenderMediaContext
    ) {
        when (element) {
            is StrokeElement -> strokeRenderer.render(canvas, element, mediaContext)
            is ShapeElement -> shapeRenderer.render(canvas, element, mediaContext)
            is ImageElement -> imageRenderer.render(canvas, element, mediaContext)
        }
    }

    /**
     * [RectEMU] 를 매체 DPI 기반 pixel [RectF] 로 변환한다.
     *
     * 스칼라 변환 패턴 (EMU × dpi / EMU_PER_INCH) 을 적용한다. `canvas.scale` 기반의
     * buildMediaMatrix 접근을 채택하지 않는 이유: Android [android.graphics.Paint] API 의
     * `textSize` / `strokeWidth` 는 pixel 단위만 지원하므로, EMU 좌표계를 그대로 Canvas
     * 에 설정하면 Paint 속성 (글자 크기, 선 두께) 이 매체별 DPI 에 맞지 않게 된다.
     * 따라서 sub-renderer 들이 pixel 단위로 직접 그리고, clipping 영역도 pixel 단위로
     * 변환하여 적용한다.
     *
     * @param rectEMU 변환 대상 EMU 직사각형 (page-local 좌표).
     * @param dpi 매체 DPI ([RenderMediaContext.dpi]).
     * @return pixel 단위 [RectF].
     */
    private fun toMediaRect(rectEMU: RectEMU, dpi: Float): RectF {
        return RectF(
            CoordinateSystem.emuToPixel(rectEMU.left, dpi),
            CoordinateSystem.emuToPixel(rectEMU.top, dpi),
            CoordinateSystem.emuToPixel(rectEMU.right, dpi),
            CoordinateSystem.emuToPixel(rectEMU.bottom, dpi)
        )
    }
}
