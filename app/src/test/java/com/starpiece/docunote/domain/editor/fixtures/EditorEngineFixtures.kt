package com.starpiece.docunote.domain.editor.fixtures

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.document.model.ParagraphId as ParagraphIdAlias
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PromotionResult
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import com.starpiece.docunote.domain.layout.model.VerticalDirection
import com.starpiece.docunote.domain.layout.model.VisualLineNeighbor
import com.starpiece.docunote.domain.layout.model.VisualLineBounds
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.testImage

/**
 * EditorEngineImpl 단위 테스트 표준 fixture (A — 별도 파일).
 *
 * # 책임
 *
 * - EditorEngineImpl 단위 테스트 (`EditorEngineImplInsertDeleteTest` 등) 전용 fixture.
 * - Mock [LayoutEngine] 제공 — `applyTextFlowChange` 가 입력 Document 를 그대로 반환 (reflow
 *   영향 0 시나리오 단순화).
 * - Document fixture builder 제공 — PermanentPage 1 개 / 2 개 + paragraph N 개 / Run 분할
 *   다양한 초기 상태.
 *
 * # 책임 분리 (PromotionFixtures sibling)
 *
 * - `domain/layout/fixtures/PromotionFixtures.kt` — 격상 시나리오 영역.
 * - 본 fixture — Editor 의 Insert / Delete / Backspace / Format 시나리오 영역.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock 도 동일.
 */
internal object EditorEngineFixtures {

    // =============================================================
    // PageSettings — 단순 시나리오 전용 (reflow 시뮬레이션 무관 — Mock LayoutEngine 사용).
    // =============================================================

    /**
     * 단위 테스트 전용 default PageSettings — A4 + default margins.
     *
     * 본 fixture 의 단위 테스트는 Mock LayoutEngine 을 사용하므로 PageSettings 의 실 layout
     * 영향은 없습니다 (reflow / EphemeralPage 자동 생성·소멸 시뮬레이션 0).
     */
    fun defaultPageSettings(): PageSettings = PageSettings()

    // =============================================================
    // Document builder — 단일 PermanentPage / 2 PermanentPage 시나리오.
    // =============================================================

