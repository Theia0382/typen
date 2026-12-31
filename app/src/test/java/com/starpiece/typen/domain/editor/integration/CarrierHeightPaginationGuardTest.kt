package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.LayoutEngineImpl
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.testing.createMockTextMeasurement
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.caretOf
import org.junit.Test
import com.starpiece.typen.core.layout.engine.LineBreaker
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.layout.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * R1 pagination/수렴 가드 (guard-first) — 실 [LineBreaker] + `createMockTextMeasurement()`
 * (format 민감 측정)를 [LayoutEngineImpl] 의 lineBreaker 로 주입해, 큰 서식 carrier 빈 문단이
 * 실제 pagination 경계를 이동시키고(G20) 그 상태의 [EphemeralPage] 삭제가 여전히 수렴함(G26)을
 * 검증한다.
 *
 * # 측정 스텁 출처
 *
 * `LayoutEngineV2Fixtures.MockSingleLineBreaker` / `MockMultiLineBreaker` /
 * `MockTextMeasurement` 는 전부 format 무감(고정값 반환)이라 본 두 가드의 오라클로 쓸 수 없다 —
 * carrier 서식에 반응하는 실 [LineBreaker.createEmptyParagraphLayout] 을 우회하기
 * 때문이다. 본 파일은 대신 실 [LineBreaker] + `createMockTextMeasurement()` (fontSize
 * 비례 측정)를 직접 주입한다.
 *
 * # fixture 구성
 *
 * filler 문단(정상 텍스트, `TextFormat()` 11pt) 1개 + carrier 문단(마지막, zero-length Run) 1개
 * 를 담은 단일 [PermanentPage] (contentHeight 1,600,000 EMU). filler 줄 높이는
 * `createMockTextMeasurement()` 법칙상 167,640 EMU 로 고정이므로, carrier 서식이 좌우하는 것은
 * "carrier 줄 높이가 1,600,000 − 167,640 = 1,432,360 EMU 를 넘는지" 하나뿐이다. contentHeight 는
 * carrier(100pt, 1,524,000 EMU) 단독으로는 여전히 1 page 에 담길 만큼(cascading 단조 진행 유지)
 * 넉넉하게 잡았다 — filler+carrier 합산만 넘치도록.
 *
 */
class CarrierHeightPaginationGuardTest {

    /** carrier 100pt(1,524,000 EMU) 는 filler 와 합산 시 반드시 넘치되 단독으로는 여전히 fit 하고,
     * bare `TextFormat()`(11pt, 167,640 EMU) 는 filler 와 합산해도 반드시 여유가 남도록 잡은
     * contentHeight. */
    private fun smallPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 1_600_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    private fun newLayoutEngine(): LayoutEngineImpl {
        val textMeasurement = createMockTextMeasurement()
        return LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = LineBreaker(textMeasurement, TestFormulaFonts),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
    }

