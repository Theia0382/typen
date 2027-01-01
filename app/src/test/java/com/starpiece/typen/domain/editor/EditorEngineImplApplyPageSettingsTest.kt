package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — EditorEngineImpl 의 Editor spec §11.1
 * `EditorCommand.ApplyPageSettings` 본문 (서식 협력 객체 `Formatting.applyPageSettings`).
 *
 * # 검증 영역 (정합)
 *
 * - **PermanentPage 정상 적용** — pageSettings 교체 + LayoutEngine.applyTextFlowChange 호출
 * (— 변경 PermanentPage 만 reflow).
 * - **EphemeralPage 입력 NoOp** — 정합 (한정 PermanentPage 만 허용).
 * - **PageId 미발견 NoOp** — Document 에 없는 PageId 입력 시 무변동.
 * - **cursor / selection 보존** — pageSettings 변경은 paragraph 식별자 / charOffset 영향 0.
 * - **흐름 격리 (I-FP5 / )** — 다른 PermanentPage 영향 0 (changedPermanentPageIds
 *   에 대상 PageId 만 포함).
 *
 * # 검증 대상
 *
 * - `EditorCommand.ApplyPageSettings` sealed 자식 — sealed when exhaustive 로 컴파일러가 검증
 * - 페이지 설정 적용 본문 — `Formatting.applyPageSettings`
 *
 * @see com.starpiece.typen.domain.editor.engine.Formatting.applyPageSettings
 */
class EditorEngineImplApplyPageSettingsTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    // =================================================================================
    // PermanentPage 정상 적용 — pageSettings 교체 + reflow
    // =================================================================================

    /**
     * AC2 핵심 — PermanentPage 입력 + 새 PageSettings → Document.pages 안 PermanentPage 의
     * pageSettings 가 갱신 + LayoutEngine.applyTextFlowChange 호출 + outcome = Success.
     */
    @Test
    fun `applyPageSettings on PermanentPage should replace pageSettings and reflow`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds.first()
        val newPageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)),
            margins = PageMargins.DEFAULT_40MM
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = targetPageId,
                pageSettings = newPageSettings
            )
        )

        // outcome = Success
        assertEquals(ExecutionOutcome.Success, result.outcome)

        // Document.pages 안 PermanentPage 의 pageSettings 가 갱신됨.
        val updatedPage = result.document.findPage(targetPageId)
        assertTrue("Updated page must remain PermanentPage", updatedPage is PermanentPage)
        val updatedPermanentPage = updatedPage as PermanentPage
        assertEquals(newPageSettings, updatedPermanentPage.pageSettings)

        // immutable copy-on-write — 새 인스턴스 산출.
        val originalPermanentPage = builder.document.findPage(targetPageId) as PermanentPage
        assertNotSame(
            "PermanentPage 인스턴스가 새로 생성되어야 함 (immutable copy-on-write)",
            originalPermanentPage,
            updatedPermanentPage
        )

        // flow / overlays / ephemeralPageIds 보존 — instance identity 정합 (구조적 sharing).
        assertSame(
            "flow 인스턴스 보존 (본 command 의 영향 범위 한정)",
            originalPermanentPage.flow,
            updatedPermanentPage.flow
        )

        // LayoutEngine.applyTextFlowChange 호출 1 회 + changedPermanentPageIds = setOf(targetPageId).
        assertEquals(1, stubLayoutEngine.applyTextFlowChangeCalls.size)
        val recordedCall = stubLayoutEngine.applyTextFlowChangeCalls.first()
        assertEquals(setOf(targetPageId), recordedCall.changedPermanentPageIds)
    }

    /**
     * cursor / selection 보존 — pageSettings 변경은 paragraph 식별자 / charOffset 영향 0.
     */
    @Test
    fun `applyPageSettings should preserve cursor and selection`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds.first()

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = targetPageId,
                pageSettings = PageSettings(pageSize = PageSize.A5)
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // cursor 보존 — paragraphId / charOffset / pageId 모두 동일.
        assertEquals(cursor, result.cursor)
        // selection 보존 — collapsed 상태 유지.
        assertEquals(selection, result.selection)
    }

    // =================================================================================
    // EphemeralPage 입력 NoOp — 정합
    // =================================================================================

    /**
     * 정합 — EphemeralPage PageId 입력 시 NoOp + Document 무변동.
     *
     * EphemeralPage 의 pageSettings 는 부모 PermanentPage 사본 (I-EP2) — 자식 EphemeralPage 의
     * pageSettings 변경은 반드시 부모 PermanentPage PageId 입력으로만 수행. 영역
     * 한정 PermanentPage 만 허용 (EphemeralPage 입력은 NoOp).
     */
    @Test
    fun `applyPageSettings on EphemeralPage should be NoOp without document mutation`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val newPageSettings = PageSettings(pageSize = PageSize.A5)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = scenario.ephemeralPageId,
                pageSettings = newPageSettings
            )
        )

        // outcome = NoOp
        assertTrue(
            "Outcome must be NoOp for EphemeralPage input , was: ${result.outcome}",
            result.outcome is ExecutionOutcome.NoOp
        )

        // Document referential equality 보존 — 무변동.
        assertSame(
            "Document instance must be unchanged for EphemeralPage NoOp",
            scenario.document,
            result.document
        )

        // cursor / selection 보존.
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)

        // LayoutEngine.applyTextFlowChange 호출 0 — 무변동.
        assertEquals(
            "applyTextFlowChange must not be called for EphemeralPage NoOp",
            0,
            stubLayoutEngine.applyTextFlowChangeCalls.size
        )
    }

    // =================================================================================
    // 미발견 PageId NoOp
    // =================================================================================

    /**
     * Document 안에 없는 PageId 입력 시 NoOp + Document 무변동.
     */
    @Test
    fun `applyPageSettings with unknown pageId should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val unknownPageId = PageId.generate()
        val newPageSettings = PageSettings(pageSize = PageSize.A5)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = unknownPageId,
                pageSettings = newPageSettings
            )
        )

        // outcome = NoOp (page-not-found)
        assertTrue(
            "Outcome must be NoOp for unknown pageId, was: ${result.outcome}",
            result.outcome is ExecutionOutcome.NoOp
        )

        // Document referential equality 보존.
        assertSame(
            "Document instance must be unchanged for unknown pageId NoOp",
            builder.document,
            result.document
        )

        // cursor / selection 보존.
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)

        // LayoutEngine.applyTextFlowChange 호출 0.
        assertEquals(0, stubLayoutEngine.applyTextFlowChangeCalls.size)
    }

    // =================================================================================
    // 흐름 격리 — (변경 PermanentPage 만 reflow)
    // =================================================================================

    /**
     * 정합 — 2 PermanentPage Document 에서 한쪽만 변경 시 다른 PermanentPage 의
     * pageSettings 는 영향 0 + applyTextFlowChange.changedPermanentPageIds 에 대상 PageId 만 포함.
     */
    @Test
    fun `applyPageSettings on one PermanentPage should not affect other PermanentPage`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "First page text",
            page2ParagraphText = "Second page text"
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds[0]
        val otherPageId = builder.permanentPageIds[1]
        val newPageSettings = PageSettings(pageSize = PageSize.A5)

        val originalOtherPage = builder.document.findPage(otherPageId) as PermanentPage
        val originalOtherPageSettings = originalOtherPage.pageSettings

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = targetPageId,
                pageSettings = newPageSettings
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        // 대상 PermanentPage — pageSettings 갱신.
        val updatedTargetPage = result.document.findPage(targetPageId) as PermanentPage
        assertEquals(newPageSettings, updatedTargetPage.pageSettings)

        // 다른 PermanentPage — pageSettings 보존 (referential equality 정합).
        val updatedOtherPage = result.document.findPage(otherPageId) as PermanentPage
        assertEquals(
            "Other PermanentPage 의 pageSettings 가 변경되지 않아야 함 (흐름 격리)",
            originalOtherPageSettings,
            updatedOtherPage.pageSettings
        )

        // 다른 PermanentPage 인스턴스 자체도 referential equality 보존 (구조적 sharing).
        assertSame(
            "Other PermanentPage 인스턴스가 보존되어야 함 (immutable copy-on-write 의 구조적 sharing)",
            originalOtherPage,
            updatedOtherPage
        )

        // applyTextFlowChange 호출 1 회 + changedPermanentPageIds = setOf(targetPageId) — 다른
        // PermanentPage 영향 0 (정합).
        assertEquals(1, stubLayoutEngine.applyTextFlowChangeCalls.size)
        val recordedCall = stubLayoutEngine.applyTextFlowChangeCalls.first()
        assertEquals(
            "changedPermanentPageIds 는 대상 PageId 만 포함해야 함 (다른 PermanentPage 영향 0)",
            setOf(targetPageId),
            recordedCall.changedPermanentPageIds
        )
    }

    /**
     * Editor spec §11.1 — sealed interface exhaustive 정합 검증 (smoke test).
     *
     * EditorCommand.ApplyPageSettings 가 sealed interface 의 자식으로 신설되었음을 검증
     * (when exhaustive — 미구현 시 컴파일러 오류).
     */
    @Test
    fun `applyPageSettings should be a sealed child of EditorCommand`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPageId = builder.permanentPageIds.first()
        val command: EditorCommand = EditorCommand.ApplyPageSettings(
            pageId = targetPageId,
            pageSettings = PageSettings(pageSize = PageSize.A5)
        )

        // sealed when 분기 — ApplyPageSettings 자식 정합 (컴파일러가 exhaustive 검증).
        val isApplyPageSettings: Boolean = when (command) {
            is EditorCommand.ApplyPageSettings -> {
                assertEquals(targetPageId, command.pageId)
                assertEquals(PageSize.A5, command.pageSettings.pageSize)
                true
            }
            else -> false
        }
        assertTrue("EditorCommand.ApplyPageSettings sealed 자식이어야 함", isApplyPageSettings)
    }

    /**
     * 정합 — NoOp outcome 의 reason 안에 도메인 명명 포함 검증.
     */
    @Test
    fun `applyPageSettings on EphemeralPage should report ephemeral input reason`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = scenario.ephemeralPageId,
                pageSettings = PageSettings(pageSize = PageSize.A5)
            )
        )

        val outcome = result.outcome
        assertTrue(
            "Outcome must be NoOp for EphemeralPage input, was: $outcome",
            outcome is ExecutionOutcome.NoOp
        )
        val noOp = outcome as ExecutionOutcome.NoOp
        assertTrue(
            "NoOp reason must indicate ephemeral page input, was: ${noOp.reason}",
            noOp.reason.contains("ephemeral")
        )
    }
    // =================================================================================
    // 용지 변경 시 도형·이미지 밀어 넣기 · 손글씨 무보정
    // =================================================================================

    /**
     * A4 가로(10,692,000 × 7,560,000) → A4 세로(7,560,000 × 10,692,000). 오른쪽의 도형
     * (9,000,000, 1,000,000)-(10,000,000, 2,000,000) 은 세로 폭 밖이라 오른쪽 변에 맞춰 −2,440,000
     * 평행 이동한다 → (6,560,000, 1,000,000)-(7,560,000, 2,000,000). 세로 안에 있는 이미지와 손글씨
     * (x 최대 10,500,000 — 밖이지만 손글씨는 옮기지 않는다)는 같은 인스턴스로 남는다.
     */
    @Test
    fun `applyPageSettings to portrait pushes shape inside and keeps image and stroke instances`() {
        val shape = shapeAt(9_000_000L, 1_000_000L, 10_000_000L, 2_000_000L)
        val image = imageAt(1_000_000L, 6_000_000L, 2_000_000L, 7_000_000L)
        val stroke = strokeAt(10_000_000L, 3_000_000L, 10_500_000L, 3_500_000L)
        val (document, cursor, pageId) = documentWith(PageSize.A4.transposed(), listOf(shape, image, stroke))

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ApplyPageSettings(pageId, PageSettings(PageSize.A4, PageMargins.DEFAULT_40MM))
        )

        val overlays = (result.document.findPage(pageId) as PermanentPage).overlays
        // 잉크(기본 2pt 돌출 12,700)가 새 오른쪽 변 7,560,000 에 닿는다 → 표시 right 7,547,300.
        assertEquals(
            RectEMU(Emu(6_547_300L), Emu(1_000_000L), Emu(7_547_300L), Emu(2_000_000L)),
            overlays.single { it.id == shape.id }.displayBoundsEmu()
        )
        assertSame(image, overlays.single { it.id == image.id })
        assertSame(stroke, overlays.single { it.id == stroke.id })
    }

    /** A4 세로 → A4 가로 — 아래쪽 도형 (1,000,000, 9,000,000)-(2,000,000, 10,000,000) 은 가로 높이 7,560,000 에 맞춰 위로. */
    @Test
    fun `applyPageSettings to landscape pushes shape up inside`() {
        val shape = shapeAt(1_000_000L, 9_000_000L, 2_000_000L, 10_000_000L)
        val (document, cursor, pageId) = documentWith(PageSize.A4, listOf(shape))

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ApplyPageSettings(pageId, PageSettings(PageSize.A4.transposed(), PageMargins.DEFAULT_40MM))
        )

        val moved = (result.document.findPage(pageId) as PermanentPage).overlays.single()
        // 잉크(기본 2pt 돌출 12,700)가 가로 높이 7,560,000 에 닿는다 → 표시 bottom 7,547,300.
        assertEquals(
            RectEMU(Emu(1_000_000L), Emu(6_547_300L), Emu(2_000_000L), Emu(7_547_300L)),
            moved.displayBoundsEmu()
        )
    }

    /** 대조 — 여백만 바꾸면 페이지 사각형이 같아 overlay 목록·각 element 가 같은 인스턴스다. */
    @Test
    fun `applyPageSettings with margins only keeps overlay instances`() {
        val shape = shapeAt(1_000_000L, 1_000_000L, 2_000_000L, 2_000_000L)
        val (document, cursor, pageId) = documentWith(PageSize.A4, listOf(shape))
        val before = (document.findPage(pageId) as PermanentPage).overlays

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ApplyPageSettings(
                pageId,
                PageSettings(PageSize.A4, PageMargins(top = Emu(720_000L), right = Emu(720_000L), bottom = Emu(720_000L), left = Emu(720_000L)))
            )
        )

        val after = (result.document.findPage(pageId) as PermanentPage).overlays
        assertSame(before, after)
        assertSame(shape, after.single())
    }

    /** Undo 1회 — 용지와 도형 위치가 함께 적용 전으로 돌아온다. */
    @Test
    fun `undo of applyPageSettings restores page size and pushed shape together`() {
        val undoEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(bufferWindowMs = 0L), pageTranslation = DefaultElementPageTranslation())
        val shape = shapeAt(9_000_000L, 1_000_000L, 10_000_000L, 2_000_000L)
        val (document, cursor, pageId) = documentWith(PageSize.A4.transposed(), listOf(shape))

        val applied = undoEngine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ApplyPageSettings(pageId, PageSettings(PageSize.A4, PageMargins.DEFAULT_40MM))
        )
        assertEquals(
            Emu(7_547_300L), // 잉크(기본 2pt 돌출 12,700)가 오른쪽 변에 닿는다
            (applied.document.findPage(pageId) as PermanentPage).overlays.single().displayBoundsEmu().right
        )

        val undone = undoEngine.execute(applied.document, applied.cursor, applied.selection, EditorCommand.Undo)

        val page = undone.document.findPage(pageId) as PermanentPage
        assertEquals(PageSize.A4.transposed(), page.pageSettings.pageSize)
        assertSame(shape, page.overlays.single())
    }

    private fun documentWith(
        pageSize: PageSize,
        overlays: List<PageElement>
    ): Triple<Document, Cursor, PageId> {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val page = builder.document.pages.first() as PermanentPage
        val replaced = PermanentPage(
            id = page.id,
            pageSettings = PageSettings(pageSize, PageMargins.DEFAULT_40MM),
            overlays = overlays,
            flow = page.flow,
            ephemeralPageIds = page.ephemeralPageIds
        )
        val document = Document(
            id = builder.document.id,
            pages = listOf(replaced) + builder.document.pages.drop(1),
            metadata = builder.document.metadata
        )
        return Triple(document, EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0), page.id)
    }

    private fun shapeAt(left: Long, top: Long, right: Long, bottom: Long): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left), Emu(top), Emu(right), Emu(bottom)),
        zOrder = StackingTier.GRAPHICS.zOrder,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(left), Emu(top)), PointEMU(Emu(right), Emu(bottom)))),
        transform = ElementTransform.IDENTITY
    )

    private fun imageAt(left: Long, top: Long, right: Long, bottom: Long): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left), Emu(top), Emu(right), Emu(bottom)),
        zOrder = StackingTier.GRAPHICS.zOrder,
        media = testMedia("media/fixture.png"),
        mimeType = "image/png"
    )

    private fun strokeAt(left: Long, top: Long, right: Long, bottom: Long): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left), Emu(top), Emu(right), Emu(bottom)),
        zOrder = StackingTier.HANDWRITING.zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 1f,
        points = listOf(
            StrokePoint(x = Emu(left), y = Emu(top), pressure = 1f, timestamp = 0L),
            StrokePoint(x = Emu(right), y = Emu(bottom), pressure = 1f, timestamp = 1L)
        )
    )
}