    /**
     * 단일 PermanentPage + 단일 paragraph + 단일 Run 의 단순 Document 생성.
     *
     * @param paragraphText 초기 paragraph 의 단일 Run 텍스트.
     */
    fun singleParagraphDocument(paragraphText: String): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val runId = RunId.generate()

        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(
                Run(id = runId, text = paragraphText, format = TextFormat())
            )
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = listOf(paragraphId),
            runIds = listOf(runId)
        )
    }

    /**
     * 단일 PermanentPage + N 개 paragraph (각 1 Run) Document.
     */
    fun singlePagePhraseDocument(paragraphTexts: List<String>): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphIds = paragraphTexts.map { ParagraphId.generate() }
        val runIds = paragraphTexts.map { RunId.generate() }

        val paragraphs = paragraphTexts.mapIndexed { index, text ->
            Paragraph(
                id = paragraphIds[index],
                format = ParagraphFormat(),
                runs = listOf(
                    Run(id = runIds[index], text = text, format = TextFormat())
                )
            )
        }
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = paragraphIds,
            runIds = runIds
        )
    }

    /**
     * 단일 paragraph + 다중 Run (각 Run 의 text / format 명시) Document.
     */
    fun singleParagraphMultiRunDocument(runs: List<Pair<String, TextFormat>>): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val runIds = runs.map { RunId.generate() }

        val runEntities = runs.mapIndexed { index, pair ->
            Run(id = runIds[index], text = pair.first, format = pair.second)
        }
        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = runEntities
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = listOf(paragraphId),
            runIds = runIds
        )
    }

    /**
     * 2 개 PermanentPage 각각 단일 paragraph 1 개 (각 1 Run) — cross-PermanentPage 시나리오용.
     *
     * AC3 핵심 검증: cursor 가 page2 의 첫 paragraph 의 charOffset == 0 일 때 Backspace 가
     * NoOp 인지 검증.
     */
    fun twoPermanentPagesDocument(
        page1ParagraphText: String,
        page2ParagraphText: String
    ): DocumentBuilderResult {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val paragraph1Id = ParagraphId.generate()
        val paragraph2Id = ParagraphId.generate()
        val run1Id = RunId.generate()
        val run2Id = RunId.generate()

        val paragraph1 = Paragraph(
            id = paragraph1Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run1Id, text = page1ParagraphText, format = TextFormat()))
        )
        val paragraph2 = Paragraph(
            id = paragraph2Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run2Id, text = page2ParagraphText, format = TextFormat()))
        )
        val page1 = PermanentPage(
            id = page1Id,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph1)),
            ephemeralPageIds = emptyList()
        )
        val page2 = PermanentPage(
            id = page2Id,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph2)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page1, page2),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(page1Id, page2Id),
            paragraphIds = listOf(paragraph1Id, paragraph2Id),
            runIds = listOf(run1Id, run2Id)
        )
    }

    /**
     * 빈 paragraph (runs 가 비어 있는 paragraph) 단일 PermanentPage Document.
     */
    fun emptyParagraphDocument(): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()

        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = emptyList()
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = listOf(paragraphId),
            runIds = emptyList()
        )
    }

    /**
     * Cursor / Selection 빌더 helper — fixture 결과의 첫 paragraph 위치에 cursor 생성.
     */
    fun cursorAt(builder: DocumentBuilderResult, paragraphIndex: Int, charOffset: Int): Cursor {
        val pageId = builder.permanentPageIds.first()
        return Cursor(
            paragraphId = builder.paragraphIds[paragraphIndex],
            charOffset = charOffset
        )
    }

    // =============================================================
    // §5 — AddOverlay 격상 트리거 시나리오 (— AC2)
    // =============================================================

    /**
     * Document — 부모 PermanentPage 1 개 (paragraph 2 개) + 자식 EphemeralPage 1 개
     * (flowRange = paragraph 1 만 가리킴, paragraph 경계 정렬).
     *
     * # 시나리오
     *
     * - parent PermanentPage : paragraphs = ["Hello", "World"]
     * - 자식 EphemeralPage : flowRange = (1, 0, 2, 0) → "World" 만 viewport
     *
     * # AC2 격상 트리거 검증
     *
     * EphemeralPage 의 PageId 를 [EphemeralPageScenario.ephemeralPageId] 로 노출하여
     * `AddOverlay` 시 격상 발동 검증. 격상 후 PageId 승계 (I-FP3) 확인 가능.
     */
    fun ephemeralPageScenarioDocument(): EphemeralPageScenario {
        val parentPermanentPageId = PageId.generate()
        val ephemeralPageId = PageId.generate()
        val paragraph0Id = ParagraphId.generate()
        val paragraph1Id = ParagraphId.generate()
        val run0Id = RunId.generate()
        val run1Id = RunId.generate()

        val paragraph0 = Paragraph(
            id = paragraph0Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run0Id, text = "Hello", format = TextFormat()))
        )
        val paragraph1 = Paragraph(
            id = paragraph1Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run1Id, text = "World", format = TextFormat()))
        )
        val parentPermanentPage = PermanentPage(
            id = parentPermanentPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph0, paragraph1)),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanentPage, ephemeralPage),
            metadata = null
        )
        return EphemeralPageScenario(
            document = document,
            parentPermanentPageId = parentPermanentPageId,
            ephemeralPageId = ephemeralPageId,
            paragraphIds = listOf(paragraph0Id, paragraph1Id),
            runIds = listOf(run0Id, run1Id)
        )
    }

    // =============================================================
    // §8.1 / §4.1 변형 — InsertNewPageAfter / InsertParagraphBreak 시나리오
    // =============================================================

    /**
     * InsertNewPageAfter (anchor PermanentPage + 자식 EphemeralPage N 개) 시나리오.
     *
     * # 시나리오
     *
     * - parent PermanentPage : paragraphs = ["First", "Second"], 자식 EphemeralPage N 개
     *   (각 viewport flowRange 는 [0, 0, 1, 0) — 단순화).
     * - 자식 EphemeralPage 들은 [PermanentPage.ephemeralPageIds] 에 sequence 순서로 등록되며
     *   Document.pages 안에서도 parent 직후에 같은 순서로 연속 배치 (I-D4 정합).
     *
     * # 검증 영역
     *
     * - InsertNewPageAfter 시 anchor 가 parent PermanentPage 인 경우 자식 chain 직후 (parent
     *   index + 1 + childCount) 위치에 새 PermanentPage 가 삽입되는지 검증.
     * - InsertNewPageAfter 시 anchor 가 EphemeralPage child 인 경우에도 parent owner 의
     *   chain 직후 위치 (parent index + 1 + childCount) 에 삽입되는지 검증.
     *
     * @param ephemeralChildCount 자식 [EphemeralPage] 개수 (0 이면 자식 없음).
     */
    fun parentWithEphemeralChildrenScenario(
        ephemeralChildCount: Int
    ): ParentWithEphemeralChildrenScenario {
        require(ephemeralChildCount >= 0) {
            "ephemeralChildCount must be non-negative, was $ephemeralChildCount"
        }
        val parentPermanentPageId = PageId.generate()
        val ephemeralChildIds = List(ephemeralChildCount) { PageId.generate() }
        val paragraph0Id = ParagraphId.generate()
        val paragraph1Id = ParagraphId.generate()
        val run0Id = RunId.generate()
        val run1Id = RunId.generate()

        val paragraph0 = Paragraph(
            id = paragraph0Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run0Id, text = "First", format = TextFormat()))
        )
        val paragraph1 = Paragraph(
            id = paragraph1Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run1Id, text = "Second", format = TextFormat()))
        )
        val parentPermanentPage = PermanentPage(
            id = parentPermanentPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph0, paragraph1)),
            ephemeralPageIds = ephemeralChildIds
        )
        val ephemeralChildren = ephemeralChildIds.map { ephemeralPageId ->
            EphemeralPage(
                id = ephemeralPageId,
                pageSettings = defaultPageSettings(),
                overlays = emptyList(),
                flowRange = FlowRange(
                    startParaIndex = 0, startCharInPara = 0,
                    endParaIndex = 1, endCharInPara = 0
                )
            )
        }
        val orderedPages: List<Page> = listOf(parentPermanentPage) + ephemeralChildren
        val document = Document(
            id = DocumentId.generate(),
            pages = orderedPages,
            metadata = null
        )
        return ParentWithEphemeralChildrenScenario(
            document = document,
            parentPermanentPageId = parentPermanentPageId,
            ephemeralChildIds = ephemeralChildIds,
            paragraphIds = listOf(paragraph0Id, paragraph1Id),
            runIds = listOf(run0Id, run1Id)
        )
    }

    /**
     * InsertParagraphBreak 시나리오 (단일 paragraph + 다중 Run, 각 Run 의 text 명시).
     *
     * # 시나리오
     *
     * - 단일 PermanentPage + 단일 paragraph + 다중 Run.
     * - Run 경계 / Run 중간 split 케이스 모두 커버 가능.
     *
     * # 활용
     *
     * 본 fixture 는 [singleParagraphMultiRunDocument] 의 alias 로 동작합니다 — 가독성을 위해
     * 의 split 시나리오 명명을 별도 노출.
     *
     * @param runs Run 의 (text, format) pair list — 등장 순서로 paragraph 의 runs 가 됨.
     */
    fun multiRunParagraphForSplit(runs: List<Pair<String, TextFormat>>): DocumentBuilderResult =
        singleParagraphMultiRunDocument(runs)

    // =============================================================
    // §5 — overlay element factory (Stroke / Shape / Image — 3 종 동일 path)
    // =============================================================

    /**
     * StrokeElement overlay factory — `AddOverlay` 단위 테스트의 표준 newOverlay 케이스.
     *
     * @param elementId overlay 의 [ElementId] (default: 새 generate).
     * @param bounds Page-local EMU 좌표 (default: (100, 100, 200, 200)).
     */
    fun newStrokeOverlay(
        elementId: ElementId = ElementId.generate(),
        bounds: RectEMU = RectEMU(left = 100, top = 100, right = 200, bottom = 200)
    ): StrokeElement = testStroke(
        id = elementId,
        bounds = bounds,
        zOrder = 0,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 0.5f, timestamp = 1L)
        )
    )

    /**
     * ShapeElement overlay factory — `AddOverlay` 의 ShapeElement 분기 검증.
     *
     * @param elementId overlay 의 [ElementId] (default: 새 generate).
     * @param bounds Page-local EMU 좌표 (default: (300, 100, 500, 300)).
     */
    fun newShapeOverlay(
        elementId: ElementId = ElementId.generate(),
        bounds: RectEMU = RectEMU(left = 300, top = 100, right = 500, bottom = 300)
    ): ShapeElement = ShapeElement(
        id = elementId,
        bounds = bounds,
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = bounds.left, y = bounds.top),
                PointEMU(x = bounds.right, y = bounds.bottom)
            )
        )
    )

    /**
     * ImageElement overlay factory — `AddOverlay` 의 ImageElement 분기 검증.
     *
     * @param elementId overlay 의 [ElementId] (default: 새 generate).
     * @param bounds Page-local EMU 좌표 (default: (600, 100, 800, 400)).
     * @param referenceKey `.dnote` media/ entry key (default: 임의 placeholder).
     */
    fun newImageOverlay(
        elementId: ElementId = ElementId.generate(),
        bounds: RectEMU = RectEMU(left = 600, top = 100, right = 800, bottom = 400),
        referenceKey: String = "media/test-image.png"
    ): ImageElement = testImage(
        id = elementId,
        bounds = bounds,
        zOrder = 0,
        media = testMedia(referenceKey),
        mimeType = "image/png"
    )

    // =============================================================
    // 참고: editor Spec §6 — 흐름(PermanentPage) 여러 개에 걸친 시나리오 fixture
    // =============================================================

    /**
     * [flows] 개수만큼 PermanentPage 를 만들고, 각 PermanentPage 의 흐름에 그 원소(문단 텍스트
     * 목록, 문단마다 Run 1개)를 싣는다 — 빈 [List] 는 문단 0개(빈 흐름) PermanentPage 가 된다.
     *
     * 흐름 횡단 선택·편집(문단 index 가 owner 마다 0 부터 다시 시작하는 시나리오) 검증용 —
     * [twoPermanentPagesDocument] 의 일반화판(PermanentPage 개수·문단 개수 임의).
     *
     * PageSettings·overlay 는 전부 기본값이다 — flow 마다 다른 PageSettings/overlay 가 필요한
     * 시나리오는 이 결과의 해당 PermanentPage 를 직접 교체해 구성한다.
     *
     * @param flows PermanentPage 마다 하나씩, 그 흐름 문단들의 plain text.
     */
    fun multiFlowDocument(vararg flows: List<String>): DocumentBuilderResult {
        val permanentPageIds = mutableListOf<PageId>()
        val paragraphIds = mutableListOf<ParagraphIdAlias>()
        val runIds = mutableListOf<RunId>()

        val pages = flows.map { paragraphTexts ->
            val paragraphs = paragraphTexts.map { text ->
                val runId = RunId.generate()
                val paragraphId = ParagraphId.generate()
                runIds += runId
                paragraphIds += paragraphId
                Paragraph(
                    id = paragraphId,
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = runId, text = text, format = TextFormat()))
                )
            }
            val pageId = PageId.generate()
            permanentPageIds += pageId
            PermanentPage(
                id = pageId,
                pageSettings = defaultPageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = paragraphs),
                ephemeralPageIds = emptyList()
            )
        }

        val document = Document(id = DocumentId.generate(), pages = pages, metadata = null)
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = permanentPageIds,
            paragraphIds = paragraphIds,
            runIds = runIds
        )
    }

    /**
     * 흐름 횡단 선택·편집 표준 시나리오(F3) — 흐름 4개: A `["Hello","Alpha"]` · M
     * `["Mid1","Mid2"]`(overlay 1개 + PageSettings A5) · E `[]`(빈 흐름) · B
     * `["World","Beta"]`.
     *
     * M 의 overlay·PageSettings 는 [multiFlowDocument] 의 가변 인자로 표현할 수 없어, 그 결과의
     * M(두 번째 PermanentPage)만 이 함수가 직접 교체해 싣는다 — 나머지 3개 흐름·문단·Run 은
     * [multiFlowDocument] 그대로다.
     */
    fun crossFlowF3Document(): DocumentBuilderResult {
        val base = multiFlowDocument(
            listOf("Hello", "Alpha"),
            listOf("Mid1", "Mid2"),
            emptyList(),
            listOf("World", "Beta")
        )
        val originalMiddle = base.document.pages[1] as PermanentPage
        val updatedMiddle = PermanentPage(
            id = originalMiddle.id,
            pageSettings = PageSettings(pageSize = PageSize.A5),
            overlays = listOf(newStrokeOverlay()),
            flow = originalMiddle.flow,
            ephemeralPageIds = originalMiddle.ephemeralPageIds
        )
        val updatedPages = base.document.pages.toMutableList().also { it[1] = updatedMiddle }
        val document = Document(
            id = base.document.id,
            pages = updatedPages,
            metadata = base.document.metadata
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = base.permanentPageIds,
            paragraphIds = base.paragraphIds,
            runIds = base.runIds
        )
    }

    /**
     * 전체 선택이 걸친 시각 페이지 전 구간으로 확장되는지(ADR-0136) 검증용 페이지
     * fixture(F3p) — 흐름 A·B 2 개. A 는 자식 [EphemeralPage] 를 가져 시각 페이지 3 장을
     * 만든다.
     *
     * 흐름 A: 문단 `["Hello","Alpha"]`, 자식 `flowRange` = `(1,0)~(2,0)`("Alpha" 표시) — 시각
     * 페이지 PA 는 `(A0,0)~(A0,5)`, EA 는 `(A1,0)~(A1,5)` 를 담는다. 흐름 B: 문단
     * `["World","Beta"]`, 자식 없음 — 시각 페이지 PB 는 `(B0,0)~(B1,4)` 전체를 담는다.
     *
     * [DocumentBuilderResult.paragraphIds] 순서는 `[A0,A1,B0,B1]`. [DocumentBuilderResult.permanentPageIds]
     * 는 `[A,B]`(PermanentPage 2 개뿐) — EphemeralPage EA 의 id 는 `document.pages` 를
     * `EphemeralPage` 로 필터링해 구한다.
     */
    fun crossFlowF3pDocument(): DocumentBuilderResult {
        val flowAId = PageId.generate()
        val flowBId = PageId.generate()
        val childId = PageId.generate()

        val a0Id = ParagraphId.generate()
        val a1Id = ParagraphId.generate()
        val b0Id = ParagraphId.generate()
        val b1Id = ParagraphId.generate()
        val runA0 = RunId.generate()
        val runA1 = RunId.generate()
        val runB0 = RunId.generate()
        val runB1 = RunId.generate()

        val flowA = PermanentPage(
            id = flowAId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(id = a0Id, format = ParagraphFormat(), runs = listOf(Run(id = runA0, text = "Hello", format = TextFormat()))),
                    Paragraph(id = a1Id, format = ParagraphFormat(), runs = listOf(Run(id = runA1, text = "Alpha", format = TextFormat())))
                )
            ),
            ephemeralPageIds = listOf(childId)
        )
        val child = EphemeralPage(
            id = childId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        val flowB = PermanentPage(
            id = flowBId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(id = b0Id, format = ParagraphFormat(), runs = listOf(Run(id = runB0, text = "World", format = TextFormat()))),
                    Paragraph(id = b1Id, format = ParagraphFormat(), runs = listOf(Run(id = runB1, text = "Beta", format = TextFormat())))
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(flowA, child, flowB),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(flowAId, flowBId),
            paragraphIds = listOf(a0Id, a1Id, b0Id, b1Id),
            runIds = listOf(runA0, runA1, runB0, runB1)
        )
    }
}

