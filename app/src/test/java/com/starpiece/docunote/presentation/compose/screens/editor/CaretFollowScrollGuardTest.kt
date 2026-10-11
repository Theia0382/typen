package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.ViewCompat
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
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.editor.isMoveCursorCoordinateUnresolvable
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * DOCUNOTE-252 커서 추종 스크롤 — 실 [EditorScreenHost] 조립 위(`PageNavigationGuardHarness
 * .hostEditor`) guard-first 가드(L1~L18, L8b, G36·G42·G44). 추종 결선이 완료된 현재, 이 가드들은 GREEN 이며
 * 실패는 프로덕션 추종 동작의 회귀를 뜻한다.
 *
 * # 화면 엔진 재질의 (R11 규정)
 *
 * caret 밴드가 필요한 leg 는 [PageNavigationGuardHarness.hostEditor] 가 기동한 Koin scope 의 실
 * `LayoutEngine`(`editor-${PageNavigationGuardHarness.ITEM_ID}` scope 의 [EditorDependencies
 * .layoutEngine]) 에 [resolveCaretPosition] 을 재질의한다 — 검증 대상 함수(`bringRectIntoViewOffset`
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
 * `pageOriginContentPx` 를 호출하지 않는다(오라클 재유도 회피).
 *
 * # 진입 배치 · pan 경계 (scale 1)
 *
 * 진입 배치는 첫 page 세로 중앙 — offsetY = [entryOffsetY] = `(900 − viewportH)/2` — 이고, 세로
 * pan 경계는 `[−viewportH/2, cumulative − viewportH/2]`(화면 세로 중앙이 문서 안)다. 추종 정렬값
 * (`bandTop − p` / `bandBottom + p − viewportH`)은 문서 안 밴드면 이 경계 안이라, 문서 첫 줄도
 * 여백 p 를 남긴 채 정렬된다(경계에 흡수되지 않는다).
 *
 * # arming leg (L12 전반 / L13) 의 판별력
 *
 * 규칙 2(arming) 를 실제로 제거한 대조군에서 이 두 leg("전반" 단언 — L12 전반·L13 2프레임째)는
 * **RED** 로 측정됐다([DOCUNOTE-252 Stage 5 §4](https://starpiecenet.atlassian.net/browse/DOCUNOTE-252))
 * — 두 leg 이 문서 전환 축의 arming 판별자다. 문서 전환 reset(`EditorCanvas.kt` 의
 * `LaunchedEffect(document.id) { userHasTransformed = false }`)은 래치를 되돌릴 뿐 그 프레임의
 * write 자체를 막지 못하므로, 이 판별력은 그 reset 과 독립이다. 판별력이 없는 것은
 * `CaretFollowLatchGuardTest` D5 전반뿐이다 — 규칙 5(측정 게이트)가 먼저 걸려 규칙 2 유무와
 * 무관해진다(그 클래스 KDoc 참조). 마운트·복구·재생성 축의 arming 검증만 실기기 확인으로 이관한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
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
    /**
     * [PageNavigationGuardHarness.hostEditor] 가 기동한 editor scope 의 실 [LayoutEngine] —
     * [resolveCaretPosition] 과 G42 의 핸들 좌표 유도가 같은 인스턴스를 재질의한다.
     */
    private fun scopedLayoutEngine(): LayoutEngine {
        val scope = GlobalContext.get().getScopeOrNull("editor-${PageNavigationGuardHarness.ITEM_ID}")
            ?: error("전제 — editor scope(editor-${PageNavigationGuardHarness.ITEM_ID}) 를 찾지 못했다")
        return scope.get<EditorDependencies>().layoutEngine
    }

    private fun resolveCaretPosition(editorViewModel: EditorViewModel, expectFirstLine: Boolean = true): CaretPosition {
        val layoutEngine = scopedLayoutEngine()
        val document = editorViewModel.document.value
        val cursor = editorViewModel.cursor.value
        val caret = layoutEngine.resolveCaretPosition(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
            ?: error("전제 — caret 해상 실패(cursor=$cursor)")
        val lineHeightEmu = caret.rect.bottom - caret.rect.top
        // expectFirstLine 값과 무관하게 항상 성립해야 하는 전제(followup ③′) — false 경로에서도
        //   이 KDoc 의 (b) 주장("lineHeight 는 항상 실패 메시지에 남긴다")이 검사 없이 참으로
        //   방치되지 않도록, rect 자체가 퇴화(top==bottom)된 경우를 여기서 크게 실패시킨다.
        assertWithMessage("전제 — lineHeight ≤ 0 (rect=${caret.rect})").that(lineHeightEmu).isGreaterThan(0L)
        if (expectFirstLine) {
            assertWithMessage(
                "전제(R11 공유 질의 봉인 a) — caret rect.top 이 0(첫 문단 첫 줄) 이 아니다(실측 top=" +
                    "${caret.rect.top}, lineHeight=$lineHeightEmu EMU = ${px(lineHeightEmu)}px)"
            ).that(caret.rect.top).isEqualTo(0L)
        }
        return caret
    }

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 좌상단의 화면(root) 상 Y 좌표 — 페이지 seam·캐럿
     * 추종 여부를 실측하는 가드 공용 지점. [PageNavigationGuardHarness.contentAnchorRootY] 로
     * 위임한다(상세 근거는 하네스 KDoc 참조).
     */
    private fun contentAnchorRootY(): Float =
        PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 좌상단의 화면(root) 상 X 좌표 — 페이지 사각형
     * 밖 tap 이 세션 종료 tap(editor Spec §18.8)이 된 뒤 페이지 안 tap 좌표 앵커에 쓴다.
     * [PageNavigationGuardHarness.contentAnchorRootX] 로 위임한다.
     */
    private fun contentAnchorRootX(): Float =
        PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 의 화면(root) 상 실제 폭 — L15 의 배율 불변 판별자.
     * [PageNavigationGuardHarness.contentAnchorWidth] 로 위임한다 (상세 근거는 하네스 KDoc 참조).
     */
    private fun contentAnchorWidth(): Float =
        PageNavigationGuardHarness.contentAnchorWidth(composeTestRule)

    /**
     * 진입 배치의 offsetY — 첫 page 세로 중앙(scale 1): `(PAGE_HEIGHT_PX − viewportH)/2`. 세로 pan
     * 경계 `[−viewportH/2, …]` 안이라 clamp 가 개입하지 않는다.
     */
    private fun entryOffsetY(viewportRect: androidx.compose.ui.geometry.Rect): Float =
        (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f

    /** [panToBottom] 이 닿는 offsetY — 세로 pan 상한 `cumulative − viewportH/2`(문서 끝이 화면 세로 중앙). */
    private fun maxOffsetYOf(viewportRect: androidx.compose.ui.geometry.Rect, cumulativeHeightPx: Float): Float =
        cumulativeHeightPx - viewportRect.height / 2f

    /** 세로 pan 하한 `−viewportH/2`(문서 위 끝이 화면 세로 중앙). */
    private fun minOffsetYOf(viewportRect: androidx.compose.ui.geometry.Rect): Float = -viewportRect.height / 2f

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

        val maxOffsetY = maxOffsetYOf(viewportRect, cumulativeHeightPx)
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

        // 손계산 — top 정렬 offsetY = bandTop − p + Py(1−s)/s, s=1 이라 pivot 항 0. bandTop =
        //   pageTop(1)=900 + px(rect.top)=0. p = f×viewportH(여백 밴드, f=0.04 손계산 리터럴).
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.top) - pR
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
        val minOffsetY = minOffsetYOf(viewportRect)
        val maxOffsetY = maxOffsetYOf(viewportRect, cumulativeHeightPx)

        val page2 = document.pages[2] as PermanentPage
        val cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        // 손계산 — bottom 정렬 offsetY = bandBottom + p − viewportH/s + Py(1−s)/s, s=1 이라
        //   pivot 항 0. p = f×viewportH(여백 밴드, f=0.04 손계산 리터럴).
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom) - viewportRect.height + pR
        assertWithMessage(
            "전제(CLAMP-FREE) — 기대 offsetY($expectedOffsetY) 가 [$minOffsetY,$maxOffsetY] 밖이다"
        ).that(expectedOffsetY in minOffsetY..maxOffsetY).isTrue()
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
    fun `L3 AC1-b 여백 밴드 안 no-op`() {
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
        // 술어가 "가시" 가 아니라 "여백 밴드 안" 이라, 이 전제도 진입 배치의 여백 밴드
        //   [entryOffsetY + p_R, entryOffsetY + viewportH − p_R](content px) 두 항으로 재유도한다.
        val pR = 0.04f * viewportRect.height
        val insetTop = entryOffsetY(viewportRect) + pR
        val insetBottom = entryOffsetY(viewportRect) + viewportRect.height - pR
        assertWithMessage("전제 — 밴드 top(page[1]=${PageNavigationGuardHarness.PAGE_HEIGHT_PX}) 이 여백 밴드 top($insetTop) 이상이어야 한다")
            .that(PageNavigationGuardHarness.PAGE_HEIGHT_PX).isAtLeast(insetTop)
        assertWithMessage("전제 — 밴드가 여백 밴드 안(page[1])에 있어야 한다(여백 밴드 bottom=$insetBottom)")
            .that(PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom)).isAtMost(insetBottom)

        val rootYAfter = contentAnchorRootY()
        assertWithMessage(
            "L3 자명 GREEN — 여백 밴드 안 no-op 인데 rootY 가 바뀌었다(전=$rootYBefore, 후=$rootYAfter)"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of(rootYBefore.toDouble())
    }

    @Test
    fun `L4 AC1-b 미해상`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.measureViewportRect(composeTestRule)

        // IME 세션 프렐류드(editor Spec §18.8) — 프렐류드 없이는 caret 이 애초에 (세션
        //   비활성 때문에) 부재해, 아래 "caret 노드가 부재해야 한다" 단언이 미해상 커서와
        //   무관하게 항상 참인 vacuous 단언이 된다. 활성화 뒤 setDocument 가 badCursor 로 다시
        //   덮어쓰므로 프렐류드의 커서 이동은 이후 오라클에 영향이 없다.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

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
        val maxOffsetY = maxOffsetYOf(viewportRect, cumulativeHeightPx)

        // 소폭 pan 추가 — AC3-a(pan 은 추종을 유발하지 않는다). 최하단 pin 상태에서 위로의 pan
        //   은 이미 상한에 걸려 변위가 0(무판별)이라, 아래로 200px 되돌려 실제 변위가 생기는
        //   pan 으로 확인한다.
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        composeTestRule.onRoot().performTouchInput {
            swipe(start = Offset(touchX, viewportRect.top + 50f), end = Offset(touchX, viewportRect.top + 250f), durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        val expectedOffsetYAfterSmallPan = (maxOffsetY - 200f).coerceIn(minOffsetYOf(viewportRect), maxOffsetY)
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
        // 문서 첫 줄 top 정렬 — offsetY = px(rect.top) − p_R. 세로 pan 하한(−viewportH/2)이 이 값보다
        //   훨씬 낮아 여백 p_R 이 문서 위 끝 위에 그대로 남는다(경계 흡수 없음).
        val pR = 0.04f * viewportRect.height
        assertWithMessage("전제 — p_R($pR) 가 0 초과여야 한다(여백이 남는 정렬)").that(pR).isGreaterThan(0f)
        val expectedOffsetY = px(caret.rect.top) - pR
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
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        val lineHeightEmu = caret.rect.bottom - caret.rect.top
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 진입 offsetY(${entryOffsetY(viewportRect)}) 이하다" +
                "(밴드가 가시 하단 밖에 있어야 L6 이 미추종과 갈린다. rect.top=${caret.rect.top}, rect.bottom=" +
                "${caret.rect.bottom}, lineHeight=$lineHeightEmu EMU = ${px(lineHeightEmu)}px)"
        ).that(expectedOffsetY).isGreaterThan(entryOffsetY(viewportRect) + 1f)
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

        // 판별력 확보 — 축소 전 pan 으로 offsetY 를 최하단으로 옮겨 둔다. pan 은 gesture
        //   경로(onViewportTransform)라 write-removal mutant 의 영향을 받지 않으므로, 아래
        //   최종 단언이 "애초에 그 자리라 안 움직였다"와 "추종이 실제로 첫 줄로 되돌렸다"를
        //   구분하게 한다.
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
        //   shrunkDocument.pages[0].id)로 −p_R 로 강제된 상수다 — 별도 단언은 판별력이 0 이라
        //   두지 않는다. 판별력은 위 panToBottom 판별력 확보 주석대로 아래 최종 rootY 단언이 담당한다.
        // 문서 첫 줄 top 정렬 — offsetY = px(rect.top) − p_R. 세로 pan 하한(−viewportH/2)이 이 값보다
        //   훨씬 낮아 여백 p_R 이 문서 위 끝 위에 그대로 남는다(경계 흡수 없음).
        val pR = 0.04f * viewportRect.height
        assertWithMessage("전제 — p_R($pR) 가 0 초과여야 한다(여백이 남는 정렬)").that(pR).isGreaterThan(0f)
        val expectedOffsetY = px(caret.rect.top) - pR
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
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        val minOffsetY = minOffsetYOf(viewportRect)
        val maxOffsetY = maxOffsetYOf(viewportRect, 4 * PageNavigationGuardHarness.PAGE_HEIGHT_PX)
        assertWithMessage(
            "전제(CLAMP-FREE) — 기대 offsetY($expectedOffsetY) 가 [$minOffsetY,$maxOffsetY] 밖이다"
        ).that(expectedOffsetY in minOffsetY..maxOffsetY).isTrue()
        val expectedRootY = viewportRect.top - expectedOffsetY

        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L8 AC2-c 삽입 — 기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    /**
     * 화면 유지 요청 없는 페이지 삭제(앵커 provider 미등록 경로 — 측정 전 등)는 커서 좌표 변화로
     * 추종한다. 편집 화면의 삭제는 provider 가 있으면 언제나 화면 유지 요청을 실어 추종을 건너뛰므로
     * (그 갈래의 가드는 `ViewportHoldGuardTest`), 이 leg 는 [EditorViewModel.dispatch] 로 요청 없이
     * 지워 추종 계약 자체를 본다.
     */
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
        val maxOffsetYBefore = maxOffsetYOf(viewportRect, cumulativeHeightPx)
        val rootYAtBottom = contentAnchorRootY()
        assertWithMessage("전제 — pan 최하단 도달 실패(실측=$rootYAtBottom)")
            .that(rootYAtBottom.toDouble()).isWithin(1.0).of((viewportRect.top - maxOffsetYBefore).toDouble())

        editorViewModel.dispatch(EditorCommand.DeletePage(page0.id))
        composeTestRule.waitForIdle()

        val shrunkDocument = editorViewModel.document.value
        assertWithMessage("전제 — 삭제 후 pages.size 가 3 이 아니다(${shrunkDocument.pages.size})")
            .that(shrunkDocument.pages.size).isEqualTo(3)
        val succeededCursor = editorViewModel.cursor.value
        val ownerPageId = shrunkDocument.findOwningPermanentPage(succeededCursor.paragraphId)?.first?.id
        assertWithMessage("전제 — 승계 커서의 소유 page 가 pages[0] 이 아니다(실측=$ownerPageId)")
            .that(ownerPageId).isEqualTo(shrunkDocument.pages[0].id)

        // expectedOffsetY 는 위 pageTop==0(승계 커서 소유 전제) 과 caret.rect.top 에서 p_R 을 뺀
        //   값이라, 별도 단언은 판별력이 없다 — 아래 최종 rootY 단언(대조=재-clamp 만)이 판별력을
        //   담당한다.
        // 문서 첫 줄 top 정렬 — offsetY = pageTop + px(rect.top) − p_R. 세로 pan 하한(−viewportH/2)이
        //   이 값보다 훨씬 낮아 여백 p_R 이 문서 위 끝 위에 그대로 남는다(경계 흡수 없음).
        val caret = resolveCaretPosition(editorViewModel)
        val pageTop = pageTopPx(shrunkDocument, caret.pageId)
        val pR = 0.04f * viewportRect.height
        assertWithMessage("전제 — p_R($pR) 가 0 초과여야 한다(여백이 남는 정렬)").that(pR).isGreaterThan(0f)
        val expectedOffsetY = pageTop + px(caret.rect.top) - pR
        val expectedRootY = viewportRect.top - expectedOffsetY

        val maxOffsetYAfter = maxOffsetYOf(viewportRect, 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX)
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
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val loadedDocument = editorViewModel.document.value
        val page0 = loadedDocument.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocument 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()

        val cursorBeforeTap = editorViewModel.cursor.value
        val rootYBeforeTap = contentAnchorRootY()

        // 화면 하단 경계 straddle line 탭 — content_y = viewportH − 2(가시 최하단 근접).
        // 좌우 회색은 세션 종료 tap 이므로(editor Spec §18.8) 실측 페이지 사각형 좌변(contentAnchorRootX)을
        //   기준으로 앵커한다.
        val touchX = contentAnchorRootX() + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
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

        // 대조 — 동일 커서를 setDocument 로 주입(포인터 경유 아님). 재-pan 으로 세로 pan 하한
        //   (offsetY = −viewportH/2, 문서 위 끝이 화면 세로 중앙)에 재리셋.
        composeTestRule.onRoot().performTouchInput {
            swipe(start = Offset(touchX, viewportRect.top + 20f), end = Offset(touchX, viewportRect.top + 2000f), durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        val rootYAtTop = viewportRect.top - minOffsetYOf(viewportRect)
        assertWithMessage("전제 — pan 하한 재리셋 실패(기대 rootY=$rootYAtTop, 실측=${contentAnchorRootY()})")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(rootYAtTop.toDouble())

        // caretFollowKey 를 cursorAfterTap 값에서 떼어놓는다 — StateFlow 는 구조적으로 동등한
        //   값 재대입을 conflate 하므로(재방출 0), 아래 최종 setDocument(cursorAfterTap) 가
        //   "새 키" 로 관측되려면 그 직전 값이 cursorAfterTap 과 달라야 한다(regla 재시작 조건).
        //   cursorBeforeTap(page0 첫 문단 line0)은 pan 하한 상태에서 여백 밴드 안이라 no-op 이고
        //   rootY 를 흔들지 않는다 — 가시 content 세로 구간이 [−viewportH/2, viewportH/2] 라 밴드
        //   [0, h] 가 여백 밴드 [−viewportH/2 + pR, viewportH/2 − pR] 안이다.
        editorViewModel.setDocument(editorViewModel.document.value, cursorBeforeTap, Selection.collapsed(cursorBeforeTap))
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 중간 재설정(cursorBeforeTap)이 pan 하한 위치를 흔들었다(rootY=${contentAnchorRootY()})")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(rootYAtTop.toDouble())

        editorViewModel.setDocument(editorViewModel.document.value, cursorAfterTap, Selection.collapsed(cursorAfterTap))
        composeTestRule.waitForIdle()

        // 탭이 화면 경계를 straddle 하는 임의 줄을 겨눴다 — 첫 줄(rect.top==0) 전제 불성립(R11 KDoc).
        val caret = resolveCaretPosition(editorViewModel, expectFirstLine = false)
        val pageTop = pageTopPx(editorViewModel.document.value, caret.pageId)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        val lineHeightEmu = caret.rect.bottom - caret.rect.top
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 pan 하한(${minOffsetYOf(viewportRect)}) 이하다" +
                "(밴드가 실제로 가시 하단 밖에 있어야 L9 대조 반이 미추종과 갈린다. rect.top=${caret.rect.top}, " +
                "rect.bottom=${caret.rect.bottom}, lineHeight=$lineHeightEmu EMU = ${px(lineHeightEmu)}px)"
        ).that(expectedOffsetY).isGreaterThan(minOffsetYOf(viewportRect) + 1f)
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

    /**
     * followup ② (L10 재설계) — 구 leg 은 `page[1]` 첫 문단(offset0)에 커서를 두었는데, 그 밴드는
     * L3 이 "여백 밴드 안" 전제로 단언하는 바로 그 밴드라 추종이 애초에 발화하지 않는 무-write
     * 프레임을 쟀다(판별력 0, DP8 대조군 GREEN 으로 실측 확인). L2 동형(`page[2]` 첫 문단, bottom
     * 정렬)으로 바꿔 **추종이 실제로 발화하는** 프레임에서 `documentVersion`/`canUndo` 불변을 잰다.
     *
     * 기준선은 [EditorViewModel.setDocument] 반환 **직후**에 포착한다 — 그 함수 자체가
     * `_documentVersion` 을 무조건 1 증가시키므로(`EditorViewModel.kt:779-788`, `:783`), 이후
     * `waitForIdle`(추종 반영) 구간만을 판별 대상으로 좁힌다.
     */
    @Test
    fun `L10 AC3-d`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val minOffsetY = minOffsetYOf(viewportRect)
        val maxOffsetY = maxOffsetYOf(viewportRect, cumulativeHeightPx)

        val page2 = document.pages[2] as PermanentPage
        val cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))

        val documentVersionRightAfter = editorViewModel.documentVersion.value
        val canUndoRightAfter = editorViewModel.canUndo.value
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom) - viewportRect.height + pR
        assertWithMessage(
            "전제(CLAMP-FREE) — 기대 offsetY($expectedOffsetY) 가 [$minOffsetY,$maxOffsetY] 밖이다"
        ).that(expectedOffsetY in minOffsetY..maxOffsetY).isTrue()
        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L10 추종 실발화 — 기대 rootY=$expectedRootY, 실측=$actualRootY"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())

        val documentVersionAfterIdle = editorViewModel.documentVersion.value
        val canUndoAfterIdle = editorViewModel.canUndo.value
        assertWithMessage("L10 AC3-d — waitForIdle(추종 반영) 전후로 documentVersion 이 달라졌다")
            .that(documentVersionAfterIdle).isEqualTo(documentVersionRightAfter)
        assertWithMessage("L10 AC3-d — waitForIdle(추종 반영) 전후로 canUndo 가 달라졌다")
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
        val entryRootY = viewportRect.top - entryOffsetY(viewportRect)
        assertWithMessage(
            "L12 전반 — 문서 전환 직후 rootY 가 초기 배치(첫 page 세로 중앙, rootY=$entryRootY) 가 아니다(실측=" +
                "$rootYAfterSwap) — 규칙 2(arming) 제거 대조군에서 RED 로 측정된 판별 leg 다(클래스" +
                " KDoc \"arming leg\" 절 참조)."
        ).that(rootYAfterSwap.toDouble()).isWithin(1.0).of(entryRootY.toDouble())

        editorViewModel.dispatch(
            EditorCommand.MoveCursor(
                target = CursorTarget.Direction(direction = MoveDirection.Right, granularity = MoveGranularity.Character)
            )
        )
        composeTestRule.waitForIdle()

        val caret = resolveCaretPosition(editorViewModel)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom) - viewportRect.height + pR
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
        val entryRootY = viewportRect.top - entryOffsetY(viewportRect)
        assertWithMessage(
            "L13 1프레임 — null 첫 관측 뒤 rootY 가 초기 배치(첫 page 세로 중앙, rootY=$entryRootY)가 " +
                "아니다(실측=$rootYAfterNullFirst)"
        ).that(rootYAfterNullFirst.toDouble()).isWithin(1.0).of(entryRootY.toDouble())

        val page2 = otherDocument.pages[2] as PermanentPage
        val realCursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(otherDocument, realCursor, Selection.collapsed(realCursor))
        composeTestRule.waitForIdle()

        val rootYAfterRealCursor = contentAnchorRootY()
        assertWithMessage(
            "L13 2프레임 — null 비소진(R9) 이 깨졌다면 이 프레임이 추종했을 것이다(rootY 기대=" +
                "$entryRootY, 실측=$rootYAfterRealCursor)"
        ).that(rootYAfterRealCursor.toDouble()).isWithin(1.0).of(entryRootY.toDouble())
    }

    // ============================================================
    // L14 — D7/D10 IME 축소 통합 (AC3-f)
    // ============================================================

    /**
     * 호스트 `Scaffold` 의 `contentWindowInsets` 가 `WindowInsets.ime` 를 union 하는지(D10=A)
     * [PageNavigationGuardHarness.hostEditor] 의 `viewCapture` 로 얻은 실 [View] 에
     * [ViewCompat.dispatchApplyWindowInsets] 로 ime 인셋을 주입해 real-node 축소 위에서 재는
     * 통합 가드다. [EditorInsetSingleCountGuardTest] 의 ime leg 와 같은 주입 기법이나, 저 가드는
     * 인셋 4변 기하만 재고 이 leg 은 축소된 viewport 위에서 커서 추종(FOLLOW-Y′)까지 잰다.
     */
    @Test
    fun `L14 AC3-f IME 축소 통합`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        lateinit var capturedView: View
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule) { view -> capturedView = view }
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val viewportRectBefore = PageNavigationGuardHarness.measureViewportRect(composeTestRule)

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = IME_BOTTOM_PX),
            )
        }
        composeTestRule.waitForIdle()

        // real-node 축소 전제 — 캔버스 viewport 높이가 주입 전 대비 정확히 ime 분(IME_BOTTOM_PX)
        //   줄어야 D10=A(에디터 전체 축소)가 이 조립 위에서 성립한다.
        val viewportRectAfter = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        assertWithMessage(
            "전제(real-node 축소) — ime 주입 후 viewport 높이가 주입 전 − ${IME_BOTTOM_PX} 이 아니다" +
                "(전=${viewportRectBefore.height}, 후=${viewportRectAfter.height})"
        ).that(viewportRectAfter.height.toDouble())
            .isWithin(1.0).of((viewportRectBefore.height - IME_BOTTOM_PX).toDouble())
        // 전제(D12=B) — 커밋되는 fitScale 은 IME 주입 전 측정 높이(basis, viewportRectBefore)
        //   에서 산출된다. IME 축소는 이 basis 를 바꾸지 않으므로 초기 배치를 재적용하지 않고,
        //   따라서 fitScale 은 주입 전 값 그대로 유지된다 — 이 leg 의 손계산이 전제하는 s=1
        //   (FOLLOW-Y′ pivot 생략)은 basis 기준으로 성립함을 여기서 직접 봉인한다.
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRectBefore)

        val page2 = document.pages[2] as PermanentPage
        val cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()

        // 손계산 — bottom 정렬, 축소된 viewportH′ 기준(C28 — 분모는 D7 반영 후 유효 viewportH).
        val caret = resolveCaretPosition(editorViewModel)
        val viewportHeightPrime = viewportRectAfter.height
        val pRPrime = 0.04f * viewportHeightPrime
        val expectedOffsetY = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + px(caret.rect.bottom) -
            viewportHeightPrime + pRPrime
        val expectedRootY = viewportRectAfter.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L14 AC3-f — 축소 viewport 기준 bottom 정렬(기대 rootY=$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // L15 — D12=B 실 조립 종단(AC3-f). L14 하네스(hostEditor + real-node ime 주입)를 재사용해
    //   초기 배율(CONTENT_ANCHOR 폭)이 IME 주입 전후 불변임을 잰다 — 불변식 오라클이며 forward
    //   산식 재유도가 아니다(L14 처럼 위치를 손계산하지 않는다).
    // ============================================================

    /**
     * [IME_BOTTOM_PX_L15] 는 L14 의 [IME_BOTTOM_PX] 보다 큰 400px 로 고른다 — 주입 후 유효
     * viewport 기준 heightFit 이 1 미만이 되도록(전제 ②에서 직접 봉인) 해, 억제가 없으면
     * 폭이 반드시 갈리는 조건을 만든다(L14 의 IME_BOTTOM_PX 는 반대로 fitScale=1 유지가
     * 목적이라 이 leg 의 판별력을 주지 못한다).
     */
    @Test
    fun `L15 D12=B 실 조립 종단 — ime 400px 주입 전후 초기 배율이 불변이다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)
        lateinit var capturedView: View
        PageNavigationGuardHarness.hostEditor(composeTestRule) { view -> capturedView = view }

        val viewportRectBefore = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        val widthBefore = contentAnchorWidth()

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = IME_BOTTOM_PX_L15),
            )
        }
        composeTestRule.waitForIdle()

        val viewportRectAfter = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        // 전제 ① (real-node 축소) — 캔버스 viewport 높이가 주입 전 대비 정확히 ime 분
        //   (IME_BOTTOM_PX_L15) 줄어야 D10=A 가 이 조립 위에서 성립한다(L14 전제 ① 재사용).
        assertWithMessage(
            "전제(real-node 축소) — ime 주입 후 viewport 높이가 주입 전 − ${IME_BOTTOM_PX_L15} 이 아니다" +
                "(전=${viewportRectBefore.height}, 후=${viewportRectAfter.height})"
        ).that(viewportRectAfter.height.toDouble())
            .isWithin(1.0).of((viewportRectBefore.height - IME_BOTTOM_PX_L15).toDouble())

        // 전제 ② (판별력) — 주입 후 유효 viewport 기준 heightFit 이 1 미만이어야, 억제가 없을 때
        //   폭이 반드시 갈린다(자명 GREEN 차단). 이 leg 의 존재 이유 자체를 봉인한다.
        val marginFactor = TransformState.MARGIN_FACTOR
        val heightFitAfter = viewportRectAfter.height * marginFactor / PageNavigationGuardHarness.PAGE_HEIGHT_PX
        assertWithMessage(
            "전제(판별력) — 주입 후 heightFit(${heightFitAfter}) 이 1.0 이상이라 억제 유무를 " +
                "폭으로 구별하지 못한다 — IME_BOTTOM_PX_L15 를 늘려야 한다."
        ).that(heightFitAfter.toDouble()).isLessThan(1.0)

        // 오라클 — 불변식(주입 전후 CONTENT_ANCHOR 폭 동일). D12=B: 초기 center(fit) 의 기준
        //   높이는 IME inset 이전 측정 높이이므로, 억제가 정상 동작하면 heightFitAfter < 1 이어도
        //   실제 commit 된 배율은 주입 전 그대로다.
        val widthAfter = contentAnchorWidth()
        assertWithMessage(
            "L15 D12=B — IME 주입으로 초기 배율이 재-fit 됐다(전=$widthBefore, 후=$widthAfter, " +
                "억제가 없었다면 heightFitAfter=$heightFitAfter 만큼 폭이 줄었을 것)"
        ).that(widthAfter.toDouble()).isWithin(1.0).of(widthBefore.toDouble())
    }

    // ============================================================
    // L16 / L17 — DOCUNOTE-242 병합 시점 교차 결함 (D26 / D27)
    // ============================================================

    /**
     * L16 (D26=A) — **long-press 로 놓은 커서도 포인터 배치**이므로 추종 트리거 집합에서 제외된다
     * (renderer Spec §20.1, ADR-0071 — 정의는 "화면을 직접 찍어(**탭·long-press**) 커서를 놓는
     * 경로").
     *
     * # 이 leg 이 필요한 이유 (병합 교차 결함)
     *
     * DOCUNOTE-252 는 포인터 배치 마크를 `onTapDispatched` 래핑에서만 세웠고, DOCUNOTE-242 의
     * long-press 경로는 `onTapDispatched` 를 호출하지 않는다(`dispatchSelectWordAtContentPixel` 은
     * `onTextSelectionDispatching`/`onTextSelectionDispatched` 만 호출하며, 242 의 `TextLongPress`
     * 라우팅 가드가 "`onTapDispatched` 0 회"를 명시 단언한다). 그런데 `SelectWordAt` 은 커서를
     * 이동시키므로(`WordSelected` 면 단어 끝, `WordAbsentCaretPlaced` 면 hit 지점) 마크 없이는
     * `caretFollowKey` 가 바뀌어 추종이 발화한다. 두 브랜치 어느 쪽 단독으로도 성립하지 않는
     * 병합 산물이다.
     *
     * # 판별력 — D27(규칙 7)이 이 leg 을 가리지 않게 하는 장치
     *
     * 선택이 **비어 있지 않으면** 규칙 7(L17)이 먼저 억제해 이 leg 이 D26 무결선에서도 GREEN 이
     * 되는 위장이 성립한다. 그래서 **글자 밖 지점**을 겨눠 `WordAbsentCaretPlaced`(선택 collapsed)
     * 로 귀결시키고, 그 사실을 전제 단언으로 봉인한다 — collapsed 면 `selectionFragments` 가 비어
     * 규칙 7 이 발화할 수 없으므로 남는 억제 경로는 규칙 3(마크)뿐이다.
     *
     * # 무동작이 vacuous 가 아님을 세우는 전제
     *
     * "움직이지 않았다"는 밴드가 애초에 여백 밴드 안이면 자명하게 참이다. 그래서 long-press 가
     * 놓은 caret 의 추종 목표 offsetY(§2.2 산식 — 검증 대상 함수 미호출, 실 LayoutEngine 재질의
     * 결과만 사용)를 손계산해 **진입 offsetY 보다 크다**(= 추종이 결선됐다면 화면이 실제로 움직였을
     * 밴드)를 먼저 단언한다.
     */
    @Test
    fun `L16 D26 long-press 포인터 제외`() {
        val document = PageNavigationGuardHarness.buildOverflowingDocument()
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page0 = editorViewModel.document.value.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocument 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()

        val rootYBefore = contentAnchorRootY()
        assertWithMessage("전제 — 초기 배치가 첫 page 세로 중앙이 아니다(rootY=$rootYBefore)")
            .that(rootYBefore.toDouble()).isWithin(1.0).of((viewportRect.top - entryOffsetY(viewportRect)).toDouble())

        val cursorBefore = editorViewModel.cursor.value

        // 화면 하단 경계 근접 long-press.
        //   x 기준은 L9 탭 반과 같은 `viewportRect.left` 다 — 입력 좌표 해상은
        //   [com.starpiece.docunote.presentation.rendering.InputCoordinateResolver] 의 pivot 기반
        //   역변환이라 CONTENT_ANCHOR 의 root x(그리기 원점)와 기준이 다르다. 실측으로 확인한
        //   유효 사상은 page-local x = `rootX − viewportRect.left` 다(anchorX=380 기준으로 잡은
        //   지점은 page hit 자체에 실패했다).
        //   폭 비율 0.9 는 단락 텍스트("lineN", 5~6자)의 오른쪽 끝을 지난 본문 빈 공간을 겨눈다 —
        //   L9 의 0.5 지점은 실측상 글자 위(`WordSelected`)라 규칙 7 이 이 leg 을 가려버린다.
        //   아래 두 전제 단언이 "글자 밖 · 선택 collapsed" 를 봉인한다.
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX * 0.9f
        val touchY = viewportRect.top + viewportRect.height - 2f
        composeTestRule.onRoot().performTouchInput { down(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()

        val outcome = editorViewModel.lastOutcome.value
        assertWithMessage(
            "전제(판별력) — 글자 밖 long-press 가 WordAbsentCaretPlaced 로 귀결돼야 규칙 7(D27)이" +
                " 이 leg 을 가리지 않는다. 실측 outcome=$outcome"
        ).that(outcome).isEqualTo(ExecutionOutcome.WordAbsentCaretPlaced)
        assertWithMessage("전제(판별력) — 선택이 collapsed 여야 규칙 7 이 발화할 수 없다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        val cursorAfter = editorViewModel.cursor.value
        assertWithMessage("전제 — long-press 가 커서를 이동시키지 못했다(NoOp)")
            .that(cursorAfter).isNotEqualTo(cursorBefore)

        // 판별력 전제 — 추종이 결선됐다면 실제로 움직였을 밴드인지 손계산으로 확인한다.
        val caret = resolveCaretPosition(editorViewModel, expectFirstLine = false)
        val pageTop = pageTopPx(editorViewModel.document.value, caret.pageId)
        val pR = 0.04f * viewportRect.height
        val wouldFollowOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — long-press 가 놓은 caret 의 추종 목표 offsetY($wouldFollowOffsetY) 가 진입" +
                " offsetY(${entryOffsetY(viewportRect)}) 를 넘지 않는다. 밴드가 여백 밴드 안이면 '움직이지" +
                " 않았다' 가 자명하게 참이라 이 leg 이 판별력을 잃는다(rect.top=${caret.rect.top}, " +
                "rect.bottom=${caret.rect.bottom})"
        ).that(wouldFollowOffsetY).isGreaterThan(entryOffsetY(viewportRect) + 1f)

        val rootYAfter = contentAnchorRootY()
        assertWithMessage(
            "L16 D26=A — long-press 커서 배치가 추종을 발화시켰다(renderer Spec §20.1 포인터 배치" +
                " 제외 위반). rootY 전=$rootYBefore, 후=$rootYAfter, 미제외 시 기대=" +
                "${viewportRect.top - wouldFollowOffsetY}"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of(rootYBefore.toDouble())
    }

    /**
     * L17 (D27=A) — **선택이 활성인 프레임에서는 추종하지 않는다**(방침 13, renderer Spec §20.4
     * 무동작 규칙 ⑦).
     *
     * # 이 leg 이 필요한 이유 (병합 교차 결함)
     *
     * DOCUNOTE-242 의 P20 게이트가 비-collapsed 선택 하이라이트 표시 중 caret 을 그리지 않으므로,
     * 그 프레임의 추종은 **보이지 않는 caret** 을 향해 화면을 옮긴다. 억제 조건을
     * `selectionFragments.isEmpty()` 의 여집합으로 두어 caret 비표시 조건과 정확히 동연이 되게
     * 한다(같은 값에서 파생 — 상관이 아니라 동일).
     *
     * # 오라클 쌍
     *
     * - 억제 반: 마지막 단락 전체를 선택(비-collapsed)한 채 커서를 그 끝에 둔다 → 하이라이트 표시
     *   ∧ caret 비표시(P20 성립 = 규칙 7 전제 성립)를 노드로 확인하고, 추종 목표가 진입 offsetY
     *   보다 큰데도 rootY 가 진입 배치(첫 page 세로 중앙) 그대로임을 단언한다.
     * - 대조 반: **같은 커서**를 collapsed 선택으로 다시 주입하면 추종해야 한다. 선택만 바꾸면
     *   `caretFollowKey` 가 불변이라 effect 가 재시작하지 않으므로(키에 selection 이 없다),
     *   L9 와 동형으로 첫 단락 커서를 중간 주입해 키를 떼어놓은 뒤 되돌린다 — 그 중간 주입은
     *   진입 배치의 여백 밴드 안(첫 page 세로 중앙이라 첫 줄이 화면 안쪽)이라 rootY 를 흔들지
     *   않으며, 그 사실도 단언한다.
     */
    @Test
    fun `L17 D27 선택 활성 프레임 추종 억제`() {
        val document = PageNavigationGuardHarness.buildOverflowingDocument()
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        // IME 세션 프렐류드(editor Spec §18.8) — 프렐류드 없이는 caret 이 애초에
        //   (세션 비활성 때문에) 부재해, 아래 "caret 이 표시되면 안 된다"(선택 게이트) 단언이
        //   세션 게이트와 뒤섞여 "선택 게이트 ≠ 세션 게이트" 를 검증하지 못하는 vacuous
        //   단언이 된다. 뒤이은 setDocument 가 커서·선택을 다시 세우므로 프렐류드의 커서
        //   이동은 이후 오라클에 영향이 없다.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        val loaded = editorViewModel.document.value
        val page0 = loaded.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocument 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()

        val rootYEntry = contentAnchorRootY()
        assertWithMessage("전제 — 초기 배치가 첫 page 세로 중앙이 아니다(rootY=$rootYEntry)")
            .that(rootYEntry.toDouble()).isWithin(1.0).of((viewportRect.top - entryOffsetY(viewportRect)).toDouble())

        val paragraphs = page0.flow.paragraphs
        val firstParagraph = paragraphs.first()
        val lastParagraph = paragraphs.last()
        val lastLength = lastParagraph.textLength()
        assertWithMessage("전제 — 마지막 단락이 비어 있어 비-collapsed 선택을 만들 수 없다")
            .that(lastLength).isGreaterThan(0)

        val targetCursor = Cursor(lastParagraph.id, lastLength)
        val anchorCursor = Cursor(lastParagraph.id, 0)

        // ── 억제 반 — 마지막 단락 전체 선택(비-collapsed) + 커서는 그 끝.
        editorViewModel.setDocument(loaded, targetCursor, Selection(anchor = anchorCursor, focus = targetCursor))
        composeTestRule.waitForIdle()

        assertWithMessage("전제(규칙 7) — 선택 하이라이트가 표시돼야 한다")
            .that(
                composeTestRule.onAllNodesWithTag(SelectionLayerTestTags.SELECTION_CANVAS)
                    .fetchSemanticsNodes()
            ).isNotEmpty()
        assertWithMessage("전제(규칙 7 = P20 caret 비표시와 동연) — caret 이 표시되면 안 된다")
            .that(
                composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS)
                    .fetchSemanticsNodes()
            ).isEmpty()

        val caret = resolveCaretPosition(editorViewModel, expectFirstLine = false)
        val pageTop = pageTopPx(editorViewModel.document.value, caret.pageId)
        val pR = 0.04f * viewportRect.height
        val expectedOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 기대 offsetY($expectedOffsetY) 가 진입 offsetY(${entryOffsetY(viewportRect)}) 를" +
                " 넘지 않는다. 밴드가 여백 밴드 안이면 억제 반이 자명하게 참이 된다(rect.top=${caret.rect.top}," +
                " rect.bottom=${caret.rect.bottom})"
        ).that(expectedOffsetY).isGreaterThan(entryOffsetY(viewportRect) + 1f)

        val rootYWhileSelected = contentAnchorRootY()
        assertWithMessage(
            "L17 D27=A 억제 반 — 선택 활성 프레임(caret 비표시)에서 추종이 발화했다. rootY 기대=" +
                "$rootYEntry, 실측=$rootYWhileSelected, 미억제 시 기대=" +
                "${viewportRect.top - expectedOffsetY}"
        ).that(rootYWhileSelected.toDouble()).isWithin(1.0).of(rootYEntry.toDouble())

        // ── 대조 반 — 같은 커서를 collapsed 로 되돌리면 추종해야 한다.
        //    선택만 바꾸면 caretFollowKey 가 불변(키에 selection 없음)이라 effect 가 재시작하지
        //    않는다 → L9 와 동형으로 첫 단락 커서를 중간 주입해 키를 떼어놓는다.
        val firstCursor = Cursor(firstParagraph.id, 0)
        editorViewModel.setDocument(loaded, firstCursor, Selection.collapsed(firstCursor))
        composeTestRule.waitForIdle()
        assertWithMessage(
            "전제 — 중간 재설정(첫 단락 커서)이 진입 배치를 흔들었다(rootY=${contentAnchorRootY()})"
        ).that(contentAnchorRootY().toDouble()).isWithin(1.0).of(rootYEntry.toDouble())

        editorViewModel.setDocument(loaded, targetCursor, Selection.collapsed(targetCursor))
        composeTestRule.waitForIdle()

        val expectedRootY = viewportRect.top - expectedOffsetY
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L17 D27=A 대조 반 — 같은 커서라도 선택이 collapsed 면 추종해야 한다(기대 rootY=" +
                "$expectedRootY, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // L18 — 미해상 tap 접기 착지의 추종 마크 제외
    // ============================================================

    /**
     * L18 — 히트는 성립하되 텍스트로 해상되지 않는 tap(페이지 안 하단 여백 띠)이 활성 selection
     * 을 Document 순서 시작점으로 접을 때(editor Spec §24.5), 그 착지는 "찍은 지점에 커서를
     * 놓은" 포인터 배치가 아니므로 추종 마크에서 제외된다(renderer Spec §20.1). 제외되지 않으면
     * 규칙 3 이 이 프레임의 추종을 억제해, 착지 지점(첫 페이지 첫 줄)이 화면 밖(pan 최하단)에
     * 남는다.
     *
     * # 순서 — pan 먼저, selection 주입 나중
     *
     * 비-collapsed selection 을 주입하면 텍스트 컨텍스트 메뉴 Popup 이 뜨고 `isRoot()` 노드가
     * 2 개가 돼 [panToBottom] 의 `onRoot().performTouchInput { swipe }` 가 실패한다
     * (`TextContextMenuEndToEndGuardTest` 의 팝업 표출 중 `onRoot()` 모호성 채록과 동형 특성).
     * 그래서 이 leg 은 먼저 pan 으로 최하단에 도달한 뒤 selection 을 주입하고, 주입 뒤 tap 은
     * [PageNavigationGuardHarness.mainContentRootNode] 로 면적 최대 root 를 골라 `onRoot()`
     * 모호성을 피한다.
     *
     * # 오라클
     *
     * tap 직후 [ExecutionOutcome.isMoveCursorCoordinateUnresolvable] ∧ cursor 가 selection 의
     * Document 순서 시작점(첫 페이지 첫 단락 offset 0)에 착지 ∧ collapse 됨을 먼저 확인하고,
     * 최종적으로 그 착지가 화면에 실제로 들어오는지(첫 줄이 여백 밴드 top 에 정렬 — offsetY =
     * `−p_R`, 세로 pan 하한 `−viewportH/2` 보다 높아 경계에 흡수되지 않는다)를 확인한다 —
     * 이 마지막 단언이 마크 제외의 판별력을 지닌다: 제외되지 않으면 규칙 3 억제로 rootY 가 pan
     * 최하단에 그대로 남는다.
     */
    @Test
    fun `L18 미해상 tap 접기 착지 추종 마크 제외`() {
        val document = PageNavigationGuardHarness.buildOverflowingDocumentWithBottomMargin(100f)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val loaded = editorViewModel.document.value
        val page0 = loaded.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocumentWithBottomMargin 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()
        assertWithMessage("전제 — 초기 배치가 첫 page 세로 중앙이 아니다(rootY=${contentAnchorRootY()})")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of((viewportRect.top - entryOffsetY(viewportRect)).toDouble())

        val cumulativeHeightPx = loaded.pages.size * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        panToBottom(viewportRect, cumulativeHeightPx)
        val rootYAfterPan = contentAnchorRootY()
        assertWithMessage(
            "전제 — pan 이 콘텐츠를 최하단으로 이동시키지 못했다(rootY=$rootYAfterPan, top=" +
                "${viewportRect.top})"
        ).that(rootYAfterPan.toDouble()).isNotWithin(1.0).of(viewportRect.top.toDouble())

        val paragraphs = page0.flow.paragraphs
        val firstParagraph = paragraphs.first()
        val lastParagraph = paragraphs.last()
        val lastLength = lastParagraph.textLength()
        assertWithMessage("전제 — 마지막 단락이 비어 있어 비-collapsed 선택을 만들 수 없다")
            .that(lastLength).isGreaterThan(0)

        val firstCursor = Cursor(firstParagraph.id, 0)
        val lastCursor = Cursor(lastParagraph.id, lastLength)
        editorViewModel.setDocument(loaded, lastCursor, Selection(anchor = firstCursor, focus = lastCursor))
        composeTestRule.waitForIdle()

        assertWithMessage("전제(규칙 7) — 선택 하이라이트가 표시돼야 한다")
            .that(
                composeTestRule.onAllNodesWithTag(SelectionLayerTestTags.SELECTION_CANVAS)
                    .fetchSemanticsNodes()
            ).isNotEmpty()
        val rootYAfterSelection = contentAnchorRootY()
        assertWithMessage(
            "전제(규칙 7) — 선택 활성 프레임에서 rootY 가 pan 직후 값과 달라졌다(pan 직후=" +
                "$rootYAfterPan, 실측=$rootYAfterSelection)"
        ).that(rootYAfterSelection.toDouble()).isWithin(1.0).of(rootYAfterPan.toDouble())

        // 좌우 회색은 세션 종료 tap 이므로(editor Spec §18.8) 실측 페이지 사각형 좌변(contentAnchorRootX)을
        //   기준으로 앵커한다.
        val tapX = contentAnchorRootX() + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val tapRootY = contentAnchorRootY() + cumulativeHeightPx - 50f
        assertWithMessage(
            "전제 — tap 좌표가 viewport 밖이다(tapRootY=$tapRootY, viewport=" +
                "${viewportRect.top}..${viewportRect.bottom})"
        ).that(tapRootY >= viewportRect.top && tapRootY < viewportRect.bottom).isTrue()
        val copyItemBounds = composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM)
            .fetchSemanticsNode().boundsInRoot
        assertWithMessage(
            "전제 — tap 점이 텍스트 메뉴 팝업 rect 안에 있다(popup=$copyItemBounds, " +
                "tap=($tapX,$tapRootY))"
        ).that(copyItemBounds.contains(Offset(tapX, tapRootY))).isFalse()

        PageNavigationGuardHarness.mainContentRootNode(composeTestRule)
            .performTouchInput { click(Offset(tapX, tapRootY)) }
        composeTestRule.waitForIdle()

        val outcome = editorViewModel.lastOutcome.value
        assertWithMessage("전제 — tap 이 MoveCursor(Coordinate) 미해상 NoOp 을 내지 못했다(outcome=$outcome)")
            .that(outcome.isMoveCursorCoordinateUnresolvable()).isTrue()
        assertWithMessage("탭 뒤 cursor 가 selection 의 Document 순서 시작점에 착지해야 한다")
            .that(editorViewModel.cursor.value).isEqualTo(firstCursor)
        assertWithMessage("탭 뒤 selection 이 collapse 되어야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        // 착지 caret(첫 단락 첫 줄, content top 0) top 정렬 — offsetY = 0 − p_R.
        val pR = 0.04f * viewportRect.height
        val expectedRootY = viewportRect.top + pR
        val actualRootY = contentAnchorRootY()
        assertWithMessage(
            "L18 — 미해상 tap 접기 착지가 포인터 배치로 마크돼 추종이 억제됐다(기대 rootY=" +
                "$expectedRootY, pan 최하단=$rootYAfterPan, 실측=$actualRootY)"
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // G36 / G44 — 더블탭 escalation 의 포인터 배치 마크·미발생 다중 tap 폴백
    // ============================================================

    /**
     * G36 — 더블탭이 놓은 caret 도 포인터 배치이므로 추종 트리거 집합에서 제외된다. `TextMultiTap`
     * 경로는 `TextLongPress` 와 같은 `onTextSelectionDispatched` 훅을 재사용하므로([EditorCanvas]
     * 의 `onTextSelectionDispatched = onTextSelectionDispatchedWithFollowMark` 단일 결선 —
     * [com.starpiece.docunote.presentation.compose.screens.editor.TextSelectionImeBufferWiringSourceGateTest]
     * 가 그 결선을 봉인한다), 이 leg 은 새 코드가 아니라 그 재사용이 실제로 추종까지 이어짐을
     * 확인한다.
     *
     * 구조는 앞선 L16(long-press 포인터 제외 leg)과 동형이다 — 글자 밖 지점을 겨눠 `collapsed`
     * 귀결을 보장해(그렇지 않으면 규칙 7 이 먼저 억제해 이 leg 이 판별력을 잃는다) 남는 억제
     * 경로를 마크 하나로 좁힌다.
     */
    @Test
    fun `G36 double tap pointer placement excluded from follow`() {
        val document = PageNavigationGuardHarness.buildOverflowingDocument()
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page0 = editorViewModel.document.value.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocument 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()

        val rootYBefore = contentAnchorRootY()
        assertWithMessage("전제 — 초기 배치가 첫 page 세로 중앙이 아니다(rootY=$rootYBefore)")
            .that(rootYBefore.toDouble()).isWithin(1.0).of((viewportRect.top - entryOffsetY(viewportRect)).toDouble())

        // L16 과 동형 지점(문단 텍스트 오른쪽 끝을 지난 본문 빈 공간, 화면 하단 경계 근접).
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX * 0.9f
        val touchY = viewportRect.top + viewportRect.height - 2f

        composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(doubleTapMinTimeMillis + 10)
        composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()

        val outcome = editorViewModel.lastOutcome.value
        assertWithMessage(
            "전제(판별력) — 글자 밖 더블탭이 TextUnitAbsentCaretPlaced(Sentence) 로 귀결돼야" +
                " 규칙 7 이 이 leg 을 가리지 않는다. 실측 outcome=$outcome"
        ).that(outcome).isEqualTo(ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Sentence))
        assertWithMessage("전제(판별력) — 선택이 collapsed 여야 규칙 7 이 발화할 수 없다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        val caret = resolveCaretPosition(editorViewModel, expectFirstLine = false)
        val pageTop = pageTopPx(editorViewModel.document.value, caret.pageId)
        val pR = 0.04f * viewportRect.height
        val wouldFollowOffsetY = pageTop + px(caret.rect.bottom) - viewportRect.height + pR
        assertWithMessage(
            "전제(판별력) — 더블탭이 놓은 caret 의 추종 목표 offsetY($wouldFollowOffsetY) 가 진입" +
                " offsetY(${entryOffsetY(viewportRect)}) 를 넘지 않는다(rect.top=${caret.rect.top}, " +
                "rect.bottom=${caret.rect.bottom})"
        ).that(wouldFollowOffsetY).isGreaterThan(entryOffsetY(viewportRect) + 1f)

        val rootYAfter = contentAnchorRootY()
        assertWithMessage(
            "G36 — 더블탭 caret 배치가 추종을 발화시켰다(pointerPlacedCursor 마크 누락). rootY" +
                " 전=$rootYBefore, 후=$rootYAfter, 미제외 시 기대=${viewportRect.top - wouldFollowOffsetY}"
        ).that(rootYAfter.toDouble()).isWithin(1.0).of(rootYBefore.toDouble())
    }

    /**
     * G44 실 호스팅 leg — 지점 기반 선택이 미발생(hit 은 성립하되 페이지 사각형 밖, 우 회색)
     * 하면 같은 두 술어로 단일 tap 처분(`collapseSelectionIfActive` + `onTapOutsidePage`)에
     * 낙하하고, 그 낙하는 IME 세션을 비활성화한다(254 `tapOutsidePage_deactivates` 동형).
     * 첫 tap 은 페이지 우측 안쪽(세션 활성 + 사슬 시작)에 두고, 둘째 tap 은 그로부터 80px
     * (< 슬롭 100px) 떨어진 우 회색을 사슬 창 안에서 두드린다 — `TextMultiTap` 이 산출되어
     * `dispatchSelectTextAtContentPixel` 이 미발생으로 낙하하는 경로를 실제로 태운다(mock VM
     * leg 은 [com.starpiece.docunote.presentation.compose.screens.layers.TextMultiTapRoutingTest]
     * 가 담당).
     */
    @Test
    fun `G44 second tap into the right margin within the chain falls back and deactivates the session`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val pageLeftX = contentAnchorRootX()
        val touchY = contentAnchorRootY() + 100f
        val firstTouchX = pageLeftX + PageNavigationGuardHarness.PAGE_WIDTH_PX - 50f
        val secondTouchX = pageLeftX + PageNavigationGuardHarness.PAGE_WIDTH_PX + 30f

        composeTestRule.onRoot().performTouchInput { click(Offset(firstTouchX, touchY)) }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertSessionActive(composeTestRule, "첫 tap 이 세션을 활성화해야 한다")
        val outcomeAfterFirstTap = editorViewModel.lastOutcome.value

        composeTestRule.mainClock.advanceTimeBy(doubleTapMinTimeMillis + 10)
        composeTestRule.onRoot().performTouchInput { click(Offset(secondTouchX, touchY)) }
        composeTestRule.waitForIdle()

        assertWithMessage("우 회색 낙하는 SelectTextUnitAt 을 dispatch 하지 않아 outcome 이 첫 tap 값 그대로여야 한다")
            .that(editorViewModel.lastOutcome.value).isEqualTo(outcomeAfterFirstTap)
        assertWithMessage("우 회색 tap 은 selection 을 collapse 해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        PageNavigationGuardHarness.assertSessionInactive(composeTestRule, "우 회색 tap 은 세션을 비활성화해야 한다")
    }

    // ============================================================
    // G42 — 선택 드래그 영-길이 통과 프레임의 추종 억제(규칙 8)
    // ============================================================

    /**
     * G42 — 핸들을 잡아 끄는 동안 focus 가 anchor 를 지나는 **영-길이 통과 프레임**(핸들 교차
     * 허용 — editor Spec §24.9, ADR-0114)에서는 선택이 collapsed 라 규칙 7 이 열리는데, 그
     * 프레임의 시각 목표는 드래그 자체이지 caret 추종이 아니므로 규칙 8(`selectionDragActive`,
     * renderer Spec §20.4 ⑧)이 추종을 억제한다. 억제가 없으면 caret 이 하단 4% inset 안에 있는
     * 통과 프레임마다 화면이 한 번 점프한다(1줄 점프).
     *
     * # 조립 — 가장자리 자동 스크롤과 갈라 세운다(edge 미작동 전제)
     *
     * 실 [PageNavigationGuardHarness.buildOverflowingDocument] 위에서 rect 하단이 뷰포트 하단
     * 4% inset 안에 놓이는 단락 k 전체를 선택하고 end 핸들을 잡는다 — 핸들 원 중심은 하단
     * 48px 밴드 안이므로 armed-by-exit(renderer Spec §22, ADR-0117)에 따라 **포인터가 up 까지
     * 밴드 안에만 머무는 한 자동 스크롤은 무장되지 않는다**. 그래서 이 leg 의 rootY 불변은
     * 규칙 8 하나만 잰다(armed 상태의 같은 교차는 `TextSelectionEdgeScrollGuardTest` 의 이동
     * 오라클 소관). 전제로 `edgeScroll` 로그 0 을 직접 단언한다.
     *
     * # 좌표 유도(오라클이 아니다)
     *
     * 단락 k 는 실 LayoutEngine 재질의로 고른다 — 진입 배치(첫 page 세로 중앙, offsetY =
     * [entryOffsetY])에서 viewport-local y = content y − offsetY 이므로, 단락 끝 caret rect 하단의
     * viewport-local y 가 `[vh − 0.04·vh, vh − 12.5)` 에 드는 마지막 단락이다(상한 12.5 = 핸들 원
     * 반지름 — 원 중심이 뷰포트 안에 있어야 down 이 입력 레이어에 닿는다). end 핸들 원 중심 =
     * 마지막 selection rect 의 우하단 + (12.5, 12.5)(size 25px · density 1, `E2E-H1` 과 동형).
     * grab 오프셋은 down 위치 기준(`TextSelectionGestureSession.downPx`)이라 원 중심을 down
     * 하면 `target = pointer − (12.5, 12.5 + 줄높이/2)` = focusRef 기준이 된다.
     *
     * 첫 이동(+40px, 수평)은 슬롭 초과로 grab 을 성립시키되 target x 가 텍스트 폭을 넘어
     * 문단 끝 clamp 라 selection 이 불변이다. 둘째 이동은 포인터 x 를 `pageLeft + 12.5` 에
     * 두어 target x = 0(문단 시작, `E2E-H2` 가 x=0 → charOffset 0 을 실측)으로 focus 를
     * anchor 위에 올린다 — 이것이 영-길이 통과 프레임이다. 두 이동 모두 y 를 바꾸지 않아
     * 포인터는 밴드 안에 머문다.
     *
     * # 오라클 쌍
     *
     * - 억제 반: 통과 프레임 뒤(up 전) rootY 가 진입 배치 그대로다. 규칙 8 부재 시 기대값은
     *   L17 과 같은 산식 `viewport.top − (pageTop + rect.bottom − vh + 0.04·vh)` 로 함께
     *   기록한다(판별력 전제 — 그 offsetY 가 진입 offsetY 보다 1 넘게 커야 한다).
     * - 대조 반: release 뒤 같은 줄에서 커서만 한 글자 옮기면(collapsed 유지, 드래그 종료)
     *   추종이 그 산식대로 발화한다 — 억제가 드래그 진행 프레임 한정임을 같은 caret 줄에서
     *   보인다.
     */
    @Test
    fun `G42 selection drag zero-length pass frame in the bottom inset does not follow`() {
        val document = PageNavigationGuardHarness.buildOverflowingDocument()
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        // IME 세션 프렐류드(editor Spec §18.8) — 드래그 프레임은 세션 비활성이면 abort 한다.
        //   프렐류드 tap 이 뒤따르는 핸들 down 과 tap 사슬로 묶이지 않도록 창을 흘려보낸다.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 1)

        val loaded = editorViewModel.document.value
        val page0 = loaded.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocument 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()

        val rootYEntry = contentAnchorRootY()
        assertWithMessage("전제 — 초기 배치가 첫 page 세로 중앙이 아니다(rootY=$rootYEntry)")
            .that(rootYEntry.toDouble()).isWithin(1.0).of((viewportRect.top - entryOffsetY(viewportRect)).toDouble())

        // ── 단락 k 선택: 끝 caret rect 하단의 viewport-local y 가 [vh − pR, vh − 반지름) 에 드는 마지막 단락.
        val layoutEngine = scopedLayoutEngine()
        val vh = viewportRect.height
        val pR = 0.04f * vh
        val entryOffset = entryOffsetY(viewportRect)
        data class Candidate(val paragraphIndex: Int, val caret: CaretPosition, val bottomViewportPx: Float)
        val candidates = page0.flow.paragraphs.mapIndexedNotNull { index, paragraph ->
            val end = Cursor(paragraph.id, paragraph.textLength())
            val caret = layoutEngine.resolveCaretPosition(loaded, end.paragraphId, end.charOffset, end.affinity)
                ?: return@mapIndexedNotNull null
            Candidate(index, caret, pageTopPx(loaded, caret.pageId) + px(caret.rect.bottom) - entryOffset)
        }
        val chosen = candidates.lastOrNull {
            it.bottomViewportPx >= vh - pR && it.bottomViewportPx + HANDLE_RADIUS_PX < vh - 1f
        }
        assertWithMessage(
            "전제 — 끝 rect 하단(viewport-local)이 하단 4% inset [${vh - pR}, ${vh - HANDLE_RADIUS_PX - 1f}) 에 드는 단락이" +
                " 없다(하단 근처 후보=${candidates.filter { it.bottomViewportPx > vh - 100f && it.bottomViewportPx < vh + 40f }
                    .map { "#${it.paragraphIndex}:${it.bottomViewportPx}" }})"
        ).that(chosen).isNotNull()
        chosen!!
        val paragraph = page0.flow.paragraphs[chosen.paragraphIndex]
        val length = paragraph.textLength()
        val anchorCursor = Cursor(paragraph.id, 0)
        val focusCursor = Cursor(paragraph.id, length)

        editorViewModel.setDocument(loaded, focusCursor, Selection(anchor = anchorCursor, focus = focusCursor))
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 비-collapsed 선택이 핸들 레이어를 세워야 한다")
            .that(
                composeTestRule.onAllNodesWithTag(SelectionHandleLayerTestTags.HANDLE_CANVAS)
                    .fetchSemanticsNodes()
            ).isNotEmpty()
        assertWithMessage("전제 — 선택 주입이 진입 배치를 흔들면 안 된다(규칙 7)")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(rootYEntry.toDouble())

        // ── end 핸들 원 중심(root px) — 실 selection bounds 의 마지막 rect 우하단 + 반지름.
        val fragments = layoutEngine.resolveSelectionBounds(loaded, paragraph.id, 0, paragraph.id, length)
        assertWithMessage("전제 — 단락 k 전체 선택의 fragment 가 정확히 1개(한 페이지)여야 한다(실측=$fragments)")
            .that(fragments).hasSize(1)
        val lastRect = fragments.single().rects.last()
        val pageLeftX = contentAnchorRootX()
        val endHandleCenter = Offset(
            x = pageLeftX + px(lastRect.right) + HANDLE_RADIUS_PX,
            y = rootYEntry + pageTopPx(loaded, fragments.single().pageId) + px(lastRect.bottom) + HANDLE_RADIUS_PX
        )
        assertWithMessage(
            "전제(edge 미작동) — 핸들 원 중심이 하단 ${EDGE_BAND_PX}px 밴드 안이어야 armed-by-exit 이 무장을 막는다" +
                "(center.y=${endHandleCenter.y}, 밴드 상단=${viewportRect.bottom - EDGE_BAND_PX})"
        ).that(endHandleCenter.y).isAtLeast(viewportRect.bottom - EDGE_BAND_PX)
        assertWithMessage("전제 — 핸들 원 중심이 뷰포트 안이어야 down 이 입력 레이어에 닿는다")
            .that(endHandleCenter.y).isLessThan(viewportRect.bottom)

        val expectedOffsetYIfFollowed = pageTopPx(loaded, chosen.caret.pageId) + px(chosen.caret.rect.bottom) - vh + pR
        assertWithMessage(
            "전제(판별력) — 규칙 8 부재 시 추종 offsetY($expectedOffsetYIfFollowed) 가 진입 offsetY($entryOffset) 보다" +
                " 1 넘게 크지 않으면 rootY 불변이 자명해진다"
        ).that(expectedOffsetYIfFollowed).isGreaterThan(entryOffset + 1f)

        // ── 프레임 1: 슬롭 초과 수평 이동 → grab 성립, target 은 문단 끝 clamp(선택 불변).
        val mainRoot = PageNavigationGuardHarness.mainContentRootNode(composeTestRule)
        mainRoot.performTouchInput {
            down(endHandleCenter)
            moveBy(Offset(SLOP_EXCEED_PX, 0f))
        }
        composeTestRule.waitForIdle()
        val grabLogs = ShadowLog.getLogsForTag("EditorInputLayer")
            .count { it.msg.startsWith("selLifecycle trigger=handleDrag phase=grab") }
        assertWithMessage("전제 — end 핸들 grab 이 정확히 1회 성립해야 한다").that(grabLogs).isEqualTo(1)
        assertWithMessage("전제 — 문단 끝 clamp 라 프레임 1 뒤에도 선택 범위가 불변이어야 한다")
            .that(editorViewModel.selection.value)
            .isEqualTo(Selection(anchor = anchorCursor, focus = focusCursor))
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()

        // ── 프레임 2: 포인터 x → pageLeft + 반지름 ⇒ target x = 0 ⇒ focus == anchor(영-길이 통과 프레임).
        mainRoot.performTouchInput {
            moveTo(Offset(pageLeftX + HANDLE_RADIUS_PX, endHandleCenter.y))
        }
        composeTestRule.waitForIdle()
        val passSelection = editorViewModel.selection.value
        assertWithMessage("전제 — 통과 프레임에서 focus 가 anchor(문단 시작) 위에 올라 collapsed 여야 한다(실측=$passSelection)")
            .that(passSelection.isCollapsed).isTrue()
        assertWithMessage("전제 — 통과 프레임의 커서는 단락 k 시작이어야 한다")
            .that(editorViewModel.cursor.value.samePositionAs(anchorCursor)).isTrue()
        assertWithMessage("전제 — 통과 프레임에서도 드래그가 계속돼야 한다(abort 없음)")
            .that(
                ShadowLog.getLogsForTag("EditorInputLayer")
                    .count { it.msg.startsWith("selLifecycle trigger=handleDrag phase=abort") }
            ).isEqualTo(0)
        assertWithMessage("전제(edge 미작동) — 포인터가 밴드 밖으로 나간 적이 없으므로 edgeScroll 스텝이 0 이어야 한다")
            .that(ShadowLog.getLogsForTag("EditorInputLayer").count { it.msg.startsWith("edgeScroll ") })
            .isEqualTo(0)

        val rootYAtPass = contentAnchorRootY()
        assertWithMessage(
            "G42 억제 반 — 선택 드래그의 영-길이 통과 프레임에서 추종이 발화했다(규칙 8 부재). rootY 기대=" +
                "$rootYEntry, 실측=$rootYAtPass, 미억제 시 기대=${viewportRect.top - expectedOffsetYIfFollowed}"
        ).that(rootYAtPass.toDouble()).isWithin(1.0).of(rootYEntry.toDouble())

        mainRoot.performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertWithMessage("release 자체는 caretFollowKey 를 바꾸지 않으므로 rootY 가 그대로여야 한다")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(rootYEntry.toDouble())

        // ── 대조 반: 드래그가 끝난 뒤 같은 줄에서 커서만 한 글자 옮기면(collapsed) 추종한다.
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
        )
        composeTestRule.waitForIdle()
        assertWithMessage("대조 반 전제 — 커서 이동 뒤에도 collapsed 여야 규칙 7 이 열린다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        val caretAfterMove = resolveCaretPosition(editorViewModel, expectFirstLine = false)
        assertWithMessage("대조 반 전제 — 같은 줄이어야 억제 반과 산식이 같다")
            .that(caretAfterMove.rect.bottom).isEqualTo(chosen.caret.rect.bottom)
        val expectedRootYAfterRelease = viewportRect.top - expectedOffsetYIfFollowed
        val rootYAfterRelease = contentAnchorRootY()
        assertWithMessage(
            "G42 대조 반 — 드래그 종료 뒤 같은 줄의 collapsed caret 은 추종해야 한다(기대 rootY=" +
                "$expectedRootYAfterRelease, 실측=$rootYAfterRelease)"
        ).that(rootYAfterRelease.toDouble()).isWithin(1.0).of(expectedRootYAfterRelease.toDouble())
    }

    private companion object {
        /** L16 실 long-press 가상시간 경과분 — 242 의 종단 가드와 동형 산식. */
        private val longPressTimeoutMillis: Long =
            android.view.ViewConfiguration.getLongPressTimeout().toLong()

        /**
         * G36·G44 더블탭 사슬 창 하한 — `android.view.ViewConfiguration.getDoubleTapMinTime()`
         * 은 공개 SDK stub 에 없는 hidden API(컴파일 불가)라, compose-ui 1.7.3
         * `AndroidViewConfiguration.getDoubleTapMinTimeMillis()` 바이트코드로 직접 확인한
         * 리터럴 `40`(ms)을 그대로 쓴다(재유도 아님 — 그 함수 자체가 `return 40L` 상수).
         */
        private const val doubleTapMinTimeMillis: Long = 40L

        /**
         * G42 프렐류드 경과분 — 활성화 tap 이 뒤따르는 핸들 grab down 과 같은 다중-tap 사슬로
         * 묶이지 않도록 double-tap 판정 창을 흘려보낸다(`TextContextMenuEndToEndGuardTest` 동형).
         */
        private val doubleTapTimeoutMillis: Long =
            android.view.ViewConfiguration.getDoubleTapTimeout().toLong()

        /** G42 — 선택 핸들 시각 크기 25dp(density 1)의 반지름. 원 중심 = anchor + (반지름, 반지름). */
        private const val HANDLE_RADIUS_PX: Float = 12.5f

        /** G42 — 가장자리 자동 스크롤 밴드 폭 48dp(density 1). */
        private const val EDGE_BAND_PX: Float = 48f

        /** G42 — 슬롭 초과를 보장하는 첫 이동량(하네스 touchSlop 보다 넉넉히 크다). */
        private const val SLOP_EXCEED_PX: Float = 40f

        /**
         * fitScale=1 유지 상한(실측 viewportH 1216 · MARGIN_FACTOR 0.92 · PAGE_HEIGHT_PX 900
         * 기준 여유 237px) 안에서 선택 — [WindowInsetsInjectionProbeTest]/
         * [EditorInsetSingleCountGuardTest] 의 ime leg(300px)와 값이 다른 것은 의도적이다: 그
         * 가드들은 인셋 4변 기하만 재 fitScale 과 무관하지만, 이 leg 은 축소 이후에도 s=1 을
         * 전제하는 FOLLOW-Y′ 계산을 수행한다.
         */
        private const val IME_BOTTOM_PX = 200

        /**
         * L15 전용 — 실측 viewportH ≈1216 기준, 주입 후 유효 높이(≈816)의 heightFit 이 1
         * 미만(≈0.834)이 되도록 [IME_BOTTOM_PX] 보다 크게 고른다(L15 전제 ②가 직접 재확인).
         * L14 는 반대로 fitScale=1 **유지**가 목적이라 값을 공유하지 않는다.
         */
        private const val IME_BOTTOM_PX_L15 = 400
    }
}
