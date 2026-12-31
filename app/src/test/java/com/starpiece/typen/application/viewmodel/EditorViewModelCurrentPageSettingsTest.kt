package com.starpiece.typen.application.viewmodel

import app.cash.turbine.test
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.FlowRange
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
import com.starpiece.typen.core.layout.ViewportAnchor
import com.starpiece.typen.core.layout.ViewportHoldAnchor
import com.starpiece.typen.core.layout.model.TextHitResult
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.core.document.geometry.PointEMU
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.platform.logging.api.testing.RecordingLogger
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * [EditorViewModel.currentPageSettings] / [EditorViewModel.applyPageSettingsToCurrentPage] /
 * [EditorViewModel.insertNewPageAfterCurrentPage] — LAYOUT 탭과 새 페이지 삽입이 사이드바 하이라이트
 * 페이지([EditorViewModel.highlightedPageId])의 소유 [PermanentPage] 만을 대상으로 삼고, 커서 ·
 * selection 은 대상에 관여하지 않음을 검증하는 단위 가드(ADR-0233).
 *
 * # 하네스
 *
 * 실 [EditorEngineImpl] + [StubLayoutEngine](`applyTextFlowChange` 항등 반환) — 종단 [Document]
 * 값이 오라클이라 mockk 캡처보다 강하다. [StubLayoutEngine] 이 자식 [EphemeralPage] 를 재구성하지
 * 않으므로, 본 테스트의 오라클은 owner [PermanentPage] 의 `pageSettings` 로 한정한다 (자식
 * EphemeralPage 로의 전파는 실 LayoutEngine 소관 — 본 하네스의 검증 대상이 아니다).
 *
 * 채록 가드는 [RecordingLogger] 주입.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelCurrentPageSettingsTest {

    private lateinit var layoutEngine: StubLayoutEngine
    private lateinit var recordingLogger: RecordingLogger

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        layoutEngine = StubLayoutEngine()
        recordingLogger = RecordingLogger()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel(initialDocument: Document): EditorViewModel {
        val engine = EditorEngineImpl(
            layoutEngine = layoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 0L),
            pageTranslation = DefaultElementPageTranslation()
        )
        return EditorViewModel(
            editorEngine = engine,
            initialDocument = initialDocument,
            logger = recordingLogger,
            initialBodies = TestBodies.store
        )
    }

    private fun buildPermanentPage(
        vararg texts: String,
        pageSettings: PageSettings = PageSettings.DEFAULT,
        ephemeralPageIds: List<PageId> = emptyList()
    ): PermanentPage {
        val paragraphs = texts.map { text ->
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
            )
        }
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = ephemeralPageIds
        )
    }

    private fun a5Settings(): PageSettings = PageSettings(
        pageSize = PageSize.A5,
        margins = PageMargins.DEFAULT_40MM
    )

    private fun cursorAt(page: PermanentPage, paragraphIndex: Int = 0): Cursor =
        Cursor(paragraphId = page.flow.paragraphs[paragraphIndex].id, charOffset = 0)

    /** 문서를 설치하고 커서를 [cursorPage] 첫 문단에, 하이라이트를 [highlighted] 에 둔다. */
    private fun install(vm: EditorViewModel, doc: Document, cursorPage: PermanentPage, highlighted: PageId) {
        val cursor = cursorAt(cursorPage)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))
        vm.onHighlightedPageChanged(highlighted)
    }

    /** owner(문단 "fit" · "band") + 그 자식 EphemeralPage(밴드 = 둘째 문단). */
    private fun ownerWithBand(pageSettings: PageSettings = PageSettings.DEFAULT): Pair<PermanentPage, EphemeralPage> {
        val ephemeralId = PageId.generate()
        val owner = buildPermanentPage("fit", "band", pageSettings = pageSettings, ephemeralPageIds = listOf(ephemeralId))
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = pageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        return owner to ephemeralPage
    }

    // ========================================
    // 적용 대상 — 하이라이트 페이지의 소유 PermanentPage
    // ========================================

    @Test
    fun `T1 커서 1페이지 · 하이라이트 2페이지 — 2페이지에 적용되고 1페이지는 불변`() = runTest {
        val page1 = buildPermanentPage("P1")
        val page2 = buildPermanentPage("P2")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page1, highlighted = page2.id)

        vm.applyPageSettingsToCurrentPage(basePageSettings = page2.pageSettings, newPageSettings = a5Settings())

        val resultDoc = vm.document.value
        assertEquals("2페이지만 새 설정으로 변경", a5Settings(), (resultDoc.pages[1] as PermanentPage).pageSettings)
        assertEquals("1페이지(커서 장)는 불변", PageSettings.DEFAULT, (resultDoc.pages[0] as PermanentPage).pageSettings)
        assertTrue("독립 Undo 엔트리로 canUndo true", vm.canUndo.value)
    }

    @Test
    fun `T2 하이라이트가 EphemeralPage — 소유 PermanentPage 에 적용`() = runTest {
        val page1 = buildPermanentPage("P1")
        val (owner, band) = ownerWithBand()
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, owner, band), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page1, highlighted = band.id)

        vm.applyPageSettingsToCurrentPage(basePageSettings = owner.pageSettings, newPageSettings = a5Settings())

        val resultDoc = vm.document.value
        assertEquals("owner 가 대상 — 밴드 하이라이트가 부모로 정규화된다", a5Settings(), (resultDoc.pages[1] as PermanentPage).pageSettings)
        assertEquals("커서 장은 불변", PageSettings.DEFAULT, (resultDoc.pages[0] as PermanentPage).pageSettings)
    }

    @Test
    fun `T3 단일 PermanentPage 문서 — 초기 하이라이트(첫 페이지)에 적용`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val vm = newViewModel(doc)

        vm.applyPageSettingsToCurrentPage(basePageSettings = page.pageSettings, newPageSettings = a5Settings())

        assertEquals(a5Settings(), (vm.document.value.pages[0] as PermanentPage).pageSettings)
    }

    // ========================================
    // 표시 — currentPageSettings 의 owner 산출
    // ========================================

    @Test
    fun `T4 하이라이트 1페이지 — owner 는 1페이지 (커서 2페이지)`() = runTest {
        val page1 = buildPermanentPage("P1", pageSettings = a5Settings())
        val page2 = buildPermanentPage("P2")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page2, highlighted = page1.id)

        assertEquals(CurrentPageSettings(page1.id, page1.pageSettings), vm.currentPageSettings.value)
    }

    @Test
    fun `T4 하이라이트 2페이지 — owner 는 2페이지 (커서 1페이지)`() = runTest {
        val page1 = buildPermanentPage("P1", pageSettings = a5Settings())
        val page2 = buildPermanentPage("P2")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page1, highlighted = page2.id)

        assertEquals(CurrentPageSettings(page2.id, page2.pageSettings), vm.currentPageSettings.value)
    }

    /**
     * owner 를 `pages[1]` 에 둬 EphemeralPage 정규화(소유 페이지 조회)와 첫 페이지 폴백이 같은 값을
     * 내지 않게 한다.
     */
    @Test
    fun `T4 하이라이트가 pages 0 이 아닌 owner 의 EphemeralPage — owner 는 그 소속 PermanentPage`() = runTest {
        val page1 = buildPermanentPage("P1")
        val (owner, band) = ownerWithBand(pageSettings = a5Settings())
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, owner, band), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page1, highlighted = band.id)

        val state = vm.currentPageSettings.value
        assertEquals(CurrentPageSettings(owner.id, owner.pageSettings), state)
        assertNotEquals(
            "page1(pages[0])의 설정과 달라야 한다 — 첫 페이지 폴백이었다면 이 값과 같아진다",
            CurrentPageSettings(page1.id, page1.pageSettings),
            state
        )
    }

    // ========================================
    // guard
    // ========================================

    @Test
    fun `T5 new 가 대상 현재값과 동일 — dispatch 0, 화면 유지 요청 없음, unchanged debug 채록`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page, highlighted = page.id)

        vm.applyPageSettingsToCurrentPage(
            basePageSettings = page.pageSettings,
            newPageSettings = page.pageSettings,
            viewportHold = holdAnchor(page.id)
        )

        assertSame("document 인스턴스 불변", doc, vm.document.value)
        assertFalse("무변동 dispatch 는 canUndo 를 true 로 만들지 않는다", vm.canUndo.value)
        assertNull("dispatch 하지 않았으니 화면 유지 요청도 없다", vm.viewportHoldRequest.value)
        assertTrue("unchanged debug 채록", recordingLogger.debugs.any { it.message.contains("unchanged") })
    }

    @Test
    fun `T6 new 가 1페이지 값과 우연히 같아도 하이라이트 2페이지 기준으로 dispatch 된다`() = runTest {
        val page1 = buildPermanentPage("P1", pageSettings = a5Settings())
        val page2 = buildPermanentPage("P2", pageSettings = PageSettings.DEFAULT)
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page1, highlighted = page2.id)

        // new 는 1페이지(커서 장)의 현재값(A5)과 우연히 같다 — 커서 기준 guard 였다면 삼켜졌을 케이스.
        vm.applyPageSettingsToCurrentPage(basePageSettings = page2.pageSettings, newPageSettings = a5Settings())

        assertEquals(a5Settings(), (vm.document.value.pages[1] as PermanentPage).pageSettings)
        assertTrue("2페이지 기준 실제 변경이므로 dispatch 발생", vm.canUndo.value)
    }

    @Test
    fun `T7 base 가 대상 현재값과 다름 — dispatch 0, stale base warning 채록`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page, highlighted = page.id)

        vm.applyPageSettingsToCurrentPage(basePageSettings = a5Settings(), newPageSettings = PageSettings.DEFAULT)

        assertSame("document 인스턴스 불변", doc, vm.document.value)
        assertTrue("stale base warning 채록", recordingLogger.warnings.any { it.message.contains("stale base") })
    }

    @Test
    fun `T8 하이라이트 페이지가 문서에 없음 — dispatch 0, owner unresolved warning 채록`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page, highlighted = PageId.generate())

        vm.applyPageSettingsToCurrentPage(basePageSettings = PageSettings.DEFAULT, newPageSettings = a5Settings())

        assertSame("document 인스턴스 불변", doc, vm.document.value)
        assertTrue(
            "owner unresolved warning 채록 — 무음 drop 아님",
            recordingLogger.warnings.any { it.message.contains("owner unresolved") }
        )
    }

    @Test
    fun `T9 하이라이트 페이지가 문서에 없음 — currentPageSettings 는 (null, DEFAULT)`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page, highlighted = PageId.generate())

        val state = vm.currentPageSettings.value
        assertNull("owner 해상 실패 시 ownerPageId 는 null", state.ownerPageId)
        assertEquals("owner 해상 실패 시 DEFAULT 폴백", PageSettings.DEFAULT, state.pageSettings)
    }

    // ========================================
    // 방출 — 하이라이트가 바뀌면 방출하고, 커서 이동은 방출하지 않는다
    // ========================================

    @Test
    fun `T10 하이라이트를 2페이지로 옮기면 currentPageSettings 가 2페이지 값을 방출`() = runTest {
        val page1 = buildPermanentPage("P1")
        val page2 = buildPermanentPage("P2", pageSettings = a5Settings())
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page1, highlighted = page1.id)

        vm.currentPageSettings.test {
            assertEquals(CurrentPageSettings(page1.id, page1.pageSettings), awaitItem())
            vm.onHighlightedPageChanged(page2.id)
            assertEquals(CurrentPageSettings(page2.id, page2.pageSettings), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `T11 커서가 다른 페이지로 옮겨가도 하이라이트가 그대로면 currentPageSettings 무방출`() = runTest {
        val page1 = buildPermanentPage("P1")
        val page2 = buildPermanentPage("P2", pageSettings = a5Settings())
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page1, highlighted = page1.id)

        vm.currentPageSettings.test {
            assertEquals(CurrentPageSettings(page1.id, page1.pageSettings), awaitItem())

            val targetParagraphId = page2.flow.paragraphs[0].id
            layoutEngine.stubTextHitResult = TextHitResult(
                paragraphId = targetParagraphId,
                paragraphIndex = 0,
                lineIndex = 0,
                segmentIndex = 0,
                charOffset = 0
            )
            vm.dispatch(
                EditorCommand.MoveCursor(
                    CursorTarget.Coordinate(pageId = page2.id, pointPageLocal = PointEMU(0L, 0L))
                )
            )
            // non-vacuity — 커서가 실제로 2페이지로 옮겨갔다.
            assertEquals(targetParagraphId, vm.cursor.value.paragraphId)

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ========================================
    // selection 무관 · 새 페이지 삽입 · 화면 유지 요청
    // ========================================

    /** 흐름 횡단 선택(PA → PB)이 있어도 대상은 하이라이트(PB) — 선택 시작점(PA)이 아니다. */
    @Test
    fun `T12 흐름 횡단 선택 중에도 대상은 하이라이트 페이지`() = runTest {
        val pageA = buildPermanentPage("A0text")
        val pageB = buildPermanentPage("B0text", pageSettings = a5Settings())
        val doc = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = pageA, highlighted = pageB.id)
        layoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = pageB.flow.paragraphs[0].id,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 3
        )
        vm.dispatch(
            EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(pageId = pageB.id, pointPageLocal = PointEMU(0L, 0L))
            )
        )
        // non-vacuity — 선택이 실제로 흐름을 넘었다(anchor 는 PA, focus 는 PB 문단).
        assertEquals(cursorAt(pageA), vm.selection.value.anchor)
        assertEquals(Cursor(paragraphId = pageB.flow.paragraphs[0].id, charOffset = 3), vm.selection.value.focus)

        assertEquals(CurrentPageSettings(pageB.id, pageB.pageSettings), vm.currentPageSettings.value)
    }

    /** 커서 PA · 하이라이트 PB 에서 새 페이지는 PB 뒤에 선다. */
    @Test
    fun `T13 insertNewPageAfterCurrentPage 는 하이라이트 페이지 뒤에 삽입한다`() = runTest {
        val pageA = buildPermanentPage("A0text")
        val pageB = buildPermanentPage("B0text")
        val doc = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = pageA, highlighted = pageB.id)

        vm.insertNewPageAfterCurrentPage()

        val pages = vm.document.value.pages
        assertEquals(3, pages.size)
        assertEquals(pageA.id, pages[0].id)
        assertEquals(pageB.id, pages[1].id)
        assertTrue("새 페이지는 PB 뒤(index 2)에 선다", pages[2].id != pageA.id && pages[2].id != pageB.id)
    }

    private fun holdAnchor(pageId: PageId): ViewportHoldAnchor =
        ViewportHoldAnchor(page = ViewportAnchor(pageId, 0, PointEMU(3_000L, 4_000L)), text = null)

    /** 적용이 성공하면 받은 앵커로 화면 유지 요청을 낸다. */
    @Test
    fun `T14 적용이 성공하면 앵커로 화면 유지 요청을 낸다`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val vm = newViewModel(doc)
        install(vm, doc, cursorPage = page, highlighted = page.id)
        val anchor = holdAnchor(page.id)

        vm.applyPageSettingsToCurrentPage(
            basePageSettings = page.pageSettings,
            newPageSettings = a5Settings(),
            viewportHold = anchor
        )

        assertEquals(ViewportHoldRequest(1L, anchor), vm.viewportHoldRequest.value)
    }
}