/**
 * AddOverlay 격상 트리거 시나리오 — Document + 식별자 노출.
 *
 * @property document 시나리오 Document (PermanentPage 1 + EphemeralPage 1).
 * @property parentPermanentPageId EphemeralPage 의 부모 PermanentPage 의 [PageId].
 * @property ephemeralPageId 격상 트리거 대상 EphemeralPage 의 [PageId].
 * @property paragraphIds 부모 PermanentPage 의 paragraph [ParagraphId] 목록 (등장 순서).
 * @property runIds 부모 PermanentPage 의 Run [RunId] 목록 (등장 순서).
 */
internal data class EphemeralPageScenario(
    val document: Document,
    val parentPermanentPageId: PageId,
    val ephemeralPageId: PageId,
    val paragraphIds: List<ParagraphIdAlias>,
    val runIds: List<RunId>
)

/**
 * InsertNewPageAfter 검증용 시나리오 (parent PermanentPage + 자식 EphemeralPage N 개).
 *
 * @property document 시나리오 Document (PermanentPage 1 + EphemeralPage N).
 * @property parentPermanentPageId parent PermanentPage 의 [PageId].
 * @property ephemeralChildIds parent 의 자식 EphemeralPage 들의 [PageId] (등장 순서, 0 개 가능).
 * @property paragraphIds parent PermanentPage 의 paragraph [ParagraphId] 목록 (등장 순서).
 * @property runIds parent PermanentPage 의 Run [RunId] 목록 (등장 순서).
 */
