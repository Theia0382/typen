package com.starpiece.docunote.application.viewmodel

import app.cash.turbine.test
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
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
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.RecordingLogger
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult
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

/**
 * [EditorViewModel.currentPageSettings] / [EditorViewModel.applyPageSettingsToCurrentPage] —
 * LAYOUT 탭이 커서 소유 [PermanentPage] 만을 대상으로 표시·적용함을 검증하는 guard-first 단위
 * 가드 (T1~T11).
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
            undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        )
        return EditorViewModel(
            editorEngine = engine,
            initialDocument = initialDocument,
            logger = recordingLogger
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
        Cursor(pageId = page.id, paragraphId = page.flow.paragraphs[paragraphIndex].id, charOffset = 0)

    // ========================================
    // T1 — 다중 PermanentPage, 커서 2페이지 대상 적용
    // ========================================

    @Test
    fun `T1 다중 PermanentPage 문서 — 커서 2페이지 대상 적용, 1페이지 불변`() = runTest {
        val page1 = buildPermanentPage("P1")
        val page2 = buildPermanentPage("P2")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val cursor = cursorAt(page2)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        val newSettings = a5Settings()
        vm.applyPageSettingsToCurrentPage(basePageSettings = page2.pageSettings, newPageSettings = newSettings)

        val resultDoc = vm.document.value
        assertEquals("2페이지만 새 설정으로 변경", newSettings, (resultDoc.pages[1] as PermanentPage).pageSettings)
        assertEquals("1페이지는 불변", PageSettings.DEFAULT, (resultDoc.pages[0] as PermanentPage).pageSettings)
        assertTrue("독립 Undo 엔트리로 canUndo true", vm.canUndo.value)
    }

    // ========================================
    // T2 — Ephemeral 밴드 커서 → 부모 PermanentPage 대상 적용
    // ========================================

    @Test
    fun `T2 Ephemeral 밴드 커서 — 부모 PermanentPage 대상 적용`() = runTest {
        val ephemeralId = PageId.generate()
        val owner = buildPermanentPage("fit", "band", ephemeralPageIds = listOf(ephemeralId))
        val bandParagraphId = owner.flow.paragraphs[1].id
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1,
                startCharInPara = 0,
                endParaIndex = 2,
                endCharInPara = 0
            )
        )
        val doc = Document(id = DocumentId.generate(), pages = listOf(owner, ephemeralPage), metadata = null)
        val cursorInBand = Cursor(pageId = ephemeralId, paragraphId = bandParagraphId, charOffset = 0)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursorInBand, Selection.collapsed(cursorInBand))

        val newSettings = a5Settings()
        vm.applyPageSettingsToCurrentPage(basePageSettings = owner.pageSettings, newPageSettings = newSettings)

        val resultDoc = vm.document.value
        assertEquals(
            "owner PermanentPage 가 대상 — band 커서가 부모로 정규화된다",
            newSettings,
            (resultDoc.pages[0] as PermanentPage).pageSettings
        )
    }

    // ========================================
    // T3 — 단일 PermanentPage 문서 (무회귀 가드)
    // ========================================

    @Test
    fun `T3 단일 PermanentPage 문서 — 그 페이지 적용 (무회귀)`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val cursor = cursorAt(page)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        val newSettings = a5Settings()
        vm.applyPageSettingsToCurrentPage(basePageSettings = page.pageSettings, newPageSettings = newSettings)

        assertEquals(newSettings, (vm.document.value.pages[0] as PermanentPage).pageSettings)
    }

    // ========================================
    // T4 — computeCurrentPageSettings: owner 산출 3케이스
    // ========================================

    @Test
    fun `T4 커서 1페이지 — owner 는 1페이지`() = runTest {
        val page1 = buildPermanentPage("P1", pageSettings = a5Settings())
        val page2 = buildPermanentPage("P2")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val cursor = cursorAt(page1)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        assertEquals(CurrentPageSettings(page1.id, page1.pageSettings), vm.currentPageSettings.value)
    }

    @Test
    fun `T4 커서 2페이지 — owner 는 2페이지`() = runTest {
        val page1 = buildPermanentPage("P1", pageSettings = a5Settings())
        val page2 = buildPermanentPage("P2")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val cursor = cursorAt(page2)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        assertEquals(CurrentPageSettings(page2.id, page2.pageSettings), vm.currentPageSettings.value)
    }

    @Test
    fun `T4 Ephemeral 밴드 커서 — owner 는 부모 PermanentPage`() = runTest {
        val ephemeralId = PageId.generate()
        val owner = buildPermanentPage("fit", "band", pageSettings = a5Settings(), ephemeralPageIds = listOf(ephemeralId))
        val bandParagraphId = owner.flow.paragraphs[1].id
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = a5Settings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        val doc = Document(id = DocumentId.generate(), pages = listOf(owner, ephemeralPage), metadata = null)
        val cursorInBand = Cursor(pageId = ephemeralId, paragraphId = bandParagraphId, charOffset = 0)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursorInBand, Selection.collapsed(cursorInBand))

        assertEquals(CurrentPageSettings(owner.id, owner.pageSettings), vm.currentPageSettings.value)
    }

    /**
     * T4 추가 케이스 — owner PermanentPage 가 `pages[0]` 이 아닌 국면의 Ephemeral 밴드 커서.
     * 위 두 T4 Ephemeral 테스트는 owner 가 우연히 `pages[0]` 이라, Ephemeral 정규화(owner 조회)와
     * 첫 페이지 폴백(`pages.first()`/`pages[0]`)이 같은 값을 반환해 구조적으로 구별되지 않는다.
     * 이 케이스는 owner 를 `pages[1]` 로 둬 그 축을 분리한다.
     */
    @Test
    fun `T4 다중 PermanentPage 안 Ephemeral 밴드 커서 — owner 는 pages 0 이 아닌 소속 PermanentPage`() = runTest {
        val page1 = buildPermanentPage("P1")
        val ephemeralId = PageId.generate()
        val page2 = buildPermanentPage(
            "fit",
            "band",
            pageSettings = a5Settings(),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val bandParagraphId = page2.flow.paragraphs[1].id
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = a5Settings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2, ephemeralPage), metadata = null)
        val cursorInBand = Cursor(pageId = ephemeralId, paragraphId = bandParagraphId, charOffset = 0)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursorInBand, Selection.collapsed(cursorInBand))

        val state = vm.currentPageSettings.value
        assertEquals(
            "owner 는 page2(pages[1]) — Ephemeral 정규화가 소속 PermanentPage 를 정확히 가리킨다",
            CurrentPageSettings(page2.id, page2.pageSettings),
            state
        )
        assertNotEquals(
            "page1(pages[0])의 설정과 달라야 한다 — 첫 페이지 폴백이었다면 이 값과 같아진다",
            CurrentPageSettings(page1.id, page1.pageSettings),
            state
        )
    }

    // ========================================
    // T5 — new == 대상 현재값 (무변동 guard)
    // ========================================

    @Test
    fun `T5 new 가 대상 현재값과 동일 — dispatch 0, canUndo 유지, unchanged debug 채록`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val cursor = cursorAt(page)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        vm.applyPageSettingsToCurrentPage(basePageSettings = page.pageSettings, newPageSettings = page.pageSettings)

        assertSame("document 인스턴스 불변", doc, vm.document.value)
        assertFalse("무변동 dispatch 는 canUndo 를 true 로 만들지 않는다", vm.canUndo.value)
        assertTrue(
            "unchanged debug 채록",
            recordingLogger.debugs.any { it.message.contains("unchanged") }
        )
    }

    // ========================================
    // T6 — 1페이지 A5 · 2페이지 DEFAULT, new = 1페이지와 동일해지는 값 (2차 삼킴 방지)
    // ========================================

    @Test
    fun `T6 new 가 1페이지 값과 우연히 같아도 커서 2페이지 기준으로 dispatch 된다`() = runTest {
        val page1 = buildPermanentPage("P1", pageSettings = a5Settings())
        val page2 = buildPermanentPage("P2", pageSettings = PageSettings.DEFAULT)
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val cursor = cursorAt(page2)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        // new 는 1페이지의 현재값(A5)과 우연히 같다 — 첫 페이지 기준 guard 였다면 삼켜졌을 케이스.
        vm.applyPageSettingsToCurrentPage(basePageSettings = page2.pageSettings, newPageSettings = a5Settings())

        val resultDoc = vm.document.value
        assertEquals(a5Settings(), (resultDoc.pages[1] as PermanentPage).pageSettings)
        assertTrue("2페이지 기준 실제 변경이므로 dispatch 발생", vm.canUndo.value)
    }

    // ========================================
    // T7 — stale base (조립 세대 어긋남)
    // ========================================

    @Test
    fun `T7 base 가 대상 현재값과 다름 — dispatch 0, stale base warning 채록`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val cursor = cursorAt(page)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        val staleBase = a5Settings()
        vm.applyPageSettingsToCurrentPage(basePageSettings = staleBase, newPageSettings = PageSettings.DEFAULT)

        assertSame("document 인스턴스 불변", doc, vm.document.value)
        assertTrue(
            "stale base warning 채록",
            recordingLogger.warnings.any { it.message.contains("stale base") }
        )
    }

    // ========================================
    // T8 — owner 해상 실패 (존재하지 않는 paragraphId)
    // ========================================

    @Test
    fun `T8 owner 해상 실패 — dispatch 0, owner unresolved warning 채록`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val danglingCursor = Cursor(pageId = page.id, paragraphId = ParagraphId.generate(), charOffset = 0)
        val vm = newViewModel(doc)
        vm.setDocument(doc, danglingCursor, Selection.collapsed(danglingCursor))

        vm.applyPageSettingsToCurrentPage(basePageSettings = PageSettings.DEFAULT, newPageSettings = a5Settings())

        assertSame("document 인스턴스 불변", doc, vm.document.value)
        assertTrue(
            "owner unresolved warning 채록 — 무음 drop 아님",
            recordingLogger.warnings.any { it.message.contains("owner unresolved") }
        )
    }

    // ========================================
    // T9 — compute: 해상 실패 입력 → (null, DEFAULT)
    // ========================================

    @Test
    fun `T9 owner 해상 실패 입력 — currentPageSettings 는 (null, DEFAULT)`() = runTest {
        val page = buildPermanentPage("Only")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val danglingCursor = Cursor(pageId = page.id, paragraphId = ParagraphId.generate(), charOffset = 0)
        val vm = newViewModel(doc)
        vm.setDocument(doc, danglingCursor, Selection.collapsed(danglingCursor))

        val state = vm.currentPageSettings.value
        assertNull("owner 해상 실패 시 ownerPageId 는 null", state.ownerPageId)
        assertEquals("owner 해상 실패 시 DEFAULT 폴백", PageSettings.DEFAULT, state.pageSettings)
    }

    // ========================================
    // T10 — Turbine: MoveCursor 로 2페이지 이동 → currentPageSettings 방출
    // ========================================

    @Test
    fun `T10 MoveCursor 로 2페이지 이동 — currentPageSettings 가 2페이지 값을 방출`() = runTest {
        val page1 = buildPermanentPage("P1a", "P1b")
        val page2 = buildPermanentPage("P2", pageSettings = a5Settings())
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val cursor = cursorAt(page1, paragraphIndex = 0)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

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

            assertEquals(CurrentPageSettings(page2.id, page2.pageSettings), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ========================================
    // T11 — 같은 페이지 내 커서 이동 → flow 무방출
    // ========================================

    @Test
    fun `T11 같은 페이지 내 커서 이동 — currentPageSettings 무방출 (StateFlow conflation)`() = runTest {
        val page1 = buildPermanentPage("P1a", "P1b")
        val page2 = buildPermanentPage("P2")
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        val cursor = cursorAt(page1, paragraphIndex = 0)
        val vm = newViewModel(doc)
        vm.setDocument(doc, cursor, Selection.collapsed(cursor))

        vm.currentPageSettings.test {
            assertEquals(CurrentPageSettings(page1.id, page1.pageSettings), awaitItem())

            val samePageParagraphId = page1.flow.paragraphs[1].id
            layoutEngine.stubTextHitResult = TextHitResult(
                paragraphId = samePageParagraphId,
                paragraphIndex = 1,
                lineIndex = 0,
                segmentIndex = 0,
                charOffset = 0
            )
            vm.dispatch(
                EditorCommand.MoveCursor(
                    CursorTarget.Coordinate(pageId = page1.id, pointPageLocal = PointEMU(0L, 0L))
                )
            )

            // 전건: 커서가 실제로 같은 페이지 안 다른 Paragraph 로 이동했음을 고정한다.
            // 스텁이 빗나가거나 MoveCursor 가 미해상 no-op 이 되어도 expectNoEvents() 만으로는
            // 통과하므로(공허 통과), 이동 자체를 먼저 단정한다.
            assertEquals(samePageParagraphId, vm.cursor.value.paragraphId)

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
