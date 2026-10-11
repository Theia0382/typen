package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 T4 — 페이지 구조 변경(구조 축소) 후 탭 → 커서 배치 회귀 가드 (AC6).
 *
 * # 구동기 재배선 — split/merge 축과 독립된 명령으로 교체
 *
 * `Cursor` 는 페이지 정체를 보유하지 않으므로(논리 위치는 paragraphId / charOffset), 오라클을
 * `cursor` 의 표시 페이지 대신 `paragraphId` 소유 관계로 재작성한다. 원래 구동기
 * `EditorCommand.SplitPageAtCursor` 는 split/merge 명령 축 자체가 정리 대상이라 dispatch
 * 도달 경로가 앞으로 사라질 수 있으므로, 이 가드가 검증하는 "탭 → 커서 귀속" staleness 결함
 * 계급을 split/merge 와 완전히 독립된 [EditorCommand.DeletePage] 로 재현하도록 함께 재배선한다.
 *
 * # 강등 사유 및 대체 가드 처분 (§2.9 T4 규율 승계)
 *
 * `pinch-out`(scale 축소) 주입 대신 **필수 대체 가드 (a)** 를 세운다 — Robolectric 에서 pinch
 * 이벤트 합성은 1-finger pan 보다 더 불확실하다(1-finger pan 조차 hit-test 영역이 outer viewport
 * 전체가 아니라 content 폭으로 제한됨을 [DocumentGrowthPanGuardTest] 가 확인했다).
 *
 * **(a) 설계가 pan-block 오라클과 뒤섞이지 않도록 대상을 초기 fit 배치(첫 page 세로 중앙)만으로
 * 일부가 화면에 들어오는 앞쪽 페이지로 둔다** — [PageNavigationGuardHarness.buildFrontDeleteShrinkableDocument]
 * 로 3-페이지 문서 `[page0, victim, page1]` 을 구성해, `victim` 삭제 후 `page1` 이 슬라이드해
 * 오는 위치(`[PAGE_HEIGHT_PX, 2×PAGE_HEIGHT_PX)`)의 위쪽 일부가 pan 없이 이미 화면 안에 들어오게 한다.
 *
 * **(b) provider 형 `resolveHit`/`dispatchTapAtContentPixel` 단위 가드**는
 * [ProviderFreshnessUnitGuardTest] 가 담당한다 — 이 real-node 가드가 재는 "탭 → 커서 귀속"
 * 사슬 전체와 달리, provider 를 지역 변수로 고정하는 회귀(§2.2.3 (b) 금지형)만 순수 단위로
 * 분리해 봉인한다.
 *
 * # 무엇을 재는가
 *
 * 3페이지 문서(`page0` = 1 단락 `P0A`, `victim` = 1 단락, `page1` = 1 단락 `P1A`) 를 부팅한다.
 * 커서를 `victim` 의 문단에 두고 `victim` 을 실은 [EditorCommand.DeletePage] 를 dispatch 하면 `victim` 이
 * 무자식 단순 제거로 삭제되고 `page1` 이 그 id 를 그대로 유지한 채 `victim` 이 있던 content
 * 범위로 슬라이드한다. 초기 fit 배치(첫 page 세로 중앙)만으로 그 범위의 위쪽 일부가 이미 화면
 * 안에 들어오므로 pan 없이 그 범위를 탭한다. 탭이 `dispatchTapAtContentPixel` 를
 * 거쳐 `EditorCommand.MoveCursor` 를 dispatch 하므로, `editorViewModel.cursor` 의
 * `paragraphId` 로 판정한다(소유 페이지는 [findOwningPermanentPage] 소비 시점 산출 — ADR-0031,
 * ADR-0037).
 *
 * pre-fix 에서는 탭이 STALE 3페이지 `document`(`victim` 이 아직 존재하는 축소 전 버전)로
 * hit-test 되어, `contentPixelToPageLocalEMU` 의 band-search 가 STALE 문서의 `victim`(범위
 * `[PAGE_HEIGHT_PX, 2×PAGE_HEIGHT_PX)`, 삭제 전이므로 아직 유효)로 매핑한다 — 이 `pageId` 를
 * 실은 (fresh) `document` 로 `hitTestText` 를 재조회하면 `victim` 은 이미 삭제돼 존재하지
 * 않으므로 매핑이 실패해 `NoOp` 로 귀결된다. 즉 탭이 아무 효과도 내지 못하고 cursor 가 리셋값에
 * 고착되는 결함이다("`victim` 을 가리키던 stale hit" → `NoOp`, "page1" 로는 결코 착지 못함).
 *
 * # 커서 vacuous 매치 차단
 *
 * `DeletePage` 자체가(editor Spec §8.7) 삭제 직후 cursor 를 승계 페이지(`page1`)로 **자동
 * 이동**시킨다. 이 자동 이동을 그대로 두면, 탭이 아무 dispatch 도 하지 못해도(hit=null 등)
 * cursor 가 우연히 `page1` 의 문단과 같아 보여 **탭이 성공한 것처럼 오판**하는 vacuous
 * 오라클이 된다. 이 클래스는 삭제 직후 cursor 를 `page0`(축소와 무관한 고정 anchor)로 명시
 * 리셋한 뒤 탭하여, 최종 cursor 가 오직 탭의 dispatch 결과로만 결정되게 한다.
 *
 * # 오라클 — 손계산 리터럴 (R8)
 *
 * 탭 content 좌표(`PAGE_HEIGHT_PX + 50`) 리터럴을 실측 CONTENT_ANCHOR root Y(문서 content 원점의
 * 화면 위치 — scale 1)에 더해 화면 좌표로 옮긴다 — production 함수를 호출해 기대값을 산출하지
 * 않는다. `+50` 은 `page1` 의 실제 텍스트
 * 라인 높이(11pt 기본 폰트 첫 줄 높이)를 초과하는 오프셋이다 — DOCUNOTE-256 Stage 3 이전에는
 * `LayoutEngineImpl.hitTestText` 가 contentArea 안이라도 모든 paragraph 라인 아래면 null 을
 * 반환해(라인 아래 클램프 없음) `resolveCursorAtPoint` 가 null → `MoveCursor` 가 NoOp 이 되어
 * cursor 가 안 바뀐 채 유지되었다(증상 2 — false-RED 가 아니라 그 자체가 DOCUNOTE-256 T13 이
 * 봉인하는 결함). Stage 3 의 hitTestText 라인 아래 clamp(§2.3, UDQ-1=B — contentArea 전역)가
 * 도입된 뒤로는 `+50` 도 `page1` 의 마지막(유일한) 표시 line 으로 clamp 되어 정상 착지한다.
 *
 * # pre-fix RED 재현 절차 (DP8)
 *
 * `EditorCanvas.kt` 의 `documentProvider = { currentDocument }`([androidx.compose.runtime.rememberUpdatedState]
 * 역참조) 결선을 `documentProvider = { document }`(composable 파라미터 직접 캡처 — §2.2.3 (c)
 * 금지형)로 되돌리면 이 클래스가 RED 로 재현된다. stale 이 성립하는 기전(pointerInput handler
 * coroutine 의 지연 기동 + key 불변 시 미재시작)은 [DocumentGrowthPanGuardTest] 클래스 KDoc
 * "원인" 절이 bytecode 실측 근거와 함께 규정한다.
 *
 * @see DocumentGrowthPanGuardTest
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class GrowthPageTapCursorGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `페이지 삭제(victim shrink) 후 슬라이드해온 페이지(page1) 탭이 그 페이지에 커서를 배치한다`() {
        val fixture = PageNavigationGuardHarness.buildFrontDeleteShrinkableDocument()
        PageNavigationGuardHarness.startTestKoin(fixture.document)

        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        // 좌우 회색은 세션 종료 tap 이므로(editor Spec §18.8), 페이지 안 tap 좌표는 viewportRect 가 아니라
        //   실측 페이지 사각형 좌변(contentAnchorRootX)을 기준으로 앵커한다.
        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f

        // 준비 gesture — pointerInput coroutine 가동([DocumentGrowthPanGuardTest] 클래스 KDoc
        //   "첫 pan 이 필수인 이유" 동형 사유). 아래로(양의 dy) 소폭 이동 — 주축 clamp 밴드
        //   [−viewportHeight/2, …] 가 초기 배치(첫 page 세로 중앙) 아래로도 여유를 두므로 offsetY 가
        //   소폭 줄어든다. 그 이동량은 touch slop 에 의존하므로 아래 탭 좌표는 실측 content 원점에
        //   앵커한다.
        composeTestRule.onRoot().performTouchInput {
            swipe(start = Offset(touchX, viewportRect.top + 50f), end = Offset(touchX, viewportRect.top + 70f), durationMillis = 100)
        }
        composeTestRule.waitForIdle()

        // 축소 구동 — victim 삭제(fallback B — DeletePage).
        editorViewModel.setDocument(
            fixture.document,
            fixture.victimCursor,
            Selection.collapsed(fixture.victimCursor)
        )
        editorViewModel.dispatch(EditorCommand.DeletePage(fixture.document.pages[1].id))
        composeTestRule.waitForIdle()

        val shrunkDocument = editorViewModel.document.value
        assertWithMessage(
            "전제 — DeletePage dispatch 후 pages.size 가 2 가 아니다 (축소 실패, " +
                "pages=${shrunkDocument.pages.size})"
        ).that(shrunkDocument.pages.size).isEqualTo(2)
        val page1Id = shrunkDocument.pages[1].id // victim 삭제 후 page1 이 그 id 를 승계한 슬롯.
        val page1ParagraphId = (shrunkDocument.pages[1] as PermanentPage).flow.paragraphs.first().id

        // vacuous 매치 차단 — DeletePage 의 자동 cursor 이동(page1)을 명시적으로 되돌린다
        //   (클래스 KDoc "커서 vacuous 매치 차단" 참조). shrunkDocument(2페이지, 축소 반영본)를
        //   그대로 유지하고 cursor/selection 만 재설정한다.
        editorViewModel.setDocument(
            shrunkDocument,
            fixture.resetCursor,
            Selection.collapsed(fixture.resetCursor)
        )
        composeTestRule.waitForIdle()
        assertWithMessage(
            "전제 — cursor 리셋이 반영되지 않았다 (vacuous 매치 차단 실패)"
        ).that(editorViewModel.cursor.value.paragraphId).isEqualTo(fixture.resetCursor.paragraphId)

        // 탭 지점 — page1 범위(`[PAGE_HEIGHT_PX, 2×PAGE_HEIGHT_PX)`) 안, pan 없이 화면에 이미 보이는
        //   지점. content_y = PAGE_HEIGHT_PX + 50 — page1 첫 줄 텍스트 높이를 초과하는 라인 아래
        //   지점(라인 아래 탭은 page1 의 마지막 표시 line 으로 clamp 되어 착지한다). scale 1 이라
        //   화면 Y = CONTENT_ANCHOR root Y(content 원점) + content_y.
        val tapContentY = PageNavigationGuardHarness.PAGE_HEIGHT_PX + 50f
        val contentOriginRootY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val tapRootY = contentOriginRootY + tapContentY
        assertWithMessage(
            "전제 — 탭 지점(content_y=$tapContentY, root Y=$tapRootY) 이 viewport " +
                "[${viewportRect.top}, ${viewportRect.bottom}] 안에 없다(content 원점 root Y=$contentOriginRootY)"
        ).that(tapRootY > viewportRect.top && tapRootY < viewportRect.bottom).isTrue()
        composeTestRule.onRoot().performTouchInput {
            click(Offset(touchX, tapRootY))
        }
        composeTestRule.waitForIdle()

        val observedCursor = editorViewModel.cursor.value
        val observedOwnerPageId = editorViewModel.document.value
            .findOwningPermanentPage(observedCursor.paragraphId)?.first?.id
        assertWithMessage(
            "DOCUNOTE-228 AC6 — 슬라이드해온 페이지(page1, id=${page1Id.raw}) 탭이 그 페이지에 " +
                "커서를 배치하지 못한다(stale document hit-test). 관측 cursor.paragraphId=" +
                "${observedCursor.paragraphId.raw}(소유 page=${observedOwnerPageId?.raw}), RED " +
                "시에는 이 탭이 NoOp 로 귀결돼 cursor 가 리셋값(page0)에 고착된다"
        ).that(observedCursor.paragraphId).isEqualTo(page1ParagraphId)
    }
}