internal data class ParentWithEphemeralChildrenScenario(
    val document: Document,
    val parentPermanentPageId: PageId,
    val ephemeralChildIds: List<PageId>,
    val paragraphIds: List<ParagraphIdAlias>,
    val runIds: List<RunId>
)

/**
 * Document fixture builder 결과 — Document 인스턴스 + 식별자 목록.
 *
 * @property document 생성된 [Document] 인스턴스.
 * @property permanentPageIds 생성된 PermanentPage 의 [PageId] 목록 (등장 순서).
 * @property paragraphIds 생성된 paragraph 의 [ParagraphId] 목록 (등장 순서, 모든 PermanentPage
 *                       의 paragraph 합산).
 * @property runIds 생성된 Run 의 [RunId] 목록 (등장 순서, 모든 paragraph 의 Run 합산).
 */
internal data class DocumentBuilderResult(
    val document: Document,
    val permanentPageIds: List<PageId>,
    val paragraphIds: List<ParagraphIdAlias>,
    val runIds: List<RunId>
)

/**
 * Mock [LayoutEngine] — `applyTextFlowChange` 가 입력 Document 를 그대로 반환 (reflow 영향 0).
 *
 * # 단순화 정책
 *
 * EditorEngineImpl 단위 테스트는 Editor 의 mutation 결과 (Document / Cursor / Selection /
 * outcome) 만 검증하므로, LayoutEngine 의 reflow / EphemeralPage 자동 생성·소멸은 시뮬레이션
 * 하지 않습니다. 본 mock 은 모든 호출을 입력 그대로 통과시키며, 호출 횟수 / 인자만 기록하여
 * 테스트가 verify 할 수 있게 합니다.
 *
 * # 본 영역 외
 *
 * - Auto-Creation / Auto-Disposal / Reflow 시뮬레이션 — [LayoutEngineV2Fixtures]
 * - 격상 시뮬레이션 — [com.starpiece.docunote.domain.layout.fixtures.PromotionFixtures]
 * - Split / Merge 시뮬레이션 — [com.starpiece.docunote.domain.layout.fixtures.SplitMergeFixtures]
 */
internal class StubLayoutEngine : LayoutEngine {

    /**
     * `applyTextFlowChange` 호출 기록 — 단위 테스트가 verify 시 사용.
     */
    val applyTextFlowChangeCalls: MutableList<ApplyTextFlowChangeCall> = mutableListOf()

    /**
     * `promote` 호출 기록 — 단위 테스트가 verify 시 사용 (AC2 검증 영역).
     */
    val promoteCalls: MutableList<PromoteCall> = mutableListOf()

    /**
     * `resolveCaretPosition` 호출 기록 — 단위 테스트가 verify 시 사용 (
     * AC4 검증 영역). identifier-based lookup (paragraphId / charOffset) 의 호출 인자 검증.
     */
    val resolveCaretPositionCalls: MutableList<ParagraphOffsetCall> = mutableListOf()

    /**
     * `locateVisualLine` 호출 기록 — 단위 테스트가 verify 시 사용. 본 stub 은 실 line layout 을
     * 보유하지 않아 항상 null 을 반환하므로, stub 위에서는 수직 이동·bare Home/End 가 NoOp 으로
     * 강등된다 — 호출이 실제로 일어났는지의 검증에 이 기록을 쓴다.
     */
    val locateVisualLineCalls: MutableList<ParagraphOffsetCall> = mutableListOf()

    /**
     * `resolveVerticalNeighbor` 호출 기록 — 단위 테스트가 verify 시 사용. 본 stub 은 항상 null 을
     * 반환한다 ([locateVisualLineCalls] 와 같은 강등 사유).
     */
    val resolveVerticalNeighborCalls: MutableList<ResolveVerticalNeighborCall> = mutableListOf()

    /**
     * `resolveSelectionBounds` 호출 기록 — 단위 테스트가 verify 시 사용 (
     * AC4 검증 영역).
     */
    val resolveSelectionBoundsCalls: MutableList<ResolveSelectionBoundsCall> = mutableListOf()

    /**
     * `hitTestText` 호출 기록 — 단위 테스트가 verify 시 사용 (AC4 검증 영역).
     */
    val hitTestTextCalls: MutableList<HitTestTextCall> = mutableListOf()

    /**
     * `layoutDocument` 호출 기록 — 단위 테스트가 verify 시 사용 (§11.4
     * RollbackToSnapshot 의 전체 재계산 위임 검증 영역).
     *
     * 호출 시점의 [Document] 인스턴스를 그대로 보존 — 테스트가 호출 인자의 referential equality
     * 또는 내용 동등성을 검증할 때 사용.
     */
    val layoutDocumentCalls: MutableList<Document> = mutableListOf()

    /**
     * `layoutDocument` 반환값을 가로채는 훅 — 기본값은 항등(`{ it }`)이라 기존 소비자는
     * 입력 그대로 되돌려받는 현행 거동을 그대로 유지한다.
     *
     * `undo`/`redo` 의 `revealTarget` 산출이 재계산 전 snapshot 문서를 diff 의 `after`
     * 로 쓰는지, 재계산 후 문서를 쓰는지는 일반 fixture 로 구별되지 않는다(두 경우 diff 결과가
     * 같다) — 이 훅에 항등이 아닌 변환을 주입해 두 구현을 실제로 갈라 보이게 한다.
     */
    var layoutDocumentTransform: (Document) -> Document = { it }

    /**
     * `split` 호출 기록 — 단위 테스트가 verify 시 사용 (§8.4
     * SplitPageAtCursor 의 LayoutEngine 위임 검증 영역).
     *
     * 호출 시점의 5-tuple 인자를 [SplitCall] 로 보존 — AC4 (5 인자 정확성) 검증에 사용.
     */
    val splitCalls: MutableList<SplitCall> = mutableListOf()

    /**
     * `merge` 호출 기록 — 단위 테스트가 verify 시 사용 (§8.5
     * MergeAdjacentPages 의 LayoutEngine 위임 검증 영역).
     *
     * 호출 시점의 3-tuple 인자를 [MergeCall] 로 보존 — AC1 (3 인자 정확성) 검증에 사용.
     */
    val mergeCalls: MutableList<MergeCall> = mutableListOf()

    /**
     * `promote` 호출 시 [PromotionFailureException] throw 여부 — failure path 시뮬레이션.
     *
     * - false (default): happy path — EphemeralPage 를 PermanentPage 로 격상 + overlay 추가
     *   후 새 Document 반환. PageId 승계 (I-FP3).
     * - true: 격상 atomic transaction 위반 시뮬레이션 — [PromotionFailureException] throw.
     *
     * 본 mock 의 happy path 는 spec §7.2 의 6-step atomic transaction 의 *결과 형태* 만 시뮬
     * 레이션하며 (격상된 PermanentPage 가 ephemeralPageId 그대로 보유 + newOverlay 추가),
     * cascading reflow 는 호출하지 않습니다 (Editor 단위 테스트 영역에서는 reflow 결과 검증
     * 책임이 아님 — 의 통합 테스트 영역).
     */
    var shouldFailPromotion: Boolean = false

