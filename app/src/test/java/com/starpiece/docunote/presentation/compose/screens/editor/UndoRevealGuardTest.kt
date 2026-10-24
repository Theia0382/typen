package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.presentation.compose.screens.RevealResolution
import com.starpiece.docunote.presentation.compose.screens.ViewportSkipReason
import com.starpiece.docunote.presentation.compose.screens.ViewportWriteDetail
import com.starpiece.docunote.presentation.compose.screens.ViewportWriteOutcome
import com.starpiece.docunote.presentation.compose.screens.ViewportWriteRecorder
import com.starpiece.docunote.presentation.compose.screens.ViewportWriter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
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
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 되돌림(Undo/Redo) 지점 가시화 — 실 [EditorScreenHost] 조립 위
 * ([PageNavigationGuardHarness.hostEditor]) guard-first 가드(G1·G2·G3·G5·G-R9).
 *
 * # 오라클 규율
 *
 * 어느 가드도 [com.starpiece.docunote.presentation.rendering.ViewportCalculator
 * .computeBringIntoViewTransform] 을 호출해 기대값을 만들지 않는다. 기대값은
 * [PageNavigationGuardHarness] 의 고정 기하(scale=1 전제, `assertFitScaleIsOne` 이 매 leg 에서
 * 그 전제를 스스로 단언한다)와 renderer Spec §20.3 의 scale=1 퇴화식(`offsetY = bandTop − p` /
 * `bandBottom + p − viewportHeightPx`, `p = FOLLOW_EDGE_INSET_FACTOR × viewportHeight`)으로
 * 손계산한다 — [CaretFollowScrollGuardTest] 의 규율과 같다.
 *
 * # "RED" 의 두 종류
 *
 * G1·G3·G5·G-R9(leg①·②)는 **뷰포트 추종·강조 결선 이전 HEAD 에서 pre-fix RED 를 실측**한 가드다 —
 * 결선이 없으므로 Undo/Redo 가 화면을 전혀 움직이지 않는다(G1: `AddOverlay`/`undo` 는 cursor 를
 * 건드리지 않아 `CaretFollowKey`(`data class`) 값이 동일해 추종 `LaunchedEffect` 조차 재시작하지
 * 않는다 / G3: 규칙 4 가 비-TextInput 모드를 이미 봉쇄한다 / G5: `RevealHighlightLayerTestTags
 * .REVEAL_CANVAS` 노드 자체가 없다(그 HEAD 에서 강조 Layer 는 신설만 되어 있고 EditorCanvas
 * 트리에 배치되지 않았다) / G-R9: reveal 경로 자체가 없어 착지가 caret 밴드로 수렴하고 억제
 * 대상도 없다). G2 는 **판별력이 없다** — 결선 이전에도 일반 추종이 우연히 같은 caret 밴드로
 * 이동시키므로 pre-fix 에도 GREEN 이며, 회귀 방지용으로만 둔다(문면 명시).
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class UndoRevealGuardTest : com.starpiece.docunote.BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun px(emu: Long): Float = emu / PageNavigationGuardHarness.EMU_PER_PX.toFloat()

    private fun scopedLayoutEngine(): LayoutEngine {
        val scope = GlobalContext.get().getScopeOrNull("editor-${PageNavigationGuardHarness.ITEM_ID}")
            ?: error("전제 — editor scope 를 찾지 못했다")
        return scope.get<EditorDependencies>().layoutEngine
    }

    private fun contentAnchorRootY(): Float = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)

    private val recorder = ViewportWriteRecorder()

    /** 되돌림 writer 의 기록 가운데 해상된 밴드(이동 · 이동 0 모두). */
    private fun revealBands(): List<ViewportWriteDetail.RevealBand> =
        recorder.records.filter { it.writer == ViewportWriter.REVEAL }.mapNotNull {
            when (val outcome = it.outcome) {
                is ViewportWriteOutcome.Wrote -> outcome.detail
                is ViewportWriteOutcome.Skipped -> outcome.detail
                ViewportWriteOutcome.LatchCleared -> null
            } as? ViewportWriteDetail.RevealBand
        }

    /** 되돌림 writer 가 대상 기하 미해상으로 건너뛴 기록 수. */
    private fun revealUnresolvedCount(): Int =
        recorder.skipped(ViewportWriter.REVEAL).count { it.reason == ViewportSkipReason.REVEAL_UNRESOLVED }

    /**
     * [panToTop] 이 닿는 offsetY — 주축 하한 `−viewportHeight/2`(문서 위 끝이 화면 세로 중앙, scale 1).
     * 대형 아래 방향 swipe 의 초과폭은 clamp 가 흡수한다.
     */
    private fun panTopOffsetY(viewportRect: Rect): Float = -viewportRect.height / 2f

    private fun panToTop(viewportRect: Rect) {
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(touchX, viewportRect.top + 20f),
                end = Offset(touchX, viewportRect.top + 20f + 5_000f),
                durationMillis = 300
            )
        }
        composeTestRule.waitForIdle()
    }

    private fun panToBottom(viewportRect: Rect, cumulativeHeightPx: Float) {
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(touchX, viewportRect.top + viewportRect.height - 20f),
                end = Offset(touchX, viewportRect.top + viewportRect.height - 20f - (cumulativeHeightPx + viewportRect.height)),
                durationMillis = 300
            )
        }
        composeTestRule.waitForIdle()
    }

    private fun rectangleShape(
        bounds: RectEMU,
        transform: ElementTransform = ElementTransform.IDENTITY,
        id: ElementId = ElementId.generate()
    ) = ShapeElement(
        id = id,
        bounds = bounds,
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))
        ),
        style = ShapeStyle.DEFAULT,
        transform = transform
    )

    // ============================================================
    // G1 — overlay entry undo, 뷰포트가 되돌림 밴드로 이동해야 한다 (pre-fix RED)
    // ============================================================

    @Test
    fun `G1 overlay entry undo`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page3 = document.pages[2]
        val leftPx = 100L
        val topPx = 200L
        val rightPx = 250L
        val bottomPx = 350L
        val bounds = RectEMU(
            left = leftPx * PageNavigationGuardHarness.EMU_PER_PX,
            top = topPx * PageNavigationGuardHarness.EMU_PER_PX,
            right = rightPx * PageNavigationGuardHarness.EMU_PER_PX,
            bottom = bottomPx * PageNavigationGuardHarness.EMU_PER_PX
        )

        editorViewModel.dispatch(
            EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(page3.id),
                element = rectangleShape(bounds)
            )
        )
        composeTestRule.waitForIdle()

        panToTop(viewportRect)
        val rootYAfterPan = contentAnchorRootY()
        assertWithMessage(
            "전제 — pan 뒤 offsetY=${panTopOffsetY(viewportRect)}(주축 하한 −viewportHeight/2 — 문서 위 끝이 " +
                "화면 세로 중앙)이어야 한다(실측 rootY=$rootYAfterPan, 기대=${viewportRect.top - panTopOffsetY(viewportRect)})"
        ).that(rootYAfterPan.toDouble()).isWithin(1.0).of((viewportRect.top - panTopOffsetY(viewportRect)).toDouble())

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        // page3(index 2) top = 2 × (900 + 이웃한 page 사이 간격 54,000 / 5,715 = 9.448819).
        val pageTop = 2 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
        val bandBottomPx = pageTop + bottomPx.toFloat()
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = bandBottomPx - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 pan 직후(${panTopOffsetY(viewportRect)})보다 1 넘게 커야 구분된다"
        ).that(expectedOffsetY).isGreaterThan(panTopOffsetY(viewportRect) + 1f)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G1 — overlay entry undo 뒤 되돌림 밴드(page3 shape bounds)로 뷰포트가 이동해야 " +
                "한다(기대 rootY=$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // G6 — 이동 이력(transform) 있는 element 의 되돌림 밴드는 표시 rect 로 착지한다
    //   (pre-fix RED)
    //
    // 수리 전 RevealTargetScanner.diffOverlays 는 .bounds(변환 이전 base rect)를 읽었으므로 착지가
    //   px(bounds.bottom) 기준이 되어 Δ 만큼 어긋났다 — 실기기에서 관측된 +800 px 편차의 단위
    //   재현. 기대값은 renderer Spec §20.3 scale=1 퇴화식을 손계산하며 computeBringIntoViewTransform
    //   도 displayBoundsEmu 도 호출하지 않는다.
    // ============================================================

    @Test
    fun `G6 이동이력 element 되돌림 밴드는 표시 rect 로 착지`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page3 = document.pages[2]
        val leftPx = 100L
        val topPx = 200L
        val rightPx = 250L
        val bottomPx = 350L
        val bounds = RectEMU(
            left = leftPx * PageNavigationGuardHarness.EMU_PER_PX,
            top = topPx * PageNavigationGuardHarness.EMU_PER_PX,
            right = rightPx * PageNavigationGuardHarness.EMU_PER_PX,
            bottom = bottomPx * PageNavigationGuardHarness.EMU_PER_PX
        )
        val deltaPx = 300L
        val deltaEmu = deltaPx * PageNavigationGuardHarness.EMU_PER_PX
        assertWithMessage(
            "전제(판별력) — px(Δ)=${px(deltaEmu)} 가 1 초과여야 변환 이전 base rect 착지와 구분된다"
        ).that(px(deltaEmu)).isGreaterThan(1f)

        editorViewModel.dispatch(
            EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(page3.id),
                element = rectangleShape(bounds, transform = ElementTransform(offsetY = deltaEmu))
            )
        )
        composeTestRule.waitForIdle()

        panToTop(viewportRect)
        val rootYAfterPan = contentAnchorRootY()
        assertWithMessage(
            "전제 — pan 뒤 offsetY=${panTopOffsetY(viewportRect)}(주축 하한 −viewportHeight/2 — 문서 위 끝이 " +
                "화면 세로 중앙)이어야 한다(실측 rootY=$rootYAfterPan, 기대=${viewportRect.top - panTopOffsetY(viewportRect)})"
        ).that(rootYAfterPan.toDouble()).isWithin(1.0).of((viewportRect.top - panTopOffsetY(viewportRect)).toDouble())

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        // page3(index 2) top = 2 × (900 + 이웃한 page 사이 간격 54,000 / 5,715 = 9.448819).
        val pageTop = 2 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
        val bandBottomPx = pageTop + px(bounds.bottom + deltaEmu)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = bandBottomPx - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 pan 직후(${panTopOffsetY(viewportRect)})보다 1 넘게 커야 구분된다"
        ).that(expectedOffsetY).isGreaterThan(panTopOffsetY(viewportRect) + 1f)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G6 — 이동 이력 element 의 되돌림 밴드는 표시 rect(bounds + transform)로 착지해야 " +
                "한다(기대 rootY=$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // G7 — 0 자로 붕괴하는 되돌림 대상(pre-fix RED)
    //
    // 수리 전 RevealGeometryResolver.resolveRevealGeometry 의 ParagraphSpan 갈래는
    //   fragments.firstOrNull() ?: return null 이어서, span 이 덮는 문단이 전부 0 자로 붕괴하면
    //   (resolveSelectionBounds 가 charStart>=charEnd 조기 반환으로 fragment 를 못 만든다)
    //   기하가 null 로 떨어져 이동·강조가 전혀 발화하지 않았다.
    // ============================================================

    /**
     * page3 의 flow 를 빈 문단(runs 는 빈 문자열 Run 1개 — 비어 있지 않다) 1개로 치환한 문서.
     * [PageNavigationGuardHarness.buildStaticDocument] 의 page3 는 비지 않은 문단이라 그대로는
     * 정의역 밖이다(private 헬퍼라 이 파일이 직접 재구성한다).
     */
    private fun buildEmptyParagraphPage3Document(): Document {
        val base = PageNavigationGuardHarness.buildStaticDocument(3)
        val page3 = base.pages[2] as PermanentPage
        val emptyParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
        )
        val newPage3 = PermanentPage(
            id = page3.id,
            pageSettings = page3.pageSettings,
            overlays = page3.overlays,
            flow = TextFlow(listOf(emptyParagraph)),
            ephemeralPageIds = page3.ephemeralPageIds
        )
        return Document(id = base.id, pages = listOf(base.pages[0], base.pages[1], newPage3), metadata = base.metadata)
    }

    @Test
    fun `G7 leg1 0자 되돌림 대상은 caret 줄 밴드로 이동`() {
        val document = buildEmptyParagraphPage3Document()
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page3 = document.pages[2] as PermanentPage
        val emptyParagraph = page3.flow.paragraphs.first()
        val cursor = Cursor(paragraphId = emptyParagraph.id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.InsertText(text = "X"))
        composeTestRule.waitForIdle()

        panToTop(viewportRect)
        val rootYAfterPan = contentAnchorRootY()
        assertWithMessage(
            "전제 — pan 뒤 offsetY=${panTopOffsetY(viewportRect)}(주축 하한 −viewportHeight/2 — 문서 위 끝이 " +
                "화면 세로 중앙)이어야 한다(실측 rootY=$rootYAfterPan, 기대=${viewportRect.top - panTopOffsetY(viewportRect)})"
        ).that(rootYAfterPan.toDouble()).isWithin(1.0).of((viewportRect.top - panTopOffsetY(viewportRect)).toDouble())

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val layoutEngine = scopedLayoutEngine()
        val restoredDocument = editorViewModel.document.value
        val restoredCursor = editorViewModel.cursor.value
        val caret = layoutEngine.resolveCaretPosition(
            restoredDocument, restoredCursor.paragraphId, restoredCursor.charOffset, restoredCursor.affinity
        ) ?: error("전제 — caret 해상 실패(cursor=$restoredCursor)")
        assertWithMessage("전제 — caret 이 page3 첫(유일) 줄이어야 한다(top==0)").that(caret.rect.top).isEqualTo(0L)

        // page3(index 2) top = 2 × (900 + 이웃한 page 사이 간격 54,000 / 5,715 = 9.448819).
        val pageTop = 2 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 pan 직후(${panTopOffsetY(viewportRect)})보다 1 넘게 커야 구분된다"
        ).that(expectedOffsetY).isGreaterThan(panTopOffsetY(viewportRect) + 1f)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G7 leg① — 0 자로 붕괴한 되돌림 대상도 caret 줄 밴드(측정 폭 폴백)로 이동해야 " +
                "한다(기대 rootY=$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    /**
     * leg① 과 같은 붕괴 시나리오를, caret 줄이 **이미 여백 밴드 안**에 오도록 top margin 을 둔
     * 1 페이지 문서로 반복한다 — 이동은 0 이어야 하지만(이미 화면 안이면 이동하지 않는 것과
     * 동형), 기하가 해상됐다는 사실은 이동으로는 드러나지 않으므로 되돌림 writer 의 폴백 밴드 기록으로만
     * 판별된다. margin 은 pR(viewport 4%) 을 넉넉히 넘는 값으로 고정해 caret
     * 밴드가 margin 안에 들어오게 한다.
     */
    private fun buildEmptyParagraphMarginBandDocument(): Document {
        val marginTopPx = 300L
        val settings = PageSettings(
            pageSize = PageSize(
                widthEmu = PageNavigationGuardHarness.PAGE_WIDTH_PX.toLong() * PageNavigationGuardHarness.EMU_PER_PX,
                heightEmu = PageNavigationGuardHarness.PAGE_HEIGHT_PX.toLong() * PageNavigationGuardHarness.EMU_PER_PX
            ),
            margins = PageMargins(
                left = 0L, top = marginTopPx * PageNavigationGuardHarness.EMU_PER_PX, right = 0L, bottom = 0L
            )
        )
        val emptyParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
        )
        val page1 = PermanentPage(
            id = PageId.generate(), pageSettings = settings, overlays = emptyList(),
            flow = TextFlow(listOf(emptyParagraph)), ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page1), metadata = null)
    }

    @Test
    fun `G7 leg2 이미 여백밴드 안이면 이동 0 이고 폴백 밴드 기록만 남는다`() {
        val document = buildEmptyParagraphMarginBandDocument()
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page1 = document.pages[0] as PermanentPage
        val emptyParagraph = page1.flow.paragraphs.first()
        val cursor = Cursor(paragraphId = emptyParagraph.id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.InsertText(text = "X"))
        composeTestRule.waitForIdle()

        val rootYBefore = contentAnchorRootY()

        val layoutEngine = scopedLayoutEngine()
        val preCaret = layoutEngine.resolveCaretPosition(
            document, emptyParagraph.id, 0, CursorAffinity.Downstream
        ) ?: error("전제 — caret 해상 실패")
        val pR = 0.04f * viewportRect.height
        val insetBottom = viewportRect.height - pR
        assertWithMessage(
            "전제 — caret band(top=${px(preCaret.rect.top)}, bottom=${px(preCaret.rect.bottom)}) 가 " +
                "여백 밴드 안(insetTop=$pR..insetBottom=$insetBottom)이어야 이동-0 을 판별한다"
        ).that(px(preCaret.rect.top) >= pR && px(preCaret.rect.bottom) <= insetBottom).isTrue()

        recorder.clear()
        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val rootYAfter = contentAnchorRootY()
        assertWithMessage(
            "G7 leg② — 이미 여백 밴드 안이면 이동 0 이어야 한다(기대=$rootYBefore, 실측=$rootYAfter)"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of(rootYBefore.toDouble())

        val fallbackBands = revealBands().count { it.resolution == RevealResolution.TEXT_COLLAPSED_FALLBACK }
        val unresolved = revealUnresolvedCount()
        assertWithMessage(
            "G7 leg② — 0 자 되돌림 대상이 해상되면 폴백 밴드 기록이 1건 이상이어야 한다(실측=$fallbackBands)"
        ).that(fallbackBands).isAtLeast(1)
        assertWithMessage(
            "G7 leg② — 폴백 갈래에서는 미해상 기록이 없어야 한다(실측=$unresolved)"
        ).that(unresolved).isEqualTo(0)

        composeTestRule.onNodeWithTag(RevealHighlightLayerTestTags.REVEAL_CANVAS).assertExists()
    }

    // ============================================================
    // G8 — 페이지 횡단 이동(RelocateOverlay) 되돌림의 뷰포트 추종 — 대상이 도착 페이지여야
    //   한다. 수리 전 RevealTargetScanner 는 문서 순서를 페이지별로 훑다 첫 페이지에서
    //   즉시 반환해, "옮겨 간" element 의 옛 자리(출발 페이지)가 이미 여백 밴드 안이면 그 자리를
    //   대상으로 잘못 반환하고(false), write 자체가 발생하지 않는다(pre-fix RED).
    // ============================================================

    @Test
    fun `G8 leg1 앞에서 뒤로 옮긴 되돌림은 도착 페이지로 이동`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page1 = document.pages[0]
        val page3 = document.pages[2]
        val elementId = ElementId.generate()
        val leftPx = 100L
        val topPx = 200L
        val rightPx = 250L
        val bottomPx = 350L
        val bounds = RectEMU(
            left = leftPx * PageNavigationGuardHarness.EMU_PER_PX,
            top = topPx * PageNavigationGuardHarness.EMU_PER_PX,
            right = rightPx * PageNavigationGuardHarness.EMU_PER_PX,
            bottom = bottomPx * PageNavigationGuardHarness.EMU_PER_PX
        )

        editorViewModel.dispatch(
            EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(page3.id),
                element = rectangleShape(bounds, id = elementId)
            )
        )
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(
            EditorCommand.RelocateOverlay(
                fromPageId = page3.id,
                toPageId = page1.id,
                element = rectangleShape(bounds, id = elementId)
            )
        )
        composeTestRule.waitForIdle()

        panToTop(viewportRect)
        val rootYAfterPan = contentAnchorRootY()
        assertWithMessage(
            "전제 — pan 뒤 offsetY=${panTopOffsetY(viewportRect)}(주축 하한 −viewportHeight/2 — 문서 위 끝이 " +
                "화면 세로 중앙)이어야 한다(실측 rootY=$rootYAfterPan, 기대=${viewportRect.top - panTopOffsetY(viewportRect)})"
        ).that(rootYAfterPan.toDouble()).isWithin(1.0).of((viewportRect.top - panTopOffsetY(viewportRect)).toDouble())
        // pan 직후 가시 content 세로 구간 = [offsetY, offsetY + V] = [−V/2, V/2], 여백 밴드 하변 =
        //   −V/2 + V − 0.04·V = 0.46·V.
        assertWithMessage(
            "전제 — pre-fix 자리(page1, bottomPx=$bottomPx)가 여백 밴드 안이어야 write 억제의 " +
                "근거가 성립한다(상한=${0.46f * viewportRect.height})"
        ).that(bottomPx.toFloat()).isAtMost(0.46f * viewportRect.height)

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        // page3(index 2) top = 2 × (900 + 이웃한 page 사이 간격 54,000 / 5,715 = 9.448819).
        val pageTop = 2 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
        val bandBottomPx = pageTop + bottomPx.toFloat()
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = bandBottomPx - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 pan 직후(${panTopOffsetY(viewportRect)})보다 1 넘게 커야 구분된다"
        ).that(expectedOffsetY).isGreaterThan(panTopOffsetY(viewportRect) + 1f)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G8 leg① — 앞 → 뒤로 옮긴 되돌림은 도착(page3) 페이지 밴드로 이동해야 한다" +
                "(기대 rootY=$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    @Test
    fun `G8 leg2 redo 로 다시 옮긴 되돌림도 도착 페이지로 이동`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page1 = document.pages[0]
        val page3 = document.pages[2]
        val elementId = ElementId.generate()
        val leftPx = 100L
        val topPx = 200L
        val rightPx = 250L
        val bottomPx = 350L
        val deltaPx = 100L
        val bounds = RectEMU(
            left = leftPx * PageNavigationGuardHarness.EMU_PER_PX,
            top = topPx * PageNavigationGuardHarness.EMU_PER_PX,
            right = rightPx * PageNavigationGuardHarness.EMU_PER_PX,
            bottom = bottomPx * PageNavigationGuardHarness.EMU_PER_PX
        )
        val deltaEmu = deltaPx * PageNavigationGuardHarness.EMU_PER_PX

        editorViewModel.dispatch(
            EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(page1.id),
                element = rectangleShape(bounds, id = elementId)
            )
        )
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(
            EditorCommand.RelocateOverlay(
                fromPageId = page1.id,
                toPageId = page3.id,
                element = rectangleShape(bounds, transform = ElementTransform(offsetY = deltaEmu), id = elementId)
            )
        )
        composeTestRule.waitForIdle()

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        panToTop(viewportRect)
        val rootYAfterPan = contentAnchorRootY()
        assertWithMessage(
            "전제 — pan 뒤 offsetY=${panTopOffsetY(viewportRect)}(주축 하한 −viewportHeight/2 — 문서 위 끝이 " +
                "화면 세로 중앙)이어야 한다(실측 rootY=$rootYAfterPan, 기대=${viewportRect.top - panTopOffsetY(viewportRect)})"
        ).that(rootYAfterPan.toDouble()).isWithin(1.0).of((viewportRect.top - panTopOffsetY(viewportRect)).toDouble())

        editorViewModel.redo()
        composeTestRule.waitForIdle()

        // page3(index 2) top = 2 × (900 + 이웃한 page 사이 간격 54,000 / 5,715 = 9.448819).
        val pageTop = 2 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
        val bandBottomPx = pageTop + bottomPx.toFloat() + deltaPx.toFloat()
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = bandBottomPx - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 pan 직후(${panTopOffsetY(viewportRect)})보다 1 넘게 커야 구분된다"
        ).that(expectedOffsetY).isGreaterThan(panTopOffsetY(viewportRect) + 1f)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G8 leg② — Redo 로 다시 옮긴 되돌림도 도착(page3) 페이지 밴드로 이동해야 한다" +
                "(기대 rootY=$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    /**
     * G8 leg③ — 성공 경로의 되돌림 밴드 기록(해상 종류 · 페이지 번호)이 실제 대상과 정합한다. G8 leg①
     * 과 같은 시나리오(page3 → page1 이동을 되돌려 page3 로 복원)에서 undo 직전 기록을 비우고
     * 밴드 기록 1건만 남는지, 그 값이 실제 착지 페이지(page3, 문서 순서 3번째)와 일치하는지 본다.
     */
    @Test
    fun `G8 leg3 성공 경로 기록에 해상 종류와 페이지 번호가 남는다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page1 = document.pages[0]
        val page3 = document.pages[2]
        val elementId = ElementId.generate()
        val bounds = RectEMU(
            left = 100L * PageNavigationGuardHarness.EMU_PER_PX,
            top = 200L * PageNavigationGuardHarness.EMU_PER_PX,
            right = 250L * PageNavigationGuardHarness.EMU_PER_PX,
            bottom = 350L * PageNavigationGuardHarness.EMU_PER_PX
        )

        editorViewModel.dispatch(
            EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(page3.id),
                element = rectangleShape(bounds, id = elementId)
            )
        )
        composeTestRule.waitForIdle()
        editorViewModel.dispatch(
            EditorCommand.RelocateOverlay(
                fromPageId = page3.id,
                toPageId = page1.id,
                element = rectangleShape(bounds, id = elementId)
            )
        )
        composeTestRule.waitForIdle()
        panToTop(viewportRect)

        recorder.clear()
        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val bands = revealBands()
        assertWithMessage(
            "G8 leg③ — 해상된 밴드 기록이 정확히 1건이어야 한다(실측=${bands.size})"
        ).that(bands).hasSize(1)
        assertWithMessage(
            "G8 leg③ — 기록에 해상 종류(OVERLAY)와 착지 페이지 번호(3)가 남아야 한다(실측=${bands.firstOrNull()})"
        ).that(bands.single().resolution to bands.single().pageNumber).isEqualTo(RevealResolution.OVERLAY to 3)
        val unresolved = revealUnresolvedCount()
        assertWithMessage(
            "G8 leg③ — 해상이 성공했으므로 미해상 기록은 0 이어야 한다(실측=$unresolved)"
        ).that(unresolved).isEqualTo(0)
    }

    // ============================================================
    // G2 — 텍스트 축, 판별력 없음(회귀 방지용, pre-fix 에도 GREEN)
    // ============================================================

    @Test
    fun `G2 텍스트 축 회귀방지용 판별력없음`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page3Paragraph = (document.pages[2] as PermanentPage).flow.paragraphs.first()
        val endCursor = Cursor(paragraphId = page3Paragraph.id, charOffset = page3Paragraph.textLength())
        editorViewModel.setDocument(document, endCursor, Selection.collapsed(endCursor))
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.InsertText(text = "X"))
        composeTestRule.waitForIdle()

        panToTop(viewportRect)

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val layoutEngine = scopedLayoutEngine()
        val restoredDocument = editorViewModel.document.value
        val restoredCursor = editorViewModel.cursor.value
        val caret = layoutEngine.resolveCaretPosition(
            restoredDocument, restoredCursor.paragraphId, restoredCursor.charOffset, restoredCursor.affinity
        ) ?: error("전제 — caret 해상 실패(cursor=$restoredCursor)")
        assertWithMessage("전제 — caret 이 page3 첫(유일) 줄이어야 한다(top==0)").that(caret.rect.top).isEqualTo(0L)

        // page3(index 2) top = 2 × (900 + 이웃한 page 사이 간격 54,000 / 5,715 = 9.448819).
        val pageTop = 2 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G2 텍스트 축(판별력 없음 — 일반 추종이 우연히 같은 자리로 옮긴다, 회귀 방지용) — " +
                "기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // G3 — 도형 도구 무장 중에도 undo 가 화면을 움직인다(InputMode 게이트 없음) (pre-fix RED)
    // ============================================================

    @Test
    fun `G3 도형도구 무장중에도 undo 가 화면을 움직인다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page3Paragraph = (document.pages[2] as PermanentPage).flow.paragraphs.first()
        val endCursor = Cursor(paragraphId = page3Paragraph.id, charOffset = page3Paragraph.textLength())
        editorViewModel.setDocument(document, endCursor, Selection.collapsed(endCursor))
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.InsertText(text = "X"))
        composeTestRule.waitForIdle()

        panToTop(viewportRect)

        // InputMode.ShapeDrawing 무장 — INSERT 탭 → 사각형 도구(기존 semantics, 라벨은 locator 다
        // — 오라클이 아니다. G3 의 모드 진입은 프로덕션 변경 0 으로 성립한다).
        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("사각형").performClick()
        composeTestRule.waitForIdle()

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val layoutEngine = scopedLayoutEngine()
        val restoredDocument = editorViewModel.document.value
        val restoredCursor = editorViewModel.cursor.value
        val caret = layoutEngine.resolveCaretPosition(
            restoredDocument, restoredCursor.paragraphId, restoredCursor.charOffset, restoredCursor.affinity
        ) ?: error("전제 — caret 해상 실패(cursor=$restoredCursor)")

        // page3(index 2) top = 2 × (900 + 이웃한 page 사이 간격 54,000 / 5,715 = 9.448819).
        val pageTop = 2 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 pan 직후(${panTopOffsetY(viewportRect)})보다 1 넘게 커야 구분된다"
        ).that(expectedOffsetY).isGreaterThan(panTopOffsetY(viewportRect) + 1f)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G3 — ShapeDrawing 무장 중에도 Undo 되돌림 밴드로 이동해야 한다(InputMode " +
                "게이트 없음) — 기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // G5 — 여백 밴드 안 대상은 이동 0 + 강조 노드 존재 (pre-fix RED — 노드 부재)
    //
    // 노드 단언의 판별 범위 — `REVEAL_CANVAS` 는 always-on sibling(z=2.75, InputMode 분기 밖)
    //   이라 결선 이후에는 강조 대상 유무와 무관하게 존재한다. 따라서 이 단언이 봉인하는 것은
    //   **강조 Layer 가 EditorCanvas 트리에 결선되어 있다**는 사실(pre-fix 에는 노드 자체가
    //   없었다)이지, 이 Undo 프레임에 강조가 실제로 발화했다는 사실이 아니다. 알파 곡선 자체는
    //   RevealFadeFactorTest(정책 층)·RevealFadeIdiomVirtualTimeProbeTest(구동 층)가 봉인하고,
    //   "눈에 보이는 강조" 판정은 이 단위 테스트가 아니라 실기기에서 직접 조작해 확인하는
    //   항목이다.
    // ============================================================

    @Test
    fun `G5 여백밴드 안 대상은 이동 0, 강조 노드는 존재`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page1 = document.pages[0]
        val leftPx = 100L
        val topPx = 400L
        val rightPx = 250L
        val bottomPx = 550L
        val bounds = RectEMU(
            left = leftPx * PageNavigationGuardHarness.EMU_PER_PX,
            top = topPx * PageNavigationGuardHarness.EMU_PER_PX,
            right = rightPx * PageNavigationGuardHarness.EMU_PER_PX,
            bottom = bottomPx * PageNavigationGuardHarness.EMU_PER_PX
        )
        val pR = 0.04f * viewportRect.height
        val insetBottom = viewportRect.height - pR
        assertWithMessage(
            "전제 — band(top=$topPx, bottom=$bottomPx) 가 여백 밴드 안(insetTop=$pR..insetBottom=" +
                "$insetBottom)이어야 이동 0(no-op) 을 판별한다"
        ).that(topPx.toFloat() >= pR && bottomPx.toFloat() <= insetBottom).isTrue()

        val rootYBefore = contentAnchorRootY()

        editorViewModel.dispatch(
            EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(page1.id),
                element = rectangleShape(bounds)
            )
        )
        composeTestRule.waitForIdle()

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val rootYAfter = contentAnchorRootY()
        assertWithMessage(
            "G5 — 여백 밴드 안 대상은 이동 0 이어야 한다(기대=$rootYBefore, 실측=$rootYAfter)"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of(rootYBefore.toDouble())

        composeTestRule.onNodeWithTag(RevealHighlightLayerTestTags.REVEAL_CANVAS).assertExists()
    }

    // ============================================================
    // G-R9 — 규칙 ⑨, 2 leg. 착지만으로는 규칙 ⑨ 를 단독 판별할 수 없다 — 되돌림 writer 가 추종
    //   writer 뒤 순서라 같은 처리에서 추종의 write 를 덮어쓰고, 정렬 결과에 출발 offsetY 가
    //   남지 않으므로(renderer Spec §20.3 출발점 무관성) ⑨ 가 없어도 최종 착지가 같다. 그래서
    //   leg①(착지=되돌림 밴드) + leg②(추종 기록이 규칙 ⑨ 건너뜀 · 추종 쓰기 0건 — ⑨ 자체의 판별)로 나눈다.
    // ============================================================

    private data class MultiParagraphFixture(val document: Document, val paragraphs: List<Paragraph>)

    /**
     * page1(900px, filler 1 문단) + page2(2000px — 뷰포트보다 큰 페이지, 5 문단 "AAAAA".."EEEEE")
     * 문서. [PageNavigationGuardHarness.assertFitScaleIsOne] 의 기본 전제(첫 페이지 900px)를
     * 그대로 성립시키기 위해 짧은 페이지를 **첫 페이지**로 둔다(스펙의 예시 순서(2000,900)와
     * 반대 — scale=1 퇴화식 전제를 지키기 위한 선택이며, 검증 대상(규칙 ⑨)과는 무관하다).
     */
    private fun buildMultiParagraphFixture(): MultiParagraphFixture {
        val fillerSettings = PageSettings(
            pageSize = PageSize(
                widthEmu = PageNavigationGuardHarness.PAGE_WIDTH_PX.toLong() * PageNavigationGuardHarness.EMU_PER_PX,
                heightEmu = PageNavigationGuardHarness.PAGE_HEIGHT_PX.toLong() * PageNavigationGuardHarness.EMU_PER_PX
            ),
            margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
        )
        val tallSettings = fillerSettings.copy(
            pageSize = fillerSettings.pageSize.copy(heightEmu = 2_000L * PageNavigationGuardHarness.EMU_PER_PX)
        )
        fun paragraph(text: String) = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
        )
        val fillerParagraph = paragraph("filler")
        val fillerPage = PermanentPage(
            id = PageId.generate(), pageSettings = fillerSettings, overlays = emptyList(),
            flow = TextFlow(listOf(fillerParagraph)), ephemeralPageIds = emptyList()
        )
        val fiveParagraphs = listOf("AAAAA", "BBBBB", "CCCCC", "DDDDD", "EEEEE").map { paragraph(it) }
        val tallPage = PermanentPage(
            id = PageId.generate(), pageSettings = tallSettings, overlays = emptyList(),
            flow = TextFlow(fiveParagraphs), ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(fillerPage, tallPage), metadata = null)
        return MultiParagraphFixture(document, fiveParagraphs)
    }

    /**
     * G-R9 두 leg 이 공유하는 셋업 — p1..p3(문서 순서 2~4번째 문단) selection 삭제 → 문서 바닥으로
     * pan(복원 범위가 뷰포트 밖 위로 이탈) → 반환은 (editorViewModel, viewportRect, restored 전
     * paragraphs) 이며 호출자가 undo() 를 호출한다(leg② 가 그 직전 기록 수집기 비우기를 끼워야
     * 하므로 undo 자체는 셋업에 포함하지 않는다).
     */
    private fun setUpGR9Scenario(): Triple<EditorViewModel, Rect, MultiParagraphFixture> {
        val fixture = buildMultiParagraphFixture()
        val document = fixture.document
        val paragraphs = fixture.paragraphs
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val p1 = paragraphs[1]
        val p3 = paragraphs[3]
        val anchorCursor = Cursor(paragraphId = p1.id, charOffset = 0)
        val focusCursor = Cursor(paragraphId = p3.id, charOffset = p3.textLength())
        editorViewModel.setDocument(document, focusCursor, Selection(anchor = anchorCursor, focus = focusCursor))
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.DeleteSelection)
        composeTestRule.waitForIdle()

        panToBottom(viewportRect, 900f + 9.448819f + 2_000f) // 누적 높이 = 900 + 간격(54,000 / 5,715) 9.448819 + 2000

        return Triple(editorViewModel, viewportRect, fixture)
    }

    @Test
    fun `G-R9 leg1 규칙9 착지는 되돌림 밴드`() {
        val (editorViewModel, viewportRect, fixture) = setUpGR9Scenario()
        val p1 = fixture.paragraphs[1]
        val p3 = fixture.paragraphs[3]

        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val layoutEngine = scopedLayoutEngine()
        val restoredDocument = editorViewModel.document.value
        val fragments = layoutEngine.resolveSelectionBounds(restoredDocument, p1.id, 0, p3.id, p3.textLength())
        assertWithMessage("전제 — p1..p3 selection 이 1 fragment(같은 PermanentPage) 여야 한다")
            .that(fragments).hasSize(1)
        val bandRect = fragments[0].rects.reduce { acc, r -> acc.union(r) }

        // tallPage 는 2번째 page(index1) — top = 900 + 이웃한 page 사이 간격 9.448819.
        val pageTop = PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX
        val pR = 0.04f * viewportRect.height
        // 주축 pan 밴드 [−viewportHeight/2, cumulative − viewportHeight/2] (cumulative = 900 + 9.448819 + 2000).
        val minOffsetY = panTopOffsetY(viewportRect)
        val maxOffsetY = 900f + 9.448819f + 2_000f - viewportRect.height / 2f
        val expectedOffsetYBand = (pageTop + px(bandRect.top) - pR).coerceIn(minOffsetY, maxOffsetY)
        val expectedRootYBand = viewportRect.top - expectedOffsetYBand

        // 판별력 — caret(p3, 복원 selection 의 focus)기준 착지와 달라야 leg① 이 "배치 권위 =
        //   되돌림 밴드" 를 실제로 갈라 보인다.
        val restoredCursor = editorViewModel.cursor.value
        val caret = layoutEngine.resolveCaretPosition(
            restoredDocument, restoredCursor.paragraphId, restoredCursor.charOffset, restoredCursor.affinity
        ) ?: error("전제 — caret 해상 실패(cursor=$restoredCursor)")
        val expectedOffsetYCaret = (pageTop + px(caret.rect.top) - pR).coerceIn(minOffsetY, maxOffsetY)
        val expectedRootYCaret = viewportRect.top - expectedOffsetYCaret
        assertWithMessage(
            "전제(판별력) — band 기대 rootY($expectedRootYBand) 와 caret 기대 rootY(" +
                "$expectedRootYCaret) 가 달라야 한다"
        ).that(kotlin.math.abs(expectedRootYBand - expectedRootYCaret)).isGreaterThan(1f)

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "G-R9 leg① — Undo 프레임의 배치 권위는 되돌림 밴드다(기대(밴드)=$expectedRootYBand, " +
                "실측=$actualRootY, caret 기대=$expectedRootYCaret)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootYBand.toDouble())
    }

    @Test
    fun `G-R9 leg2 규칙9 는 추종 쓰기를 억제한다`() {
        val (editorViewModel, _, _) = setUpGR9Scenario()

        // 되돌림 처리 하나만 관측 — 셋업 중 쌓인 기록을 지운다(leg② 는 이 처리의 추종 기록만 본다).
        recorder.clear()
        editorViewModel.undo()
        composeTestRule.waitForIdle()

        val pendingSkips = recorder.skipped(ViewportWriter.CARET_FOLLOW)
            .count { it.reason == ViewportSkipReason.FOLLOW_REVEAL_PENDING }
        val followWrites = recorder.wrote(ViewportWriter.CARET_FOLLOW).size
        assertWithMessage(
            "G-R9 leg② — 되돌림 처리의 커서 추종은 규칙 ⑨ 로 건너뛰어야 한다(실측 기록=${recorder.records})"
        ).that(pendingSkips).isAtLeast(1)
        assertWithMessage(
            "G-R9 leg② — 되돌림 처리에 추종 쓰기가 없어야 한다(규칙 ⑨, 실측 쓰기 수=$followWrites)"
        ).that(followWrites).isEqualTo(0)
    }
}
