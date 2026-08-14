package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 T4 — 성장 페이지 탭 → 커서 배치 회귀 가드 (AC6).
 *
 * # 강등 사유 및 대체 가드 처분 (§2.9 T4 규율)
 *
 * `pinch-out`(scale 축소) 주입 대신 **필수 대체 가드 (a)** 를 세운다 — Robolectric 에서 pinch
 * 이벤트 합성은 1-finger pan 보다 더 불확실하다(1-finger pan 조차 hit-test 영역이 outer viewport
 * 전체가 아니라 content 폭으로 제한됨을 [DocumentGrowthPanGuardTest] Stage 1 실측으로 확인했다).
 *
 * **(a) 설계가 pan-block 오라클과 뒤섞이지 않도록 split 대상을 page0 로 둔다** — 최초 시도(신규
 * page 를 문서 뒤쪽에 두고 pan 으로 도달) 는 Stage 1 실측 결과 **성장 후 pan 이 [DocumentGrowthPanGuardTest]
 * 와 동일하게 stale 2페이지 clamp 에 묶여 신규 page 근처에 전혀 도달하지 못했다**(재현 root
 * Y=-520.0, T1 과 완전 동일) — 이 상태에서는 tap 좌표가 신규 page 범위 밖(옛 page 범위 안)에만
 * 닿아, 그 결과는 hit-test staleness 가 아니라 T1 의 pan-block 증상을 그대로 반복 관측하는
 * 것에 불과했다(§2.9 T4 규율이 명시적으로 금지하는 "T1 대표"). [PageNavigationGuardHarness.buildFrontSplitGrowableDocument]
 * 로 split 대상을 **page0**(항상 top-pinned 초기 fit 만으로 화면 안에 들어오는 위치)로 옮겨,
 * pan 을 전혀 거치지 않고 hit-test staleness 만 단독으로 관측한다.
 *
 * **(b) provider 형 `resolveHit`/`dispatchTapAtContentPixel` 단위 가드**는
 * [ProviderFreshnessUnitGuardTest] 가 담당한다 — 이 real-node 가드가 재는 "탭 → 커서 귀속"
 * 사슬 전체와 달리, provider 를 지역 변수로 고정하는 회귀(§2.2.3 (b) 금지형)만 순수 단위로
 * 분리해 봉인한다.
 *
 * # 무엇을 재는가
 *
 * 2페이지 문서(page0 = 2 단락 `[P0A, P0B]`, page1 = 단순 1 단락) 를 부팅한다. page0 자신을
 * [EditorCommand.SplitPageAtCursor] 로 split 하면 `P0B` 가 `page0` 와 `page1` 사이에 신규
 * PermanentPage 로 삽입된다 — content 범위 `[PAGE_HEIGHT_PX, 2×PAGE_HEIGHT_PX)`. 초기
 * fit(top-pinned, offsetY=0)만으로 이미 화면 안(viewportHeight > 이 범위 일부)에 들어오므로
 * pan 없이 그 범위를 탭한다. 탭이 [dispatchTapAtContentPixel] 를 거쳐 `EditorCommand.MoveCursor`
 * 를 dispatch 하므로, `editorViewModel.cursor` 의 `pageId` 로 판정한다.
 *
 * pre-fix 에서는 탭이 STALE 2페이지 `document`(P0B 가 존재하지 않는 성장 전 버전)로 hit-test
 * 되어, `contentPixelToPageLocalEMU` 의 band-search 가 STALE 문서의 `page0`(범위 `[0,
 * PAGE_HEIGHT_PX)`, `P0B` 미존재) 로 매핑을 시도한다 — content_y 가 STALE `page0` 범위 밖이라
 * band-search 가 **다음 page**(STALE 문서에서도 `page1` 은 존재 — id 불변) 로 넘어가지 않고
 * `page0` 판정에서 실패해(요청 y 가 `[0,900)` 밖) 결국 STALE 문서의 **`page1`** 로 귀속된다
 * (band-search 는 순차 누적이라 y=950 이 STALE page1 의 실제 위치 `[900,1800)` 와 겹친다). 즉
 * "P0B 가 아니라 옛 page1" 로 잘못 귀속되는 결함이다.
 *
 * # 커서 vacuous 매치 차단 (Stage 1 실측으로 발견한 함정)
 *
 * [EditorCommand.SplitPageAtCursor] 자체가(Editor spec §8.4.1 step 5) 성장 직후 cursor 를 신규
 * PermanentPage(`P0B`)로 **자동 이동**시킨다. 이 자동 이동을 그대로 두면, 탭이 아무 dispatch 도
 * 하지 못해도(hit=null 등) cursor.pageId 가 우연히 `P0B` 와 같아 보여 **탭이 성공한 것처럼
 * 오판**하는 vacuous 오라클이 된다(Stage 1 최초 시도에서 실제로 이 함정에 빠져 거짓 GREEN 을
 * 얻었다). 이 클래스는 성장 직후 cursor 를 `page1`(성장과 무관한 고정
 * anchor)로 명시 리셋한 뒤 탭하여, 최종 `cursor.pageId` 가 오직 탭의 dispatch 결과로만 결정되게
 * 한다.
 *
 * # 오라클 — 손계산 리터럴 (R8)
 *
 * 탭 content 좌표(`PAGE_HEIGHT_PX + 5`)와 clamp 무관(top-pinned, offsetY=0 그대로) 리터럴만
 * 사용한다 — production 함수를 호출해 기대값을 산출하지 않는다. Y offset 은 P0B 의 실제 텍스트
 * 라인 높이 안(`+5`)으로 좁혀야 한다 — `LayoutEngineImpl.hitTestText` 는 contentArea 안이라도
 * 모든 paragraph 라인 아래(예: 최초 시도한 `+50`, 11pt 기본 폰트 첫 줄 높이를 초과)면 null 을
 * 반환해(라인 아래 클램프 없음) `resolveCursorAtPoint` 가 null → `MoveCursor` 가 NoOp 이 되어
 * cursor 가 안 바뀐 채 유지된다 — 이 경로도 최종 cursor.pageId 가 `staleFallbackPageId` 로 남는
 * false-RED(문서 최신성과 무관한 텍스트 hit-test 범위 밖 miss)를 낳으므로 Stage 2 에서 정정했다.
 *
 * # pre-fix RED 재현 절차 (DP8)
 *
 * `EditorCanvas.kt` 의 `documentProvider = { currentDocument }`([androidx.compose.runtime.rememberUpdatedState]
 * 역참조) 결선을 `documentProvider = { document }`(composable 파라미터 직접 캡처 — §2.2.3 (c)
 * 금지형)로 되돌리면 이 클래스가 RED 로 재현된다. stale 이 성립하는 기전(pointerInput handler
 * coroutine 의 지연 기동 + key 불변 시 미재시작)은 [DocumentGrowthPanGuardTest] 클래스 KDoc
 * "원인" 절이 bytecode 실측 근거와 함께 규정한다.
 *
 * 실측 RED: 관측 `cursor.pageId` 가 의도한 `P0B` 가 아니라 [staleFallbackPageId](원 page1) 로
 * 귀속된다 — 이 본문(탭 오프셋 `PAGE_HEIGHT_PX + 5`)으로 직접 재실측해 확인했다. 앞선 `+50`
 * 오프셋 본문은 `LayoutEngineImpl.hitTestText` 범위 밖 miss 라 수리 후에도 RED 인 false-RED
 * 였으므로(아래 "오라클" 참조) 증적으로 쓰지 않는다.
 *
 * @see DocumentGrowthPanGuardTest
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class GrowthPageTapCursorGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `성장 후 새 페이지(page0 split) 탭이 그 페이지에 커서를 배치한다`() {
        val fixture = PageNavigationGuardHarness.buildFrontSplitGrowableDocument()
        PageNavigationGuardHarness.startTestKoin(fixture.document)

        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f

        // 준비 gesture — pointerInput coroutine 가동([DocumentGrowthPanGuardTest] 클래스 KDoc
        //   "첫 pan 이 필수인 이유" 동형 사유). 아래로(양의 dy) 소폭 이동 — minOffsetY=0 클램프에
        //   즉시 흡수되어 offsetY 는 0 을 유지한다(top-pinned 유지, 이후 좌표 계산 단순화).
        composeTestRule.onRoot().performTouchInput {
            swipe(start = Offset(touchX, viewportRect.top + 50f), end = Offset(touchX, viewportRect.top + 70f), durationMillis = 100)
        }
        composeTestRule.waitForIdle()

        // 성장 구동 — page0 를 split(fallback B — SplitPageAtCursor).
        editorViewModel.setDocument(
            fixture.document,
            fixture.growthCursor,
            Selection.collapsed(fixture.growthCursor)
        )
        editorViewModel.dispatch(EditorCommand.SplitPageAtCursor)
        composeTestRule.waitForIdle()

        val grownDocument = editorViewModel.document.value
        assertWithMessage(
            "전제 — SplitPageAtCursor dispatch 후 pages.size 가 3 미만이다 (성장 실패, " +
                "pages=${grownDocument.pages.size})"
        ).that(grownDocument.pages.size).isAtLeast(3)
        val newPageId = grownDocument.pages[1].id // P0B — page0(P0A) 와 원 page1 사이 삽입.
        val staleFallbackPageId = fixture.resetCursor.pageId // 원 page1 — stale 문서에서도 동일 id.

        // vacuous 매치 차단 — SplitPageAtCursor 의 자동 cursor 이동(P0B)을 명시적으로 되돌린다
        //   (클래스 KDoc "커서 vacuous 매치 차단" 참조). grownDocument(3페이지, 성장 반영본)를
        //   그대로 유지하고 cursor/selection 만 재설정한다.
        editorViewModel.setDocument(
            grownDocument,
            fixture.resetCursor,
            Selection.collapsed(fixture.resetCursor)
        )
        composeTestRule.waitForIdle()
        assertWithMessage(
            "전제 — cursor 리셋이 반영되지 않았다 (vacuous 매치 차단 실패)"
        ).that(editorViewModel.cursor.value.pageId).isEqualTo(staleFallbackPageId)

        // 탭 지점 — P0B 범위(`[PAGE_HEIGHT_PX, 2×PAGE_HEIGHT_PX)`) 안, pan 없이(offsetY=0 유지)
        //   화면에 이미 보이는 지점. content_y = PAGE_HEIGHT_PX + 5 — P0B 첫 줄 텍스트 높이 안
        //   (클래스 KDoc "오라클" 참조 — 라인 아래는 hitTestText 가 null 을 반환해 NoOp 이 된다).
        val tapContentY = PageNavigationGuardHarness.PAGE_HEIGHT_PX + 5f
        assertWithMessage(
            "전제 — 탭 지점(content_y=$tapContentY) 이 viewport 안(top-pinned, offsetY=0)에 없다 " +
                "(viewportHeight=${viewportRect.height})"
        ).that(tapContentY < viewportRect.height).isTrue()
        val tapRootY = viewportRect.top + tapContentY
        composeTestRule.onRoot().performTouchInput {
            click(Offset(touchX, tapRootY))
        }
        composeTestRule.waitForIdle()

        val observedCursorPageId = editorViewModel.cursor.value.pageId
        assertWithMessage(
            "DOCUNOTE-228 AC6 — 성장 페이지(P0B, id=${newPageId.raw}) 탭이 그 페이지에 커서를 " +
                "배치하지 못한다(stale document hit-test). 관측 cursor.pageId=" +
                "${observedCursorPageId.raw}, RED 시 관측되는 stale 귀속 page(원 page1, id=" +
                "${staleFallbackPageId.raw})"
        ).that(observedCursorPageId).isEqualTo(newPageId)
    }
}
