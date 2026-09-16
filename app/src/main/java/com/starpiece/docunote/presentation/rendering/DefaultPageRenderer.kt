package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.RectF
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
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
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * [PageRenderer] 의 표준 구현 — Renderer spec §3.3 / §11.2 정합.
 *
 * # 책임
 *
 * 한 [Page] 의 합성 (Background → TextFlow → overlays) 을 결정론적 순서로 sub-renderer
 * 들에게 위임한다. TextFlow 는 [LayoutEngine.computePageTextSlice] 가 반환하는 페이지
 * 표시 슬라이스([PageTextSlice])를 그대로 소비한다 — `PermanentPage` / `EphemeralPage`
 * 종류별 paragraph 슬라이싱과 Y 배치는 전부 도메인(Layout) 이 산출하며, 본 클래스는 그
 * 결과([ParagraphSliceEntry] 목록)를 순서대로 그리기만 한다 (Y 누적·line 산출 코드 보유
 * 안 함). sub-renderer 5 종 ([TextRenderer] / [StrokeRenderer] / [ShapeRenderer] /
 * [ImageRenderer] / [BackgroundRenderer]) 은 constructor injection 으로 주입된다.
 *
 * # 합성 순서 (결정론, Renderer spec §3.3 / §11.2)
 *
 * 1. **Background** — [BackgroundRenderer.render] 호출 (Plain 흰색 fallback).
 * 2. **TextFlow** — [LayoutEngine.computePageTextSlice] 로 [page] 의 표시 슬라이스를
 *    질의한 뒤, 슬라이스의 `ownerPermanentPageId` 로 문단 원본을 소유한 `PermanentPage`
 *    를 [Document.pages] 에서 재해석하고, 그 `PermanentPage.flow.paragraphs` 를 슬라이스
 *    `entries` 순서대로 그린다 ([renderTextFlow]). 슬라이스 질의가 `null` 이면 (page
 *    미발견 또는 orphan EphemeralPage) [RenderingException] 을 throw 한다.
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
 * [RenderMediaContext.dirtyRect] 가 non-null 이면 slice entry / overlay 각각의 page-local
 * bounds 와 dirtyRect 의 교차를 검사하여 미교차 시 sub-renderer 호출을 skip 한다.
 * - **slice entry**: [ParagraphSliceEntry] 가 이미 절대 Y(`topYInContent`)를 싣고
 *   있으므로, culling 은 누적 부기가 불요한 순수 skip 이다 — 미교차 entry 를 건너뛰어도
 *   후속 entry 의 배치는 슬라이스가 이미 확정한 값 그대로다.
 * - **overlay**: [PageElement.bounds] 와 dirtyRect 교차 검사 후 미교차 시 skip.
 *
 * dirtyRect 가 null 이면 culling 없이 슬라이스의 모든 entry / overlay 를 그린다.
 *
 * # clip 정책 — 순차 2블록
 *
 * `canvas.clipRect` 는 텍스트 블록과 element(overlay) 블록을 순차 clip 한다 — 중첩이
 * 아니라 완전히 벗은 뒤 재-clip 하는 2블록이며, **두 블록 모두 [PageSettings.pageSize] 의
 * `toRectEMU()` 가 주는 page 전체 extent 로 clip 한다**. margins 는 레이아웃(텍스트 배치)
 * 의 입력일 뿐 clip 이 아니다 — contentArea 가 강제 1줄·1문자를 전부 담지 못하는 퇴화
 * 구성에서도, 넘친 텍스트는 페이지 경계까지 그대로 보인다.
 *
 * 1. **텍스트 블록** — page bounds 로 clip 한 뒤 TextFlow 를 그리고 restore 한다.
 * 2. **element 블록** — page bounds 로 clip 한 뒤 overlays 를 그리고 restore 한다. 이미지 /
 *    손글씨 / 도형은 텍스트와 마찬가지로 페이지 경계까지 온전히 표시된다.
 *
 * 두 블록을 분리 유지하는 이유는 "element 의 실효 clip 이 텍스트 clip 안에 중첩되지 않는다"
 * 는 구조 불변식이다 — 두 블록이 같은 extent 를 소비하게 된 뒤로는 이 불변식이 clip
 * extent 로는 관측되지 않고, `save`/`clipRect`/`restore` 호출이 정확히 2 회씩·비중첩
 * 순서로 일어난다는 사실로만 관측된다. `withClip` private 헬퍼가 이 쌍을 담당하며
 * try/finally 로 예외 경로에서도 restore 를 보장한다.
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
 * # orphan EphemeralPage / owner 재해석 실패 처리 (selective catch)
 *
 * [LayoutEngine.computePageTextSlice] 가 `null` 을 반환하는 경우 — [page] 가
 * [Document.pages] 에 없거나, `EphemeralPage` 의 부모 `PermanentPage` lookup 이 실패한
 * 경우 (Domain invariant I-D3 위반 — 정상 상태에서는 발생 안 함) — [RenderingException]
 * 을 throw 한다. 슬라이스의 `ownerPermanentPageId` 가 가리키는 `PermanentPage` 가
 * [Document.pages] 안에 없는 경우 (page 와 [document] 인자 불일치 — 프로그래밍 오류) 도
 * 동일하게 [RenderingException] 을 throw 한다 (fail-loud 계약의 균일화). 매체별 호출자
 * (PdfExporter / Screen / Thumbnail) 가 selective catch 정책에 따라 fail-loud /
 * fail-soft 를 결정한다.
 *
 * # 도메인 명명 — `DefaultPageRenderer`
 *
 * 약식 식별자 (`DPR`, `Renderer`) 사용 금지. Renderer spec §11.2 의 도메인 명명 강제.
 *
 * @property layoutEngine [LayoutEngine] 의존성. [LayoutEngine.computeContentArea] /
 *                        [LayoutEngine.getLineLayout] / [LayoutEngine.computePageTextSlice]
 *                        3 종만 사용한다 (인터페이스 의존 — `LayoutEngineImpl` 직접 의존
 *                        없음).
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
        val pageBoundsPixel = toMediaRect(page.pageSettings.pageSize.toRectEMU(), dpi)

        // 슬라이스 질의 — 렌더·hit-test·caret 이 공유하는 표시 슬라이스의 단일 생산자.
        // null = page 가 Document.pages 에 없거나 EphemeralPage 의 부모 lookup 실패
        // (Domain invariant I-D3 위반).
        val slice = layoutEngine.computePageTextSlice(document, page.id)
            ?: throw RenderingException(
                "No PageTextSlice for page ${page.id.raw} in Document ${document.id.raw} — " +
                    "page not found in Document.pages, or orphan EphemeralPage " +
                    "(Domain invariant I-D3 violated)."
            )
        // 슬라이스의 owner 재해석 — 문단 원본을 소유한 PermanentPage. firstOrNull + as? +
        // throw 로 메시지 없는 NoSuchElementException/ClassCastException 을 피하고
        // 위 슬라이스 null 경로와 동일한 fail-loud 계약을 유지한다.
        val owner = document.pages.firstOrNull { it.id == slice.ownerPermanentPageId } as? PermanentPage
            ?: throw RenderingException(
                "Slice owner PermanentPage ${slice.ownerPermanentPageId.raw} not found in " +
                    "Document ${document.id.raw} for page ${page.id.raw}."
            )

        // 2. 텍스트 블록 — page bounds clip (D17=A, 강제 1줄·1문자는 페이지 경계까지 보인다).
        withClip(canvas, pageBoundsPixel) {
            renderTextFlow(
                canvas = canvas,
                document = document,
                ownerParagraphs = owner.flow.paragraphs,
                slice = slice,
                pageSettings = page.pageSettings,
                mediaContext = mediaContext
            )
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
     * 원천 차단한다 (sub-renderer 예외 / `ownerParagraphs` 인덱스 범위 초과 등 [block] 내부
     * throw 경로 포함).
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
     * [slice] 의 [ParagraphSliceEntry] 목록을 순서대로 [ownerParagraphs] 에서 찾아 그린다.
     *
     * # 좌표
     *
     * - contentArea = [LayoutEngine.computeContentArea] (page-local EMU, margins 적용 후).
     * - entry 의 page-local top Y = `contentArea.top + entry.topYInContent`. Y 배치는
     *   [LayoutEngine.computePageTextSlice] 가 이미 확정해 [slice] 에 실어 전달하므로,
     *   본 메서드는 누적 산식(spaceBefore/spaceAfter/totalHeight advance)을 전혀 보유하지
     *   않는다 — 도메인(Layout) 단독 소유.
     * - [TextRenderer.renderParagraph] 에는 entry 의 [ParagraphSliceEntry.visibleLines] 를
     *   그대로 전달한다. 페이지 경계에 걸친 paragraph 는 부모 page 의 entry 가 fit 되는
     *   앞부분 line 범위만, 자식 page 의 entry 가 나머지 뒷부분 line 범위만 각자 담고
     *   있으므로 부모·자식이 정확히 한 번씩만 그려진다 (이중 렌더 없음).
     *
     * # cache miss 정책
     *
     * [LayoutEngine.getLineLayout] 가 null 을 반환하면 (Tier 1 캐시 miss + Document 안
     * paragraph 미발견 케이스) 본 메서드는 강제 산출하지 않고 해당 entry 를 skip 한다 —
     * 호출자 (RenderingPipeline 의 layout 단계) 가 layout 을 사전 계산할 책임이 있다.
     *
     * # dirtyRect culling
     *
     * [RenderMediaContext.dirtyRect] 가 non-null 이면 entry 의 page-local bounds
     * (`topYInContent` ~ `topYInContent + partialHeight`) 와 교차 검사 후 미교차 시
     * [TextRenderer.renderParagraph] 호출을 skip 한다. entry 별 Y 가 이미 절대값이므로
     * 누적 부기가 불요하다 (culling 순수 skip).
     */
    private fun renderTextFlow(
        canvas: Canvas,
        document: Document,
        ownerParagraphs: List<Paragraph>,
        slice: PageTextSlice,
        pageSettings: PageSettings,
        mediaContext: RenderMediaContext
    ) {
        val contentArea = layoutEngine.computeContentArea(pageSettings)
        val contentWidthEmu = contentArea.width
        val dirtyRect = mediaContext.dirtyRect

        for (entry in slice.entries) {
            val paragraph = ownerParagraphs[entry.paraIndex]

            // LayoutEngine.getLineLayout(contentWidthEmu: Long) 시그니처 정합.
            val lineLayout = layoutEngine.getLineLayout(
                document = document,
                paragraphId = paragraph.id,
                contentWidthEmu = contentWidthEmu
            ) ?: continue  // paragraph 미발견 skip — 호출자 책임 (강제 산출 안 함)

            val topYPageLocal = contentArea.top + entry.topYInContent

            // dirtyRect culling — entry 의 page-local bounds 로 교차 검사 (순수 skip, 부기 불요).
            // entryBounds 는 contentArea 폭·부분 높이 기준이라 텍스트 clip 이 page bounds 로
            // 넓어진 지금도 그대로다 — 강제 1줄·1문자가 여백 띠에만 걸친 dirtyRect 는 교차
            // 실패로 skip 된다. 현재 프로덕션 호출부 3곳(EditorCanvas / CanvasThumbnailGenerator /
            // PdfExporterImpl) 이 전건 dirtyRect = null 이라 무발현이지만, 부분 재렌더를
            // 도입하면 이 상자도 page bounds 로 함께 넓혀야 한다.
            if (dirtyRect != null) {
                val entryBounds = RectEMU(
                    left = contentArea.left,
                    top = topYPageLocal,
                    right = contentArea.left + contentWidthEmu,
                    bottom = topYPageLocal + entry.partialHeight
                )
                if (!entryBounds.intersects(dirtyRect)) continue
            }

            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = paragraph,
                lineLayout = lineLayout,
                visibleLines = entry.visibleLines,
                paragraphTopPageLocal = PointEMU(x = contentArea.left, y = topYPageLocal),
                mediaContext = mediaContext
            )
        }
    }

    /**
     * [overlays] 를 zOrder ascending 순서로 정렬한 뒤 sub-renderer 5 종에 분배한다.
     *
     * # zOrder 정렬 안정 tiebreaker
     *
     * Kotlin 의 [sortedBy] 는 stable sort 이므로 같은 zOrder 의 element 들은 입력 list
     * 순서를 그대로 보존한다 (Renderer spec §11.2 의 안정 tiebreaker 정합).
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