    /**
     * `resolveCaretPosition` 의 시뮬레이션된 응답 — Editor query 메서드 단위 테스트가 권위 응답
     * 의 [CaretPosition.pageId] / rect / baselineOffsetEmu 를 검증할 때 사용.
     *
     * - null (default): paragraph 를 Document 안에서 찾을 수 없는 시뮬레이션 (예: 모델 제거).
     * - non-null: 호출 시 항상 본 인스턴스를 반환.
     */
    var stubCaretPosition: CaretPosition? = null

    /**
     * `resolveSelectionBounds` 의 시뮬레이션된 응답 — Editor query 메서드 단위 테스트가 list size
     * / 각 fragment 를 검증할 때 사용. default emptyList.
     */
    var stubSelectionBounds: List<SelectionFragment> = emptyList()

    /**
     * `hitTestText` 의 시뮬레이션된 응답 — Editor 의 resolveCursorAtPoint 분기 검증용.
     *
     * - null (default): 빈 영역 클릭 시뮬레이션 (cursor 매핑 불가).
     * - non-null: 호출 시 항상 본 인스턴스를 반환 (paragraphId / charOffset 으로 Cursor 매핑).
     */
    var stubTextHitResult: TextHitResult? = null

    /**
     * `split` 호출 시 [SplitFailureException] throw 여부 — failure path 시뮬레이션
     * ( 영역).
     *
     * - false (default): happy path — [splitDocumentResult] 가 설정되어 있으면 그 Document
     *   를 반환, 미설정이면 단순 simulation 결과 (anchor paragraph split + 새 PermanentPage
     *   삽입) 반환.
     * - true: split atomic transaction 위반 시뮬레이션 — [SplitFailureException] throw.
     */
    var shouldFailSplit: Boolean = false

    /**
     * `split` 의 시뮬레이션된 응답 — 사용자 정의 결과 Document ( 영역).
     *
     * - null (default): 단순 simulation (anchor 의 paragraph split + 새 PermanentPage 삽입,
     *   anchor 의 자식 EphemeralPage 들과 overlays 는 anchor 에 그대로 보존, 새 P' 의
     *   ephemeralPageIds / overlays 는 emptyList).
     * - non-null: 호출 시 본 Document 인스턴스를 그대로 반환.
     */
    var splitDocumentResult: Document? = null

    /**
     * `merge` 호출 시 [MergeFailureException] throw 여부 — failure path 시뮬레이션
     * ( 영역).
     *
     * - false (default): happy path — [mergeDocumentResult] 가 설정되어 있으면 그 Document
     *   를 반환, 미설정이면 단순 simulation 결과 (anchor 의 flow.paragraphs ++
     *   merged.flow.paragraphs 결합 + ephemeralPageIds / overlays 결합 + merged 인스턴스
     *   제거) 반환.
     * - true: merge atomic transaction 위반 시뮬레이션 — [MergeFailureException] throw.
     */
    var shouldFailMerge: Boolean = false

    /**
     * `merge` 의 시뮬레이션된 응답 — 사용자 정의 결과 Document ( 영역).
     *
     * - null (default): 단순 simulation (anchor 의 flow.paragraphs ++ merged.flow.paragraphs
     *   + ephemeralPageIds 결합 + overlays 결합 + merged 인스턴스 제거).
     * - non-null: 호출 시 본 Document 인스턴스를 그대로 반환.
     */
    var mergeDocumentResult: Document? = null

    /**
     * `applyTextFlowChange` 한 번의 호출 정보.
     *
     * @property changedPermanentPageIds 호출 시점의 changedPermanentPageIds 인자.
     * @property invalidatedParagraphIds 호출 시점의 invalidatedParagraphIds 인자.
     */
    data class ApplyTextFlowChangeCall(
        val changedPermanentPageIds: Set<PageId>,
        val invalidatedParagraphIds: Set<ParagraphIdAlias>
    )

    /**
     * `promote` 한 번의 호출 정보 — 영역 (AC2 검증).
     *
     * @property ephemeralPageId 호출 시점의 ephemeralPageId 인자.
     * @property newOverlay 호출 시점의 newOverlay 인자 (null 이면 overlay 없는 순수 구조 격상).
     */
    data class PromoteCall(
        val ephemeralPageId: PageId,
        val newOverlay: PageElement?
    )

    /**
     * (paragraphId, charOffset, affinity) 3 필드 호출 정보 — [resolveCaretPositionCalls] (AC4
     * 검증) 와 [locateVisualLineCalls] 가 공유하는 중립 기록 타입이다.
     *
     * @property paragraphId 호출 시점의 paragraphId 인자 (identifier-based lookup SSoT).
     * @property charOffset 호출 시점의 charOffset 인자.
     * @property affinity 호출 시점의 affinity 인자. 기본값 [CursorAffinity.Downstream] — 축을
     *   보지 않는 기존 단언을 호환 유지한다. 기본값을 쓰는 단언은 축을 전혀 검증하지 않으므로,
     *   축 자체는 affinity 를 **명시**하는 단언(`EditorEngineImplSelectPageTextTest` 의 3 leg)
     *   만이 검증한다.
     */
    data class ParagraphOffsetCall(
        val paragraphId: ParagraphIdAlias,
        val charOffset: Int,
        val affinity: CursorAffinity = CursorAffinity.Downstream
    )

    /**
     * `resolveVerticalNeighbor` 한 번의 호출 정보.
     *
     * @property paragraphId 호출 시점의 paragraphId 인자.
     * @property charOffset 호출 시점의 charOffset 인자.
     * @property affinity 호출 시점의 affinity 인자. 기본값 [CursorAffinity.Downstream].
     * @property direction 호출 시점의 direction 인자.
     * @property goalXInContent 호출 시점의 goalXInContent 인자.
     */
    data class ResolveVerticalNeighborCall(
        val paragraphId: ParagraphIdAlias,
        val charOffset: Int,
        val direction: VerticalDirection,
        val goalXInContent: Long,
        val affinity: CursorAffinity = CursorAffinity.Downstream
    )

    /**
     * `resolveSelectionBounds` 한 번의 호출 정보 — 영역 (AC4 검증).
     *
     * @property startParagraphId 호출 시점의 startParagraphId 인자 (정렬된 start).
     * @property startCharOffset 호출 시점의 startCharOffset 인자.
     * @property endParagraphId 호출 시점의 endParagraphId 인자 (정렬된 end).
     * @property endCharOffset 호출 시점의 endCharOffset 인자.
     */
    data class ResolveSelectionBoundsCall(
        val startParagraphId: ParagraphIdAlias,
        val startCharOffset: Int,
        val endParagraphId: ParagraphIdAlias,
        val endCharOffset: Int
    )