    /** filler(1개, 정상 텍스트) + carrier(마지막, 빈 runs 1개 zero-length Run) 2 paragraph 문서. */
    private fun documentWithTrailingCarrier(carrierFormat: TextFormat): Pair<Document, PageId> {
        val fillerParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Filler", format = TextFormat()))
        )
        val carrierParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = carrierFormat))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(fillerParagraph, carrierParagraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        return document to page.id
    }

    @Test
    fun `G20 - 큰 서식 carrier 빈 문단은 실 측정에서 오버플로를 일으켜 EphemeralPage 를 생성한다`() {
        // Given: carrier 서식 200 half-points(100pt). bare TextFormat()(22 half-points) 기준
        // 이었다면(pre-fix) filler(167,640)+carrier(167,640)=335,280 <= 1,600,000 로 안 넘친다.
        val (rawDocument, parentId) = documentWithTrailingCarrier(TextFormat(fontSize = 200))
        val layoutEngine = newLayoutEngine()

        // When
        val materialized = layoutEngine.layoutDocument(rawDocument)

        // Then: carrier 실 서식(100pt, 1,524,000 EMU) 반영 시 filler(167,640)+carrier(1,524,000)
        // = 1,691,640 > 1,600,000 로 carrier 문단이 EphemeralPage 로 밀려난다 — 총 2 페이지
        // (carrier 단독 높이 1,524,000 은 그 자체로는 1,600,000 에 담기므로 cascading 단조 진행 유지).
        assertThat(materialized.pages).hasSize(2)
        val parent = materialized.pages.first { it.id == parentId } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(1)
        // owner flow 자체는 전량(filler + carrier) 그대로 보유 — EphemeralPage 는 flowRange 로
        // 그 일부만 "표시"할 뿐, flow 를 물리적으로 분리하지 않는다.
        assertThat(parent.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("Filler", "")
            .inOrder()
        val childId = parent.ephemeralPageIds.single()
        val child = materialized.pages.first { it.id == childId } as EphemeralPage
        assertThat(child.flowRange.startParaIndex).isEqualTo(1)
        assertThat(child.flowRange.startCharInPara).isEqualTo(0)
        assertThat(child.flowRange.endParaIndex).isEqualTo(2)
        assertThat(child.flowRange.endCharInPara).isEqualTo(0)
    }

    @Test
    fun `G26 - 큰 서식 carrier 를 담은 EphemeralPage 삭제는 수렴한다 (페이지 수 감소 및 재생성 0)`() {
        // Given: G20 과 동일 오버플로 상태 (2 페이지, EphemeralPage 는 carrier 단독 보유).
        val (rawDocument, parentId) = documentWithTrailingCarrier(TextFormat(fontSize = 200))
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack(), pageTranslation = DefaultElementPageTranslation())
        val materialized = layoutEngine.layoutDocument(rawDocument)
        val parent = materialized.pages.first { it.id == parentId } as PermanentPage
        // non-vacuity 선행 단언 — G20 이 실제로 봉인한 오버플로 상태에서 출발.
        assertThat(materialized.pages).hasSize(2)
        val childId = parent.ephemeralPageIds.single()
        val child = materialized.pages.first { it.id == childId } as EphemeralPage
        val carrierParagraph = parent.flow.paragraphs[child.flowRange.startParaIndex]

        val cursor = Cursor(paragraphId = carrierParagraph.id, charOffset = 0)
        val result = editorEngine.execute(
            document = materialized,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materialized, cursor)!!.pageId)
        )

        // Then: (1) 페이지 수 감소 — 삭제 1 회로 2 → 1.
        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.pages).hasSize(1)
        val survivor = result.document.pages.single() as PermanentPage
        assertThat(survivor.id).isEqualTo(parentId)
        // (2) 재생성 0 — 삭제 직후 EphemeralPage 가 즉시 재생성되지 않는다(빈 잔여 paragraph
        // 없음, filler 만 생존 — editor Spec 의 "빈 문단 재생성 병리" 재발 아님).
        assertThat(survivor.ephemeralPageIds).isEmpty()
        assertThat(survivor.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("Filler")
        // (3) 재삭제는 유일 page 라 NoOp — 무한 재생성/무변화 병리가 구조적으로 불가능함을 확인.
        val secondResult = editorEngine.execute(
            document = result.document,
            cursor = result.cursor,
            selection = result.selection,
            command = EditorCommand.DeletePage(layoutEngine.caretOf(result.document, result.cursor)!!.pageId)
        )
        assertThat(secondResult.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
    }

    /**
     * G20/G26 과 같은 실 [LineBreaker] 기반 3 페이지 cascading 문서 — 문단 하나가 정확히
     * 페이지 하나를 차지하도록 세 문단 전부 100pt(1,524,000 EMU ≤ contentHeight 1,600,000)로 맞춘다.
     * 폭 측정은 `createMockTextMeasurement()` 에서 글자당 100,000 EMU 고정(서식 무관)이라 6 글자
     * 이하 텍스트는 항상 1 줄이다.
     *
     * @param middleFormat 두 번째 문단("World")의 문자 서식 — 삭제 시작점의 실효 서식이 되어
     *   접합 carrier 시드의 출처가 된다.
     * @param trailingCarrierFormat 세 번째(마지막) 문단의 zero-length carrier 서식 — 시드 출처가
     *   **아님**을 판별하기 위해 [middleFormat] 과 다른 값을 준다.
     */
    private fun threePageDocumentEndingWithCarrier(
        middleFormat: TextFormat,
        trailingCarrierFormat: TextFormat
    ): Pair<Document, PageId> {
        val headParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Head", format = TextFormat(fontSize = 200)))
        )
        val middleParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "World", format = middleFormat))
        )
        val trailingCarrier = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = trailingCarrierFormat))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(headParagraph, middleParagraph, trailingCarrier)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        return document to page.id
    }

    /**
     * G26b — `deleteFlowCharRange` 의 **접합 결과가 완전히 비는** 경로(joined-carrier-seed)를 실
     * pagination 으로 자연 재현한다.
     *
     * # 이 형상이 그 경로의 도달 가능형인 이유
     *
     * `headRemainder` 가 비려면 삭제 시작점이 문단 경계(`startCharInPara == 0`)여야 하고,
     * `tailRemainder` 까지 비려면 끝 경계 문단이 zero-length carrier 단독이어야 한다 —
     * `ParagraphRunEdits.splitAt` 이 offset 0 에서 zero-length Run 을 head 쪽으로 보내기
     * 때문이다. 한편 flowRange 의 끝 경계는 `recalibrateChildFlowRange` 가 항상
     * `(endParaIndex + 1, 0)` 정규형으로 정렬하므로 `(index, 문단 길이)` 형태는 나오지 않는다.
     * 따라서 도달형은 "**중간** 밴드가 다음 문단(=trailing carrier)의 경계 직전에서 끝나는" 이
     * 3 페이지 형상 하나로 좁혀진다. `atFlowEnd` 경로(마지막 자식)는 선행 break 소비로
     * `headRemainder` 가 선행 문단 전체가 되어 이 분기에 닿지 않는다.
     *
     * # 오라클
     *
     * 시드된 carrier 의 서식이 **삭제 시작점 문단(World)** 의 서식과 전 필드 일치하고, 밴드가
     * 흡수한 trailing carrier 자신의 서식([TextFormat] italic) 도 [TextFormat.DOCUMENT_DEFAULT]
     * 도 아님을 단정한다. 시드 자체가 없던 pre-fix 형상에서는 접합 문단의 `runs` 가 비어 있어
     * 크기 단정에서 먼저 실패한다.
     */
    @Test
    fun `G26b - 접합 결과가 비는 EphemeralPage 삭제는 삭제 시작점 서식으로 carrier 를 시드한다`() {
        // Given: 3 문단 = [Head(100pt), World(100pt bold), carrier(100pt italic)] → 문단당 1 페이지.
        val middleFormat = TextFormat(fontSize = 200, bold = true)
        val trailingCarrierFormat = TextFormat(fontSize = 200, italic = true)
        val (rawDocument, parentId) =
            threePageDocumentEndingWithCarrier(middleFormat, trailingCarrierFormat)
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack(), pageTranslation = DefaultElementPageTranslation())
        val materialized = layoutEngine.layoutDocument(rawDocument)

        // non-vacuity 선행 단언 — 실 pagination 이 실제로 3 페이지 + 중간 자식 밴드 (1,0)-(2,0) 을
        // 산출했는가. 이 형상이 아니면 아래 삭제는 목표 분기를 타지 않는다.
        assertThat(materialized.pages).hasSize(3)
        val parent = materialized.pages.first { it.id == parentId } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val middleChild = materialized.pages
            .first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        assertThat(middleChild.flowRange.startParaIndex).isEqualTo(1)
        assertThat(middleChild.flowRange.startCharInPara).isEqualTo(0)
        assertThat(middleChild.flowRange.endParaIndex).isEqualTo(2)
        assertThat(middleChild.flowRange.endCharInPara).isEqualTo(0)

        val middleParagraph = parent.flow.paragraphs[1]
        val cursor = Cursor(paragraphId = middleParagraph.id, charOffset = 0)

        // When: 중간 자식(World 밴드) 삭제 — 삭제 범위 [(1,0), (2,0)) 이 World 와 그 뒤 문단
        // break 를 소비해 head 잔여(빈)와 tail 잔여(빈, trailing carrier 는 head 쪽으로 감)가
        // 접합되어 완전히 빈 문단이 된다.
        val result = editorEngine.execute(
            document = materialized,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materialized, cursor)!!.pageId)
        )

        // Then: (1) 접합 문단은 head id 를 승계한 zero-length carrier 단독이고,
        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivor = result.document.pages.first { it.id == parentId } as PermanentPage
        assertThat(survivor.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("Head", "")
            .inOrder()
        val joined = survivor.flow.paragraphs[1]
        assertThat(joined.id).isEqualTo(middleParagraph.id)
        assertThat(joined.runs).hasSize(1)
        assertThat(joined.runs.single().text).isEmpty()
        // (2) 시드 서식의 출처는 삭제 시작점(World) — 흡수된 trailing carrier 도, 문서 기본값도 아니다.
        assertThat(joined.runs.single().format).isEqualTo(middleFormat)
        assertThat(joined.runs.single().format).isNotEqualTo(trailingCarrierFormat)
        assertThat(joined.runs.single().format).isNotEqualTo(TextFormat.DOCUMENT_DEFAULT)
        // (3) 수렴 — 남은 2 문단(각 1,524,000 EMU) 이 페이지 하나씩을 차지해 3 → 2 로 줄고 멈춘다.
        assertThat(result.document.pages).hasSize(2)
    }
}
