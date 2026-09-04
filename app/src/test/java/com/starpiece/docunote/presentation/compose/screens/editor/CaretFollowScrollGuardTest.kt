package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-252 커서 추종 스크롤 — 실 [EditorScreenHost] 조립 위(`PageNavigationGuardHarness
 * .hostEditor`) guard-first 가드(L1~L13, L8b). 추종 결선이 완료된 현재, 이 가드들은 GREEN 이며
 * 실패는 프로덕션 추종 동작의 회귀를 뜻한다.
 *
 * # 화면 엔진 재질의 (R11 규정)
 *
 * caret 밴드가 필요한 leg 는 [PageNavigationGuardHarness.hostEditor] 가 기동한 Koin scope 의 실
 * `LayoutEngine`(`editor-${PageNavigationGuardHarness.ITEM_ID}` scope 의 [EditorDependencies
 * .layoutEngine]) 에 [resolveCaretPosition] 을 재질의한다 — 검증 대상 함수(`bringBandIntoViewOffsetY`
 * / `computeBringIntoViewTransform`)를 호출해 기대값을 만들지 않는다(R8). 재질의 결과는 (a) caret
 * 이 실제로 페이지 첫 줄에 있는 leg(L1/L2/L7/L8/L8b 등)에 한해 page-local `rect.top == 0`(첫
 * 문단 첫 줄) 전제 단언을 먼저 통과해야 하고, (b) [expectFirstLine] 값과 무관하게 항상 lineHeight
 * 를 산출해 실패 메시지에 남긴다 — rect 자체가 fixture 전제와 어긋나면 오라클보다 이 전제가 먼저
 * 크게 실패한다.
 *
 * # 페이지 top 산식
 *
 * [PageNavigationGuardHarness] 의 모든 fixture 는 페이지 높이가 균일(900px, PermanentPage /
 * EphemeralPage 무관 — 자식은 부모 [PermanentPage.pageSettings] 를 그대로 승계한다)하므로,
 * 임의 페이지의 pageTop 은 `document.pages` 안 순번(0-based) × 900px 로 손계산한다 — 검증 대상
 * `pageTopContentPx` 를 호출하지 않는다(R8).
 *
 * # arming leg (L12 전반 / L13) 의 GREEN 근거
 *
 * 이 leg 들의 "전반" 단언은 **기존** 문서 전환 reset(`EditorCanvas.kt:464-466`, 이 이슈와 무관하게
 * 이미 존재하는 동작)만으로도 성립하는 자명 GREEN 이다 — 마운트 시점 arming(규칙 2)을 실제로
 * 제거한 대조군에서 `CaretFollowLatchGuardTest` D5 전반이 동일하게 GREEN 으로 측정됐으므로(그
 * 클래스 KDoc 참조), 이 leg 들 역시 규칙 2 에 대한 판별력을 증명하지 못한 안전망으로 취급한다 —
 * 마운트 arming 의 실 판별 검증은 실기기 확인으로 이관한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class CaretFollowScrollGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun px(emu: Long): Float = emu / PageNavigationGuardHarness.EMU_PER_PX.toFloat()

    private fun pageTopPx(document: Document, pageId: com.starpiece.docunote.domain.document.model.PageId): Float {
        val index = document.pages.indexOfFirst { it.id == pageId }
        assertWithMessage("전제 — pageId($pageId) 가 document.pages 안에 없다").that(index).isAtLeast(0)
        return index * PageNavigationGuardHarness.PAGE_HEIGHT_PX
    }

    /**
     * R11 공유 질의 봉인 — scoped 실 LayoutEngine 재질의. (a) `rect.top==0`(첫 문단 첫 줄) 전제는
     * caret 이 실제로 페이지 첫 줄에 있는 leg(L1/L2/L7/L8/L8b 등 — cursor 를 명시적으로 어느 page
     * 의 첫 문단으로 설정)에서만 유효하다. L6(성장 후 caret, 삽입된 60 개 빈 단락 중 마지막 것이
     * 페이지 경계와 무관하게 배치)·L9(화면 경계를 straddle 하는 임의 줄을 탭)처럼 caret 이 애초에
     * 페이지 첫 줄일 근거가 없는 leg 는 [expectFirstLine] = false 로 이 전제만 건너뛴다 — 오라클
     * (§2.2 산식)은 `rect.top`/`rect.bottom` 실측값만 쓰고 0 을 전제하지 않으므로 이 전제 생략이
     * 오라클 정합성을 해치지 않는다. (b) lineHeight 는 [expectFirstLine] 값과 무관하게 항상
     * 산출해 실패 메시지에 남긴다.
     */
    private fun resolveCaretPosition(editorViewModel: EditorViewModel, expectFirstLine: Boolean = true): CaretPosition {
        val scope = GlobalContext.get().getScopeOrNull("editor-${PageNavigationGuardHarness.ITEM_ID}")
            ?: error("전제 — editor scope(editor-${PageNavigationGuardHarness.ITEM_ID}) 를 찾지 못했다")
        val layoutEngine = scope.get<EditorDependencies>().layoutEngine
        val document = editorViewModel.document.value
        val cursor = editorViewModel.cursor.value
        val caret = layoutEngine.resolveCaretPosition(document, cursor.paragraphId, cursor.charOffset)
            ?: error("전제 — caret 해상 실패(cursor=$cursor)")
        val lineHeightEmu = caret.rect.bottom - caret.rect.top
        if (expectFirstLine) {
            assertWithMessage(
                "전제(R11 공유 질의 봉인 a) — caret rect.top 이 0(첫 문단 첫 줄) 이 아니다(실측 top=" +
                    "${caret.rect.top}, lineHeight=$lineHeightEmu EMU = ${px(lineHeightEmu)}px)"
            ).that(caret.rect.top).isEqualTo(0L)
        }
        return caret
    }

    private fun contentAnchorRootY(): Float = composeTestRule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero).y

    private fun panToBottom(viewportRect: androidx.compose.ui.geometry.Rect, cumulativeHeightPx: Float) {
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

    // ============================================================
    // L1 / L2 — edge 정렬 산식 (AC1)
    // ============================================================

    @Test
    fun `L1 AC1 top 정렬`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        panToBottom(viewportRect, cumulativeHeightPx)

        val maxOffsetY = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)
        val rootYAtBottom = contentAnchorRootY()
        assertWithMessage(
            "전제 — pan 최하단 도달 실패(기대 rootY=${viewportRect.top - maxOffsetY}, 실측=$rootYAtBottom)"
        ).that(rootYAtBottom.toDouble()).isWithin(1.0).of((viewportRect.top - maxOffsetY).toDouble())

        val page1 = document.pages[1] as PermanentPage
        val cursor = Cursor(paragraphId = page1.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        val lineHeightPx = px(caret.rect.bottom - caret.rect.top)

        // 손계산 — top 정렬 offsetY = pageTop(1)=900 + px(rect.top)=0 (scale=1, pivot 항 0).
        val expectedOffsetY = PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.top)
        val expectedRootY = viewportRect.top - expectedOffsetY

        // 대조(전부 절대 rootY) — ① 페이지 세로 중앙(JUMP-Y 재사용) ② caret 세로 중앙(기각된
        //   D3=A) ③ 미추종(pan 최하단 유지).
        val altPageCenterOffsetY = PageNavigationGuardHarness.PAGE_HEIGHT_PX +
            (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        val altPageCenterRootY = viewportRect.top - altPageCenterOffsetY
        val altCaretCenterOffsetY = PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.top) +
            lineHeightPx / 2f - viewportRect.height / 2f
        val altCaretCenterRootY = viewportRect.top - altCaretCenterOffsetY
        val altNoFollowRootY = rootYAtBottom

        // 판별력 봉인 — 대조 3값이 실제로 기대값과 갈려야 L1 이 D3=B(edge 정렬)를 대안 3종(①②③)과
        //   가른다. lineHeight 변화로 어느 대조값이 기대값에 근접해도 이 단언이 즉시 드러낸다.
        assertWithMessage(
            "L1 판별력 — 대조①페이지세로중앙($altPageCenterRootY)이 기대($expectedRootY)와 구분되지 않는다"
        ).that(altPageCenterRootY.toDouble()).isNotWithin(1.0).of(expectedRootY.toDouble())
        assertWithMessage(
            "L1 판별력 — 대조②caret세로중앙($altCaretCenterRootY)이 기대($expectedRootY)와 구분되지 않는다"
        ).that(altCaretCenterRootY.toDouble()).isNotWithin(1.0).of(expectedRootY.toDouble())
        assertWithMessage(
            "L1 판별력 — 대조③미추종($altNoFollowRootY)이 기대($expectedRootY)와 구분되지 않는다"
        ).that(altNoFollowRootY.toDouble()).isNotWithin(1.0).of(expectedRootY.toDouble())

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L1 top 정렬 — 기대 rootY=$expectedRootY, 실측=$actualRootY. 대조(①페이지세로중앙=" +
                "$altPageCenterRootY ②caret세로중앙=$altCaretCenterRootY ③미추종=$altNoFollowRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    @Test
    fun `L2 AC1 bottom 정렬`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val maxOffsetY = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)

        val page2 = document.pages[2] as PermanentPage
        val cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        val expectedOffsetY = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom) - viewportRect.height
        assertWithMessage(
            "전제(CLAMP-FREE) — 기대 offsetY($expectedOffsetY) 가 [0,$maxOffsetY] 밖이다"
        ).that(expectedOffsetY in 0f..maxOffsetY).isTrue()
        val expectedRootY = viewportRect.top - expectedOffsetY

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L2 bottom 정렬 — 기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // L3 / L4 — AC1-b 무동작
    // ============================================================

    @Test
    fun `L3 AC1-b 가시 no-op`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val rootYBefore = contentAnchorRootY()
        val page1 = document.pages[1] as PermanentPage
        val cursor = Cursor(paragraphId = page1.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        assertWithMessage("전제 — 밴드가 가시 안(page[1])에 있어야 한다")
            .that(PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom)).isAtMost(viewportRect.height)

        val rootYAfter = contentAnchorRootY()
        assertWithMessage(
            "L3 자명 GREEN — 가시 no-op 인데 rootY 가 바뀌었다(전=$rootYBefore, 후=$rootYAfter)"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of(rootYBefore.toDouble())
    }

    @Test
    fun `L4 AC1-b 미해상`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.measureViewportRect(composeTestRule)

        val rootYBefore = contentAnchorRootY()
        val badCursor = Cursor(paragraphId = ParagraphId.generate(), charOffset = 0)
        editorViewModel.setDocument(document, badCursor, Selection.collapsed(badCursor))
        composeTestRule.waitForIdle()

        val rootYAfter = contentAnchorRootY()
        assertWithMessage(
            "L4 자명 GREEN — 미해상 커서인데 rootY 가 바뀌었다(전=$rootYBefore, 후=$rootYAfter)"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of(rootYBefore.toDouble())
        assertWithMessage("caret 노드가 부재해야 한다").that(
            composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS).fetchSemanticsNodes()
        ).isEmpty()
    }

    // ============================================================
    // L5 — AC3-a/b
    // ============================================================

    @Test
    fun `L5 AC3-a와-b`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        panToBottom(viewportRect, cumulativeHeightPx)
        val maxOffsetY = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)

        // 소폭 pan 추가 — AC3-a(pan 은 추종을 유발하지 않는다). 최하단 pin 상태에서 위로의 pan
        //   은 이미 상한에 걸려 변위가 0(무판별)이라, 아래로 200px 되돌려 실제 변위가 생기는
        //   pan 으로 확인한다.
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        composeTestRule.onRoot().performTouchInput {
            swipe(start = Offset(touchX, viewportRect.top + 50f), end = Offset(touchX, viewportRect.top + 250f), durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        val expectedOffsetYAfterSmallPan = (maxOffsetY - 200f).coerceIn(0f, maxOffsetY)
        assertWithMessage(
            "전제 — pan 이 실제 변위를 만들지 못했다(무변위면 AC3-a 를 판별 못한다, maxOffsetY=" +
                "$maxOffsetY, 기대=$expectedOffsetYAfterSmallPan)"
        ).that(expectedOffsetYAfterSmallPan).isLessThan(maxOffsetY)
        val expectedRootYAfterSmallPan = viewportRect.top - expectedOffsetYAfterSmallPan
        val rootYAfterSmallPan = contentAnchorRootY()
        assertWithMessage(
            "AC3-a 자명 GREEN — 소폭 pan 뒤 rootY 가 pan 결과와 다르다(기대=$expectedRootYAfterSmallPan, " +
                "실측=$rootYAfterSmallPan)"
        ).that(rootYAfterSmallPan.toDouble()).isWithin(1.0).of(expectedRootYAfterSmallPan.toDouble())

        // 후반 — Right 1 문자 이동(초기 커서, page0 첫 문단 offset0 에서 시작 — setDocument 미호출).
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(
                target = CursorTarget.Direction(direction = MoveDirection.Right, granularity = MoveGranularity.Character)
            )
        )
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        val expectedOffsetY = px(caret.rect.top)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L5 후반 — Right 이동 뒤 top 정렬 추종이 발화하지 않았다(기대 rootY=$expectedRootY, 실측=" +
                "$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // L6 / L7 — AC2 성장·축소
    // ============================================================

    @Test
    fun `L6 AC2 성장`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(2)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page0Paragraph = (document.pages[0] as PermanentPage).flow.paragraphs.first()
        val endCursor = Cursor(paragraphId = page0Paragraph.id, charOffset = page0Paragraph.textLength())
        editorViewModel.setDocument(document, endCursor, Selection.collapsed(endCursor))
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.InsertText(text = "\n".repeat(60)))
        composeTestRule.waitForIdle()

        val grownDocument = editorViewModel.document.value
        assertWithMessage(
            "전제(R13) — 성장 후 pages.size(${grownDocument.pages.size}) >= 3 이고 pages[1] 이 " +
                "EphemeralPage 여야 한다"
        ).that(grownDocument.pages.size >= 3 && grownDocument.pages[1] is EphemeralPage).isTrue()

        // 삽입된 마지막 빈 단락은 페이지 경계와 무관한 임의 줄에 착지한다 — 첫 줄(rect.top==0) 전제
        // 불성립(R11 KDoc). 오라클은 rect.top/bottom 실측값만 쓴다.
        val caret = resolveCaretPosition(editorViewModel, expectFirstLine = false)
        val pageTop = pageTopPx(grownDocument, caret.pageId)
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height
        val lineHeightEmu = caret.rect.bottom - caret.rect.top
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 0 이하다(밴드가 가시 하단 밖에 있어야" +
                " L6 이 미추종과 갈린다. rect.top=${caret.rect.top}, rect.bottom=${caret.rect.bottom}, " +
                "lineHeight=$lineHeightEmu EMU = ${px(lineHeightEmu)}px)"
        ).that(expectedOffsetY).isGreaterThan(0f)
        val expectedRootY = viewportRect.top - expectedOffsetY

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L6 AC2 성장 — 기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    @Test
    fun `L7 AC2-b 축소`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(2)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page0Paragraph = (document.pages[0] as PermanentPage).flow.paragraphs.first()
        val endCursor = Cursor(paragraphId = page0Paragraph.id, charOffset = page0Paragraph.textLength())
        editorViewModel.setDocument(document, endCursor, Selection.collapsed(endCursor))
        composeTestRule.waitForIdle()
        editorViewModel.dispatch(EditorCommand.InsertText(text = "\n".repeat(60)))
        composeTestRule.waitForIdle()
        val grownDocument = editorViewModel.document.value
        assertWithMessage("전제(R13, L6 재현) — 성장 실패")
            .that(grownDocument.pages.size >= 3 && grownDocument.pages[1] is EphemeralPage).isTrue()

        // 판별력 확보 — 축소 전 pan 으로 offsetY 를 0 이 아닌 값으로 옮겨 둔다. pan 은 gesture
        //   경로(onViewportTransform)라 DP8 write-removal mutant 의 영향을 받지 않으므로, 아래
        //   최종 단언(expectedOffsetY=0)이 "애초에 0 이라 안 움직였다"와 "추종이 실제로 0 으로
        //   되돌렸다"를 구분하게 한다(pan 없이는 두 경우가 동일 rootY 로 우연히 합치해 무판별).
        panToBottom(viewportRect, grownDocument.pages.size * PageNavigationGuardHarness.PAGE_HEIGHT_PX)

        repeat(60) {
            editorViewModel.dispatch(EditorCommand.DeleteBackward)
        }
        composeTestRule.waitForIdle()

        val shrunkDocument = editorViewModel.document.value
        val caret = resolveCaretPosition(editorViewModel)
        assertWithMessage("전제 — 축소 후 caret page 가 page0 이어야 한다(실측=${caret.pageId})")
            .that(caret.pageId).isEqualTo(shrunkDocument.pages[0].id)

        // expectedOffsetY 는 위 R11 공유 질의 봉인(rect.top==0)과 page0 소유 전제(caret.pageId ==
        //   shrunkDocument.pages[0].id)로 이미 0 이 강제된 상수다 — 별도 단언은 판별력이 0 이라
        //   두지 않는다. 판별력은 위 panToBottom 판별력 확보 주석대로 아래 최종 rootY 단언이 담당한다.
        val expectedOffsetY = px(caret.rect.top)
        val expectedRootY = viewportRect.top - expectedOffsetY

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L7 AC2-b 축소 — 기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // L8 / L8b — AC2-c 삽입·삭제
    // ============================================================

    @Test
    fun `L8 AC2-c 삽입`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        editorViewModel.dispatch(EditorCommand.InsertNewPageAfter(anchorPageId = document.pages.last().id))
        composeTestRule.waitForIdle()

        val grownDocument = editorViewModel.document.value
        assertWithMessage("전제 — 페이지 삽입 실패(pages=${grownDocument.pages.size})")
            .that(grownDocument.pages.size).isEqualTo(4)

        val caret = resolveCaretPosition(editorViewModel)
        val pageTop = pageTopPx(grownDocument, caret.pageId)
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height
        val maxOffsetY = 4 * PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height
        assertWithMessage(
            "전제(CLAMP-FREE) — 기대 offsetY($expectedOffsetY) 가 [0,$maxOffsetY] 밖이다"
        ).that(expectedOffsetY in 0f..maxOffsetY).isTrue()
        val expectedRootY = viewportRect.top - expectedOffsetY

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L8 AC2-c 삽입 — 기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    @Test
    fun `L8b AC2-c 삭제`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(4)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 4 * PageNavigationGuardHarness.PAGE_HEIGHT_PX

        val page0 = document.pages[0] as PermanentPage
        val cursor = Cursor(paragraphId = page0.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        panToBottom(viewportRect, cumulativeHeightPx)
        val maxOffsetYBefore = (cumulativeHeightPx - viewportRect.height).coerceAtLeast(0f)
        val rootYAtBottom = contentAnchorRootY()
        assertWithMessage("전제 — pan 최하단 도달 실패(실측=$rootYAtBottom)")
            .that(rootYAtBottom.toDouble()).isWithin(1.0).of((viewportRect.top - maxOffsetYBefore).toDouble())

        editorViewModel.dispatch(EditorCommand.DeletePage)
        composeTestRule.waitForIdle()

        val shrunkDocument = editorViewModel.document.value
        assertWithMessage("전제 — 삭제 후 pages.size 가 3 이 아니다(${shrunkDocument.pages.size})")
            .that(shrunkDocument.pages.size).isEqualTo(3)
        val succeededCursor = editorViewModel.cursor.value
        val ownerPageId = shrunkDocument.findOwningPermanentPage(succeededCursor.paragraphId)?.first?.id
        assertWithMessage("전제 — 승계 커서의 소유 page 가 pages[0] 이 아니다(실측=$ownerPageId)")
            .that(ownerPageId).isEqualTo(shrunkDocument.pages[0].id)

        // expectedOffsetY 는 위 pageTop==0(승계 커서 소유 전제) 과 caret.rect.top 을 그대로 더한
        //   값이라, 별도 0 단언은 판별력이 없다 — 아래 최종 rootY 단언(대조=재-clamp 만)이 판별력을
        //   담당한다.
        val caret = resolveCaretPosition(editorViewModel)
        val pageTop = pageTopPx(shrunkDocument, caret.pageId)
        val expectedOffsetY = pageTop + px(caret.rect.top)
        val expectedRootY = viewportRect.top - expectedOffsetY

        val maxOffsetYAfter = (3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height).coerceAtLeast(0f)
        val reclampOnlyOffsetY = minOf(maxOffsetYBefore, maxOffsetYAfter)
        val reclampOnlyRootY = viewportRect.top - reclampOnlyOffsetY

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L8b AC2-c 삭제 — 기대(추종) rootY=$expectedRootY, 대조(재-clamp 만)=$reclampOnlyRootY, " +
                "실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // L9 — D1=B′ 포인터 배치 제외
    // ============================================================

    @Test
    fun `L9 D1=B′ 포인터 제외`() {
        val document = PageNavigationGuardHarness.buildOverflowingDocument()
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)

        val loadedDocument = editorViewModel.document.value
        val page0 = loadedDocument.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocument 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()

        val cursorBeforeTap = editorViewModel.cursor.value
        val rootYBeforeTap = contentAnchorRootY()

        // 화면 하단 경계 straddle line 탭 — content_y = viewportH − 2(가시 최하단 근접).
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val tapRootY = viewportRect.top + viewportRect.height - 2f
        composeTestRule.onRoot().performTouchInput { click(Offset(touchX, tapRootY)) }
        composeTestRule.waitForIdle()

        val cursorAfterTap = editorViewModel.cursor.value
        assertWithMessage("전제 — 탭이 커서를 이동시키지 못했다(NoOp)")
            .that(cursorAfterTap).isNotEqualTo(cursorBeforeTap)

        val rootYAfterTap = contentAnchorRootY()
        assertWithMessage(
            "L9 탭 반(자명 GREEN) — D1=B′(포인터 배치 제외) 인데 탭이 추종을 발화했다(rootY 전=" +
                "$rootYBeforeTap, 후=$rootYAfterTap)"
        ).that(rootYAfterTap.toDouble()).isWithin(1.0).of(rootYBeforeTap.toDouble())

        // 대조 — 동일 커서를 setDocument 로 주입(포인터 경유 아님). 재-pan 으로 top-pinned 재리셋.
        composeTestRule.onRoot().performTouchInput {
            swipe(start = Offset(touchX, viewportRect.top + 20f), end = Offset(touchX, viewportRect.top + 2000f), durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — top-pinned 재리셋 실패(rootY=${contentAnchorRootY()})")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(viewportRect.top.toDouble())

        // caretFollowKey 를 cursorAfterTap 값에서 떼어놓는다 — StateFlow 는 구조적으로 동등한
        //   값 재대입을 conflate 하므로(재방출 0), 아래 최종 setDocument(cursorAfterTap) 가
        //   "새 키" 로 관측되려면 그 직전 값이 cursorAfterTap 과 달라야 한다(regla 재시작 조건).
        //   cursorBeforeTap(page0 첫 문단 line0)은 top-pinned 상태에서 가시 no-op(규칙 6)이라
        //   rootY 를 흔들지 않는다.
        editorViewModel.setDocument(editorViewModel.document.value, cursorBeforeTap, Selection.collapsed(cursorBeforeTap))
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 중간 재설정(cursorBeforeTap)이 top-pinned 을 흔들었다(rootY=${contentAnchorRootY()})")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(viewportRect.top.toDouble())

        editorViewModel.setDocument(editorViewModel.document.value, cursorAfterTap, Selection.collapsed(cursorAfterTap))
        composeTestRule.waitForIdle()

        // 탭이 화면 경계를 straddle 하는 임의 줄을 겨눴다 — 첫 줄(rect.top==0) 전제 불성립(R11 KDoc).
        val caret = resolveCaretPosition(editorViewModel, expectFirstLine = false)
        val pageTop = pageTopPx(editorViewModel.document.value, caret.pageId)
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height
        val lineHeightEmu = caret.rect.bottom - caret.rect.top
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 0 이하다(밴드가 실제로 가시 하단 밖에" +
                " 있어야 L9 대조 반이 미추종과 갈린다. rect.top=${caret.rect.top}, rect.bottom=" +
                "${caret.rect.bottom}, lineHeight=$lineHeightEmu EMU = ${px(lineHeightEmu)}px)"
        ).that(expectedOffsetY).isGreaterThan(0f)
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L9 대조 반 — setDocument 경유 동일 커서는 추종해야 한다(기대 rootY=$expectedRootY, 실측=" +
                "$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // L10 / L11 — 구조 증거·전제 봉인
    // ============================================================

    @Test
    fun `L10 AC3-d`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.measureViewportRect(composeTestRule)

        val page1 = document.pages[1] as PermanentPage
        val cursor = Cursor(paragraphId = page1.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))

        val documentVersionRightAfter = editorViewModel.documentVersion.value
        val canUndoRightAfter = editorViewModel.canUndo.value
        composeTestRule.waitForIdle()

        val documentVersionAfterIdle = editorViewModel.documentVersion.value
        val canUndoAfterIdle = editorViewModel.canUndo.value
        assertWithMessage("L10 자명 GREEN — waitForIdle(추종 반영) 전후로 documentVersion 이 달라졌다")
            .that(documentVersionAfterIdle).isEqualTo(documentVersionRightAfter)
        assertWithMessage("L10 자명 GREEN — waitForIdle(추종 반영) 전후로 canUndo 가 달라졌다")
            .that(canUndoAfterIdle).isEqualTo(canUndoRightAfter)
    }

    @Test
    fun `L11 C16 등식`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val scope = GlobalContext.get().getScopeOrNull("editor-${PageNavigationGuardHarness.ITEM_ID}")
            ?: error("전제 — editor scope 를 찾지 못했다")
        val positionCalculator = scope.get<EditorDependencies>().positionCalculator
        val expectedDpi = DpiConstants.densityToDpi(composeTestRule.density.density)
        assertWithMessage("L11 자명 GREEN(전제 봉인) — dpi 단일 권위(C16) 가 어긋난다")
            .that(positionCalculator.getDPI()).isEqualTo(expectedDpi)
    }

    // ============================================================
    // L12 / L13 — AC3-e arming
    // ============================================================

    @Test
    fun `L12 AC3-e arming`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        panToBottom(viewportRect, cumulativeHeightPx)

        val otherDocument = PageNavigationGuardHarness.buildStaticDocument(3)
        val otherPage2 = otherDocument.pages[2] as PermanentPage
        val otherCursor = Cursor(paragraphId = otherPage2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(otherDocument, otherCursor, Selection.collapsed(otherCursor))
        composeTestRule.waitForIdle()

        val rootYAfterSwap = contentAnchorRootY()
        assertWithMessage(
            "L12 전반 — 문서 전환 직후 rootY 가 초기 배치(top=${viewportRect.top}) 가 아니다(실측=" +
                "$rootYAfterSwap) — 규칙 2(arming) 회귀 시 top−(584+h) 로 따라간다. 기존 문서 전환" +
                " reset(EditorCanvas.kt:464-466, 이 이슈와 무관하게 이미 존재하는 동작) 만으로도" +
                " 자연 성립하는 자명 GREEN 이다(클래스 KDoc \"arming leg\" 절 참조)."
        ).that(rootYAfterSwap.toDouble()).isWithin(1.0).of(viewportRect.top.toDouble())

        editorViewModel.dispatch(
            EditorCommand.MoveCursor(
                target = CursorTarget.Direction(direction = MoveDirection.Right, granularity = MoveGranularity.Character)
            )
        )
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        val expectedOffsetY = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom) - viewportRect.height
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L12 후반 — 같은 문서 안 커서 변화(Right)에 추종이 발화하지 않았다(기대 rootY=" +
                "$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    @Test
    fun `L13 R9 null 비소진`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        panToBottom(viewportRect, cumulativeHeightPx)

        val otherDocument = PageNavigationGuardHarness.buildStaticDocument(3)
        val unresolvedCursor = Cursor(paragraphId = ParagraphId.generate(), charOffset = 0)
        editorViewModel.setDocument(otherDocument, unresolvedCursor, Selection.collapsed(unresolvedCursor))
        composeTestRule.waitForIdle()

        val rootYAfterNullFirst = contentAnchorRootY()
        assertWithMessage(
            "L13 1프레임 — null 첫 관측 뒤 rootY 가 초기 배치가 아니다(실측=$rootYAfterNullFirst)"
        ).that(rootYAfterNullFirst.toDouble()).isWithin(1.0).of(viewportRect.top.toDouble())

        val page2 = otherDocument.pages[2] as PermanentPage
        val realCursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(otherDocument, realCursor, Selection.collapsed(realCursor))
        composeTestRule.waitForIdle()

        val rootYAfterRealCursor = contentAnchorRootY()
        assertWithMessage(
            "L13 2프레임 — null 비소진(R9) 이 깨졌다면 이 프레임이 추종했을 것이다(rootY 기대=" +
                "${viewportRect.top}, 실측=$rootYAfterRealCursor)"
        ).that(rootYAfterRealCursor.toDouble()).isWithin(1.0).of(viewportRect.top.toDouble())
    }
}
