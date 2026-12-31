package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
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
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.layout.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * DOCUNOTE-256 T26 — `hitTestText` 라인 아래 clamp(Stage 3 §2.3)의 AC3 입력 착지 end-to-end
 * 가드. 실 [LayoutEngineImpl] + 실 [EditorEngineImpl] 로 빈 `PermanentPage` 의 라인 아래
 * page-local 좌표에 `MoveCursor(CursorTarget.Coordinate)` 를 dispatch 하고, 그 결과 cursor
 * 로 이어진 `InsertText` 가 그 페이지 flow 에 실제로 착지하는지까지 검증한다.
 *
 * # hit-test 층 가드와의 역할 분리
 *
 * `LayoutEngineImplHitTestIntegrationTest` 의 T9 는 `hitTestText` 단일 호출의 non-null
 * 전환만 본다. 본 클래스는 그 결과가 `resolveCursorAtPoint` → `MoveCursor` → 실제 `Cursor`
 * 배치 → 뒤이은 `InsertText` 착지까지 Application chain 전체를 관통하는지를 검증한다 —
 * hit-test 층 가드(T9~T13)만으로는 '입력 착지'를 증명하지 못하므로 이 실엔진 end-to-end
 * 가드가 입력 착지의 자동 근거다.
 *
 * # 시나리오 — "페이지 이탈 후 복귀 탭" (R11)
 *
 * cursor 를 처음부터 빈 페이지에 두면(분할/생성 직후 그대로) 수리 전에도 즉시 타이핑이
 * 성립해 false-PASS 가 된다(Investigation §3.2.4). 본 가드는 cursor 를 다른 PermanentPage
 * ([page1])에 둔 뒤, 빈 페이지([page2])의 라인 아래를 탭해 복귀시키는 시나리오로 고정한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` import 0 — 실 [LayoutEngineImpl] + Mock [MockTextMeasurement] /
 * [MockSingleLineBreaker] 만 사용.
 */
class EditorEngineImplRealLayoutEngineHitTestClampIntegrationTest {

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var editorEngine: EditorEngineImpl

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    /** margins = 0 — page-local 좌표 = contentArea-local 좌표 (손계산 리터럴 단순화). */
    private fun zeroMarginPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 8_000_000L, heightEmu = 12_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    private fun paragraph(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    /**
     * page1(비어있지 않은 paragraph, "이탈" 원위치) + page2(빈 paragraph, 타깃) 2-페이지
     * 문서. 두 페이지 모두 margins=0, 자식 EphemeralPage 없음(단순 fit 안 시나리오).
     */
    private fun twoPagesWithEmptySecondPage(): Triple<Document, PageId, PageId> {
        val page1Paragraph = paragraph("Origin")
        val page1 = PermanentPage(
            id = PageId.generate(),
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(page1Paragraph)),
            ephemeralPageIds = emptyList()
        )
        val page2Paragraph = paragraph("")
        val page2 = PermanentPage(
            id = PageId.generate(),
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(page2Paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page1, page2),
            metadata = null
        )
        return Triple(document, page1.id, page2.id)
    }

    // =================================================================================
    // T26 — 실엔진 clamp 통합 (AC3 입력 착지 end-to-end)
    // =================================================================================

    /**
     * DOCUNOTE-256 T26 (guard-first Step 3-1) — 빈 page2 의 유일한 line 아래(y=500,000,
     * `MockSingleLineBreaker` lineHeight=50,000 을 훨씬 초과)를 탭하는 `MoveCursor` dispatch.
     *
     * 수리 전에는 `LayoutEngineImpl.hitTestText` 가 null 을 반환해 `resolveCursorAtPoint` 도
     * null → `ExecutionOutcome.NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON)` 로 귀결되고
     * cursor 가 page1 에 그대로 남는다(RED). 뒤이은 `InsertText` 는 그래서 page1 에 착지한다 —
     * page2 로는 결코 착지하지 못한다.
     *
     * Stage 3 Step 3-2 수리 후에는 Y 가 page2 의 마지막(유일한) 표시 line 으로 clamp 되어
     * `Success` + cursor 가 page2 의 그 paragraph 에 배치되고, 이어진 `InsertText` 가 page2
     * flow 에 착지한다(non-empty run text).
     */
    @Test
    fun `T26 - MoveCursor tap below the only line of an empty page places cursor there and InsertText lands in that page`() {
        val (document, page1Id, page2Id) = twoPagesWithEmptySecondPage()
        val page2ParagraphId = (document.pages[1] as PermanentPage).flow.paragraphs.first().id

        // 준비 — cursor 를 page1(이탈 원위치)에 둔다. vacuous 매치 차단 — 탭 dispatch 가
        // 아무 것도 하지 못하면 cursor 는 page1 에 그대로 남아, 아래 단언이 우연히 통과하지
        // 않는다.
        val startCursor = Cursor(
            paragraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id,
            charOffset = 3
        )
        val startSelection = Selection.collapsed(startCursor)

        // 탭 — page2 contentArea 안(margins=0), 유일한 line(height=50,000) 아래(y=500,000).
        val tapResult = editorEngine.execute(
            document = document,
            cursor = startCursor,
            selection = startSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = page2Id,
                    pointPageLocal = PointEMU(x = 2_000_000, y = 500_000)
                )
            )
        )

        assertThat(tapResult.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(tapResult.cursor.paragraphId).isEqualTo(page2ParagraphId)
        assertThat(tapResult.cursor.charOffset).isEqualTo(0)
        // Document 는 cursor 이동만으로는 무변동 (referential identity).
        assertThat(tapResult.document).isSameInstanceAs(document)

        // 착지 — 탭이 부여한 cursor 로 InsertText 를 이어 dispatch.
        val insertResult = editorEngine.execute(
            document = tapResult.document,
            cursor = tapResult.cursor,
            selection = tapResult.selection,
            command = EditorCommand.InsertText(text = "X")
        )

        assertThat(insertResult.outcome).isEqualTo(ExecutionOutcome.Success)
        val landedParagraph = (insertResult.document.pages[1] as PermanentPage).flow.paragraphs
            .first { it.id == page2ParagraphId }
        assertThat(landedParagraph.runs.joinToString("") { it.text }).isEqualTo("X")
        assertThat(insertResult.cursor.paragraphId).isEqualTo(page2ParagraphId)
        assertThat(insertResult.cursor.charOffset).isEqualTo(1)
    }
}
