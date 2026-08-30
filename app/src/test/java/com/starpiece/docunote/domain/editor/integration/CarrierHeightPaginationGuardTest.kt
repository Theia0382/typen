package com.starpiece.docunote.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import org.junit.Test

/**
 * R1 pagination/수렴 가드 (guard-first) — 실 [AndroidLineBreaker] + `createMockTextMeasurement()`
 * (format 민감 측정)를 [LayoutEngineImpl] 의 lineBreaker 로 주입해, 큰 서식 carrier 빈 문단이
 * 실제 pagination 경계를 이동시키고(G20) 그 상태의 [EphemeralPage] 삭제가 여전히 수렴함(G26)을
 * 검증한다.
 *
 * # 측정 스텁 출처
 *
 * `LayoutEngineV2Fixtures.MockSingleLineBreaker` / `MockMultiLineBreaker` /
 * `MockTextMeasurement` 는 전부 format 무감(고정값 반환)이라 본 두 가드의 오라클로 쓸 수 없다 —
 * carrier 서식에 반응하는 실 [AndroidLineBreaker.createEmptyParagraphLayout] 을 우회하기
 * 때문이다. 본 파일은 대신 실 [AndroidLineBreaker] + `createMockTextMeasurement()` (fontSize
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
 * @see com.starpiece.docunote.presentation.layout.AndroidLineBreakerEmptyParagraphFormatTest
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
            lineBreaker = AndroidLineBreaker(textMeasurement),
            cacheConfig = LayoutCacheConfig.default()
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
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack())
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
            command = EditorCommand.DeletePage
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
            command = EditorCommand.DeletePage
        )
        assertThat(secondResult.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
    }
}