    /**
     * `hitTestText` 한 번의 호출 정보 — 영역 (AC4 검증).
     *
     * @property pageId 호출 시점의 pageId 인자 (Coordinate target 의 pageId 보존).
     * @property pointPageLocal 호출 시점의 pointPageLocal 인자.
     */
    data class HitTestTextCall(
        val pageId: PageId,
        val pointPageLocal: PointEMU
    )

    /**
     * `split` 한 번의 호출 정보 — 영역 (LayoutEngine.split 5-tuple 인자 검증).
     *
     * @property document 호출 시점의 document 인자 (paragraph 정렬 후 정합 검증용).
     * @property permanentPageId 호출 시점의 permanentPageId 인자 (anchor PermanentPage).
     * @property splitParaIndex 호출 시점의 splitParaIndex 인자 (분할 시작 paragraph index).
     * @property splitOriginPageId 호출 시점의 splitOriginPageId 인자 (cursor 의 원본 PageId).
     * @property cursorCharOffset 호출 시점의 cursorCharOffset 인자.
     */
    data class SplitCall(
        val document: Document,
        val permanentPageId: PageId,
        val splitParaIndex: Int,
        val splitOriginPageId: PageId,
        val cursorCharOffset: Int
    )

    /**
     * `merge` 한 번의 호출 정보 — 영역 (LayoutEngine.merge 3-tuple 인자 검증).
     *
     * @property document 호출 시점의 document 인자.
     * @property anchorPermanentPageId 호출 시점의 anchorPermanentPageId 인자 (결합 anchor).
     * @property mergedPermanentPageId 호출 시점의 mergedPermanentPageId 인자 (결합 대상 — 흡수 후 제거).
     */
    data class MergeCall(
        val document: Document,
        val anchorPermanentPageId: PageId,
        val mergedPermanentPageId: PageId
    )

    override fun layoutDocument(document: Document): Document {
        layoutDocumentCalls.add(document)
        return layoutDocumentTransform(document)
    }

    override fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphIdAlias>
    ): Document {
        applyTextFlowChangeCalls.add(
            ApplyTextFlowChangeCall(changedPermanentPageIds, invalidatedParagraphIds)
        )
        return document
    }

    override fun computeContentArea(pageSettings: PageSettings): RectEMU {
        // Editor 단위 테스트 영역 외 — 호출 시 즉시 fail (Editor 는 호출하지 않음).
        error("StubLayoutEngine.computeContentArea must not be called from EditorEngineImpl tests")
    }

    override fun getLineLayout(
        document: Document,
        paragraphId: ParagraphIdAlias,
        contentWidthEmu: Long
    ): ParagraphLineLayout? {
        // 정합 — contentWidthEmu: Int → Long 격상.
        error("StubLayoutEngine.getLineLayout must not be called from EditorEngineImpl tests")
    }

    override fun invalidateAllCaches() {
        // Editor 가 cache 무효화를 직접 호출하지는 않으나, no-op 으로 안전 통과.
    }

    // ==================== 본 Stage 외 — Editor 가 호출하지 않음 (호출 시 즉시 fail) ====================

    /**
     * `promote` 시뮬레이션 — 영역 (AC2 검증).
     *
     * # 동작
     *
     * 1. 호출 정보를 [promoteCalls] 에 기록 (spy 카운트 / 인자 검증용).
     * 2. [shouldFailPromotion] 이 true 면 [PromotionFailureException] throw 시뮬레이션.
     * 3. happy path: Document 안에서 [ephemeralPageId] 의 [EphemeralPage] 를 찾아 같은 PageId
     *    를 가진 [PermanentPage] 로 교체 + [newOverlay] non-null 시 그 overlay 추가 후 새
     *    Document 반환. 부모 PermanentPage 의 [PermanentPage.ephemeralPageIds] 에서도 해당
     *    PageId 제거.
     *
     * # 단순화 정책
     *
     * 본 stub 은 격상 결과의 *형태* 만 시뮬레이션 (PageId 승계 + overlay 추가) 하며, cascading
     * reflow / paragraph split / 부모 PermanentPage 의 paragraph 승계 등 격상 atomic
     * transaction 의 6-step 본문은 시뮬레이션하지 않습니다 (Editor 단위 테스트 영역의 책임이
     * 아님 — 의 통합 테스트 영역).
     */
    override fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): PromotionResult {
        promoteCalls.add(PromoteCall(ephemeralPageId, newOverlay))

        if (shouldFailPromotion) {
            throw PromotionFailureException(
                message = "StubLayoutEngine.promote — simulated failure (shouldFailPromotion=true)"
            )
        }

        // 격상 시뮬레이션 — EphemeralPage 를 PageId 승계한 PermanentPage 로 교체 + overlay 추가.
        val targetEphemeralPage = document.pages.firstOrNull { it.id == ephemeralPageId }
        require(targetEphemeralPage is EphemeralPage) {
            "StubLayoutEngine.promote: target page ${ephemeralPageId.raw} must be EphemeralPage " +
                "(actual: ${targetEphemeralPage?.javaClass?.simpleName})"
        }

        val parentPermanentPage = document.pages
            .filterIsInstance<PermanentPage>()
            .firstOrNull { it.ephemeralPageIds.contains(ephemeralPageId) }
        require(parentPermanentPage != null) {
            "StubLayoutEngine.promote: parent PermanentPage of ${ephemeralPageId.raw} must exist " +
                "in Document"
        }

        // 부모 PermanentPage 의 ephemeralPageIds 에서 해당 PageId 제거.
        val updatedParentPermanentPage = PermanentPage(
            id = parentPermanentPage.id,
            pageSettings = parentPermanentPage.pageSettings,
            overlays = parentPermanentPage.overlays,
            flow = parentPermanentPage.flow,
            ephemeralPageIds = parentPermanentPage.ephemeralPageIds.filter { it != ephemeralPageId }
        )

        // 격상된 PermanentPage — PageId 승계 (I-FP3) + overlay 추가.
        // flow / pageSettings 는 단순화된 형태로 EphemeralPage 의 사본을 보유 (실제 LayoutEngine 은
        // FlowRange 가 가리키는 paragraph subset 을 추출).
        val promotedPermanentPage = PermanentPage(
            id = ephemeralPageId,
            pageSettings = targetEphemeralPage.pageSettings,
            overlays = listOfNotNull(newOverlay),
            flow = TextFlow(paragraphs = emptyList()),
            ephemeralPageIds = emptyList()
        )

        val updatedPages: List<Page> = document.pages.map { page ->
            when (page.id) {
                parentPermanentPage.id -> updatedParentPermanentPage
                ephemeralPageId -> promotedPermanentPage
                else -> page
            }
        }
        return PromotionResult(
            document = Document(
                id = document.id,
                pages = updatedPages,
                metadata = document.metadata
            ),
            splitMappings = emptyMap()
        )
    }

    /**
     * 영역 — `split` 시뮬레이션.
     *
     * # 동작
     *
     * 1. 호출 정보를 [splitCalls] 에 기록 (spy 카운트 / 인자 검증용).
     * 2. [shouldFailSplit] 이 true 면 [SplitFailureException] throw 시뮬레이션.
     * 3. [splitDocumentResult] 가 non-null 이면 그 Document 를 그대로 반환.
     * 4. happy path (default): 단순 simulation — anchor [PermanentPage] 의 `flow.paragraphs`
     *    `[0, splitParaIndex)` 를 anchor 에 잔존시키고, `[splitParaIndex, end)` 를 새
     *    [PermanentPage] (PageId.generate, anchor.pageSettings 사본) 의 `flow.paragraphs` 로
     *    이동. anchor 의 [PermanentPage.ephemeralPageIds] 와 [PermanentPage.overlays] 는
     *    anchor 에 그대로 보존, 새 P' 의 ephemeralPageIds / overlays 는 emptyList. 새 P'
     *    는 anchor 의 자식 EphemeralPage chain 직후 위치 (`anchorIndex + 1 +
     *    anchor.ephemeralPageIds.size`) 에 삽입.
     *
     * # 단순화 정책
     *
     * 본 stub 은 분할 결과의 *형태* 만 시뮬레이션 (paragraph 분배 + 새 PermanentPage 삽입)
     * 하며, overlay 분배 / 자식 Ephemeral 분배 / cascading reflow 는 시뮬레이션하지
     * 않습니다 (Editor 단위 테스트 영역의 책임이 아님 — 의 LayoutEngine
     * 통합 테스트 영역).
     */
    override fun split(
        document: Document,
        permanentPageId: PageId,
        splitParaIndex: Int,
        splitOriginPageId: PageId,
        cursorCharOffset: Int
    ): Document {
        splitCalls.add(
            SplitCall(
                document = document,
                permanentPageId = permanentPageId,
                splitParaIndex = splitParaIndex,
                splitOriginPageId = splitOriginPageId,
                cursorCharOffset = cursorCharOffset
            )
        )

        if (shouldFailSplit) {
            throw SplitFailureException(
                message = "StubLayoutEngine.split — simulated failure (shouldFailSplit=true)"
            )
        }

        // 사용자 정의 결과 우선.
        splitDocumentResult?.let { return it }

        // 기본 simulation — anchor paragraph 분배 + 새 PermanentPage 삽입.
        val anchorIndex = document.pages.indexOfFirst { it.id == permanentPageId }
        require(anchorIndex >= 0) {
            "StubLayoutEngine.split: anchor PermanentPage ${permanentPageId.raw} not found"
        }
        val anchorPage = document.pages[anchorIndex]
        require(anchorPage is PermanentPage) {
            "StubLayoutEngine.split: ${permanentPageId.raw} must be PermanentPage " +
                "(actual: ${anchorPage.javaClass.simpleName})"
        }
        require(splitParaIndex in 1 until anchorPage.flow.paragraphs.size) {
            "StubLayoutEngine.split: splitParaIndex $splitParaIndex out of range " +
                "[1, ${anchorPage.flow.paragraphs.size}) for anchor ${permanentPageId.raw}"
        }

        val anchorParagraphsRetained = anchorPage.flow.paragraphs.subList(0, splitParaIndex)
        val anchorParagraphsMoved = anchorPage.flow.paragraphs.subList(
            splitParaIndex, anchorPage.flow.paragraphs.size
        )

        val updatedAnchor = PermanentPage(
            id = anchorPage.id,
            pageSettings = anchorPage.pageSettings,
            overlays = anchorPage.overlays,
            flow = TextFlow(paragraphs = anchorParagraphsRetained.toList()),
            ephemeralPageIds = anchorPage.ephemeralPageIds
        )
        val newPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = anchorPage.pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = anchorParagraphsMoved.toList()),
            ephemeralPageIds = emptyList()
        )

        // 삽입 위치 — anchor 의 자식 EphemeralPage chain 직후 (I-D4 정합).
        val insertIndex = anchorIndex + 1 + anchorPage.ephemeralPageIds.size
        val updatedPages = document.pages.toMutableList().apply {
            // anchor 인스턴스 교체.
            set(anchorIndex, updatedAnchor)
            // 새 PermanentPage 삽입.
            add(insertIndex, newPermanentPage)
        }
        return Document(
            id = document.id,
            pages = updatedPages.toList(),
            metadata = document.metadata
        )
    }

    /**
     * 영역 — `merge` 시뮬레이션.
     *
     * # 동작
     *
     * 1. 호출 정보를 [mergeCalls] 에 기록 (spy 카운트 / 인자 검증용).
     * 2. [shouldFailMerge] 이 true 면 [MergeFailureException] throw 시뮬레이션.
     * 3. [mergeDocumentResult] 가 non-null 이면 그 Document 를 그대로 반환.
     * 4. happy path (default): 단순 simulation —
     *    - anchor [PermanentPage] 의 `flow.paragraphs` 에 merged [PermanentPage] 의
     *      `flow.paragraphs` 를 append.
     *    - anchor 의 [PermanentPage.ephemeralPageIds] 에 merged 의 ephemeralPageIds 를 append.
     *    - anchor 의 [PermanentPage.overlays] 에 merged 의 overlays 를 append.
     *    - merged PermanentPage 인스턴스를 Document.pages 에서 제거 (merged 자체 + merged 의
     *      자식 EphemeralPage 들도 함께 제거).
     *    - anchor 의 pageSettings 보존 (I-FP3).
     *
     * # 단순화 정책
     *
     * 본 stub 은 결합 결과의 *형태* 만 시뮬레이션 (paragraphs / ephemeralPageIds / overlays
     * 결합 + merged 제거) 하며, paragraph Y 좌표 평행 이동 / cascading reflow 등은 시뮬레이션
     * 하지 않습니다 (Editor 단위 테스트 영역의 책임이 아님 — 의 LayoutEngine
     * 통합 테스트 영역).
     */
    override fun merge(
        document: Document,
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ): Document {
        mergeCalls.add(
            MergeCall(
                document = document,
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        if (shouldFailMerge) {
            throw MergeFailureException(
                message = "StubLayoutEngine.merge — simulated failure (shouldFailMerge=true)"
            )
        }

        // 사용자 정의 결과 우선.
        mergeDocumentResult?.let { return it }

        // 기본 simulation — anchor 의 flow.paragraphs / ephemeralPageIds / overlays 에 merged 의
        // 동일 항목 append + merged 인스턴스 + merged 의 자식 EphemeralPage 제거.
        val anchorPage = document.pages.firstOrNull { it.id == anchorPermanentPageId }
        require(anchorPage is PermanentPage) {
            "StubLayoutEngine.merge: anchor ${anchorPermanentPageId.raw} must be PermanentPage " +
                "(actual: ${anchorPage?.javaClass?.simpleName})"
        }
        val mergedPage = document.pages.firstOrNull { it.id == mergedPermanentPageId }
        require(mergedPage is PermanentPage) {
            "StubLayoutEngine.merge: merged ${mergedPermanentPageId.raw} must be PermanentPage " +
                "(actual: ${mergedPage?.javaClass?.simpleName})"
        }

        val combinedParagraphs = anchorPage.flow.paragraphs + mergedPage.flow.paragraphs
        val combinedEphemeralPageIds = anchorPage.ephemeralPageIds + mergedPage.ephemeralPageIds
        val combinedOverlays = anchorPage.overlays + mergedPage.overlays
        val updatedAnchor = PermanentPage(
            id = anchorPage.id,
            pageSettings = anchorPage.pageSettings,
            overlays = combinedOverlays,
            flow = TextFlow(paragraphs = combinedParagraphs),
            ephemeralPageIds = combinedEphemeralPageIds
        )

        // merged 자체 + merged 의 자식 EphemeralPage 들 제거.
        val mergedChildEphemeralIds = mergedPage.ephemeralPageIds.toSet()
        val updatedPages = document.pages.mapNotNull { page ->
            when {
                page.id == anchorPage.id -> updatedAnchor
                page.id == mergedPage.id -> null
                page.id in mergedChildEphemeralIds -> null
                else -> page
            }
        }
        return Document(
            id = document.id,
            pages = updatedPages,
            metadata = document.metadata
        )
    }

    override fun queryCursorPageLocalPosition(
        document: Document,
        pageId: PageId,
        paragraphId: ParagraphIdAlias,
        charOffset: Int
    ): PointEMU? = null

    /**
     * 영역 — 호출 인자 기록 + [stubCaretPosition] 반환.
     *
     * # 단순화 정책
     *
     * 본 stub 은 실 line layout 산출 / paragraph index 기반 좌표 계산을 수행하지 않습니다.
     * 단위 테스트가 [stubCaretPosition] 을 사전 설정한 후 query 결과를 검증하는 구조이며,
     * 호출 인자 (paragraphId / charOffset) 는 [resolveCaretPositionCalls] 에 기록되어 AC4
     * (identifier-based lookup) 의 정확성 검증에 사용됩니다.
     */
    override fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphIdAlias,
        charOffset: Int,
        affinity: CursorAffinity
    ): CaretPosition? {
        resolveCaretPositionCalls.add(
            ParagraphOffsetCall(paragraphId = paragraphId, charOffset = charOffset, affinity = affinity)
        )
        return stubCaretPosition
    }

    /**
     * 영역 — 호출 인자 기록 + [stubSelectionBounds] 반환.
     *
     * # 단순화 정책
     *
     * 본 stub 은 실 line layout 기반 selection bounds 산출을 수행하지 않습니다. 단위 테스트가
     * [stubSelectionBounds] 를 사전 설정한 후 query 결과를 검증하며, 호출 인자
     * (startParagraphId / startCharOffset / endParagraphId / endCharOffset) 가 정렬 정합으로
     * 전달되었는지 [resolveSelectionBoundsCalls] 에 기록되어 검증됩니다.
     */
    override fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphIdAlias,
        startCharOffset: Int,
        endParagraphId: ParagraphIdAlias,
        endCharOffset: Int
    ): List<SelectionFragment> {
        resolveSelectionBoundsCalls.add(
            ResolveSelectionBoundsCall(
                startParagraphId = startParagraphId,
                startCharOffset = startCharOffset,
                endParagraphId = endParagraphId,
                endCharOffset = endCharOffset
            )
        )
        return stubSelectionBounds
    }

    /**
     * 영역 — 호출 인자 기록 + [stubTextHitResult] 반환.
     *
     * # 단순화 정책
     *
     * 본 stub 은 실 hit test 알고리즘을 수행하지 않습니다. 단위 테스트가 [stubTextHitResult] 를
     * 사전 설정한 후 [com.starpiece.docunote.domain.editor.EditorEngine.resolveCursorAtPoint] 의
     * 결과 (Cursor 매핑 또는 null) 를 검증합니다.
     */
    override fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? {
        hitTestTextCalls.add(HitTestTextCall(pageId = pageId, pointPageLocal = pointPageLocal))
        return stubTextHitResult
    }

    override fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU,
        isCandidate: (PageElement) -> Boolean
    ): PageElement? = null

    /**
     * 호출 인자를 기록하고 항상 null 을 반환한다.
     *
     * # 단순화 정책
     *
     * 본 stub 은 실 line layout 을 보유하지 않아 시각 라인을 해상할 수 없습니다. 단위 테스트는
     * 이 stub 위에서 수직 이동·bare Home/End 가 [locateVisualLine] null 로 인해 NoOp 으로
     * 강등되는 것을 검증하는 용도로 씁니다 — [locateVisualLineCalls] 로 호출 발생 자체를
     * 확인합니다.
     */
    override fun locateVisualLine(
        document: Document,
        paragraphId: ParagraphIdAlias,
        charOffset: Int,
        affinity: CursorAffinity
    ): VisualLineBounds? {
        locateVisualLineCalls.add(
            ParagraphOffsetCall(paragraphId = paragraphId, charOffset = charOffset, affinity = affinity)
        )
        return null
    }

    /**
     * 호출 인자를 기록하고 항상 null 을 반환한다 ([locateVisualLine] 와 같은 단순화 정책).
     */
    override fun resolveVerticalNeighbor(
        document: Document,
        paragraphId: ParagraphIdAlias,
        charOffset: Int,
        affinity: CursorAffinity,
        direction: VerticalDirection,
        goalXInContent: Long
    ): VisualLineNeighbor? {
        resolveVerticalNeighborCalls.add(
            ResolveVerticalNeighborCall(
                paragraphId = paragraphId,
                charOffset = charOffset,
                direction = direction,
                goalXInContent = goalXInContent,
                affinity = affinity
            )
        )
        return null
    }
}

/**
 * [Logger] 채록 fake — 단위 테스트가 관측 부작용(예: [EditorEngineImpl] 의 AddOverlay 폴백
 * 사다리 발동 시 `logger.warning` 호출, `EditorViewModel` 의 페이지 설정 적용 헬퍼의
 * `logger.debug` 무변동 채록)을 검증할 때 사용하는 저장소 전역 단일 위치.
 *
 * # 책임 범위
 *
 * `warning` / `debug` 호출만 채록한다 — 소비 경로가 이 둘뿐이고, 다른 레벨(`verbose`/`info`/
 * `error`)은 소비자가 없어 no-op 으로 둔다(YAGNI). 새 소비자가 다른 레벨을 관측해야 하면 그
 * 레벨의 채록을 여기 추가한다 — 파일별 중복 fake 신설 금지.
 */
internal class RecordingLogger : Logger {

    /**
     * `warning` 호출 1건 — 단위 테스트가 tag / message 를 검증할 때 사용.
     */
    data class WarningCall(val tag: String, val message: String)

    /**
     * `debug` 호출 1건 — 단위 테스트가 tag / message 를 검증할 때 사용.
     */
    data class DebugCall(val tag: String, val message: String)

    /**
     * `warning` 호출 기록 — 단위 테스트가 verify 시 사용.
     */
    val warnings: MutableList<WarningCall> = mutableListOf()

    /**
     * `debug` 호출 기록 — 단위 테스트가 verify 시 사용.
     */
    val debugs: MutableList<DebugCall> = mutableListOf()

    override fun verbose(tag: String, message: String) {}

    override fun debug(tag: String, message: String) {
        debugs += DebugCall(tag, message)
    }

    override fun info(tag: String, message: String) {}

    override fun warning(tag: String, message: String) {
        warnings += WarningCall(tag, message)
    }

    override fun error(tag: String, message: String, throwable: Throwable?) {}
}
