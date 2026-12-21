package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.compose.util.drawInvalidationIsolation
import com.starpiece.docunote.testing.compose.assertDrawInvalidationIsolationDetected
import com.starpiece.docunote.testing.compose.assertNoDrawInvalidationIsolation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 본 파일의 판별자 자가 생존 대조 레그가 호스팅하는 대조 노드의 태그 — 격리 원소를 실제로 부여한
 * 프로브다(프로덕션 노드가 아니다).
 */
private const val ISOLATION_PROBE_TAG = "caret_transition_isolation_probe_canvas"

/**
 * full-mount viewport 전이 후 caret 노드 재등장 예방 가드.
 *
 * # 예방 라벨 — 이번 회귀의 pre-fix RED 로 계상하지 않는다
 *
 * 본 가드가 관측하는 것은 caret [androidx.compose.foundation.Canvas] 노드(composition 존재)가
 * viewport culling 으로 사라졌다 되돌아오는지 **단독**이다 — "노드 미복귀" 계열 전용 예방 가드다.
 * 이번 회귀(노드는 계속 존재하되 draw layer 격리로 표시가 마지막 record 에 latch 되어 미표시되는
 * 기록-표시 단절 계열)는 본 가드가 원리적으로 관측 불가하다 — Robolectric 은 software draw 경로를
 * 실행하고 draw layer 격리(`GraphicsLayer` invalidate 의미론)를 재현하지 않으므로, 이 가드는
 * 격리 유무와 무관하게 항상 같은 결과를 낸다. **이번 회귀의 pre-fix RED 로 계상하지 않는다.**
 * 관측 축은 composition 노드 존재 단독이다.
 *
 * # fixture 선정 — 산술로 강제된다
 *
 * culling 은 버퍼 없는 순수 Y밴드 교차다([com.starpiece.docunote.presentation.rendering
 * .ViewportManager] 의 `viewportTopContent`/`viewportBottomContent` 교차 판정). scale=1.0 전제
 * (fitScale=1.0, [PageNavigationGuardHarness.assertFitScaleIsOne]) 아래 pan clamp 상한은
 * `cumulativeContentHeightPx − viewportHeightPx` 로 단순화되므로(center-pivot 보정항이 scale=1.0
 * 에서 0), page 0(`[0, PAGE_HEIGHT_PX)`)이 최대 pan 에서 가시 밴드 밖으로 완전히 밀려나려면
 *
 * ```
 * N × PAGE_HEIGHT_PX + (N − 1) × PAGE_GAP_PX − viewportHeightPx >= PAGE_HEIGHT_PX
 * ```
 *
 * 이 성립해야 한다. 하네스가 봉인하는 fitScale=1.0 전제(`viewportHeightPx × 0.92 >= PAGE_HEIGHT_PX`
 * → `viewportHeightPx >= 978.3px`)와 root 상한(1280px, `@Config` qualifiers `h1280dp`) 아래,
 * N=2([PageNavigationGuardHarness.buildGrowableDocument])는 `cumulative=1809.4488(간격 1 개 포함),
 * maxOffsetY <= 1809.4488 − 978.3 = 831.1 < 900` 이라 **원리적으로 도달 불가**다 — 이 문서로는 중간
 * 부재 단언이 통과할 수 없다. N=3([PageNavigationGuardHarness.buildStaticDocument])은
 * `cumulative=2718.8976(간격 2 개 포함), maxOffsetY = 2718.8976 − viewportHeightPx ∈ [1438.9, 1740.6] >= 900` 으로 여유 있게
 * 성립하고, cursor 는 [com.starpiece.docunote.application.viewmodel.EditorViewModel] 의
 * `initialCursor`(`pages.first()` 의 첫 단락, `charOffset = 0`)이므로 page 0(이탈 대상 페이지)에
 * 놓인다 — 이탈 페이지와 caret 소재 페이지가 일치한다.
 *
 * # 조립 실증 레그 (⓪) — 별도 단독 [Test]
 *
 * full-mount(실 `LayoutEngine` + 실 Koin 그래프)에서 caret 노드가 emit 되는 관측은 저장소 어디에도
 * 없었다(caret 은 이전까지 `mockk<LayoutEngine>` 직접 호스팅으로만 조립됐다). 실
 * `resolveCaretPosition` 이 null 을 반환하면 [com.starpiece.docunote.presentation.compose.screens
 * .EditorCanvas] 의 caller-side 게이트(`cursor != null && caretPosition != null`)가
 * [com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer] 호출 자체를 막아 노드
 * 자체가 없어 이 레그의 조립 자체가 불성립한다 — 이 레그를 전이 단언과 분리해, 조립 실패가 전이
 * 단언 설계와 뒤섞이지 않게 한다. **실패 시 단언을
 * 약화해 GREEN 을 만들지 않는다** — 실패하면 그대로 실패로 표면화하고 caret 조립 성립 조건을 별도
 * 확인한다.
 *
 * # caller-side modifier · 조상 체인 봉인 — 반전 가드와의 관측 창 차이
 *
 * [com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerIsolationAbsenceGuardTest]
 * 는 [com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer] 를 직접 호스팅하므로
 * 그 노드가 관측하는 modifier chain 은 호출측이 전달하는 기본 `Modifier` 다 —
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 가 실제로 주입하는
 * `Modifier.fillMaxSize().zIndex(3f)` 체인은 그 가드의 관측 창 밖이다. ⓪ 레그는
 * full-mount 라 그 프로덕션 modifier 를 그대로 통과하므로, 여기서 caret 노드에 격리 원소 부재를
 * 함께 단언해 caller-side 주입 구간까지 봉인 범위를 닫는다.
 *
 * 이때 "호출측 chain 을 실제로 보고 있다"는 사실 자체를 양성으로 단언한다 — 호출측만이 붙이는
 * 표식 원소(`zIndex(3f)` 유래. `fillMaxSize()` 는 [com.starpiece.docunote.presentation.compose
 * .screens.layers.CursorLayer] 자신도 붙이므로 호출측 고유 표식이 아니다)가 관측 창에 실려 있어야
 * 한다. 호출측 modifier 전달이 끊기면(caller 가 인자를 빼거나 피호출부가 파라미터 `modifier` 를
 * 흘리지 않는 회귀) 격리 부재 단언은 여전히 GREEN 인 채 봉인 범위만 조용히 caller chain 밖으로
 * 축소되는데, 이 표식 단언이 그 축소를 RED 로 표면화한다.
 *
 * caret 의 구조적 조상 중 **layer 를 설계상 보유하지 않는** Box 에도 격리 원소 부재를 함께
 * 단언한다 — [EditorCanvasTestTags.CONTENT_ANCHOR](caret 을 포함한 **오버레이** 시각 Layer 의
 * 부모. 본문 렌더 Canvas([EditorCanvasTestTags.CONTENT_CANVAS])는 이 Box 의 자식이 아니라
 * sibling 이며, 격리를 보유하는 주체는 그 sibling 쪽이다 — 소비처 단독 배치) 한 곳이다.
 *
 * # 봉인 경계는 CONTENT_ANCHOR 까지 — 그 위의 조상은 layer 보유가 설계다
 *
 * CONTENT_ANCHOR 보다 위의 조상 두 곳은 layer 를 **정당하게 소유하는 자리**다.
 *
 * - inner Box([EditorCanvasTestTags.GRAPHICS_LAYER_BOX]) — zoom·pan 공유 transform 의 소유
 *   지점. 변환은 배치 단계에서 명시 `GraphicsLayer` 에 실려 modifier 원소가 아니므로 family 판별식이
 *   보지 못한다 — 부재 단언은 layer 가 있어도 통과해 아무것도 증명하지 않는다(그 layer 의 속성 ·
 *   clip 은 `ContentTransformLayerSealTest`, 정변환 정합은 노드 좌표 단언이 전담한다).
 * - outer Box([EditorCanvasTestTags.VIEWPORT_BOX]) — viewport 경계 클리핑의 소유 지점
 *   (ADR-0026 — 클리핑은 Editor 합성층이 소유한다). 클리핑은 `clipToBounds()` =
 *   `graphicsLayer(clip = true)` 로 구현되므로 family 판별식이 이를 격리 원소와 **동일하게**
 *   검출한다(그 검출 사실 자체는
 *   [com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerIsolationAbsenceGuardTest]
 *   의 clip 프로브 레그가 양성으로 증명한다).
 *
 * 그래서 이 두 조상에 "격리 원소 부재" 를 단언하는 것은 유지 가능한 불변식이 아니다 — 거기 있는
 * layer 는 회귀의 표면이 아니라 설계가 요구한 layer 이기 때문이다. 조상 layer 는 latch 표면이
 * 아니라 **재기록 수신면**이다: caret 의 draw 무효화는 가장 가까운 조상 layer 로 버블해 그 layer
 * 를 재기록시킨다(설계 문면 — `EditorCanvas.kt` 안 Canvas 블록 주석, renderer Spec §17 ADR-0028
 * 행). 노드 자신의 재기록이 자신의 layer 안에서 멈추는 지점, 즉 **caret 노드 자신**이 latch 가
 * 문제되는 곳이며, 그래서 caret 노드와 (layer 를 설계상 보유하지 않는) CONTENT_ANCHOR 두 곳만
 * family 전체 금지로 봉인한다.
 *
 * VIEWPORT_BOX 에 부재 단언을 두면 클리핑 layer(전 필드 identity 에 `clip` 만 true 인
 * `GraphicsLayerElement`)를 격리 재부여로 오검출한다 — 단언이 잡는 것이 회귀가 아니라 설계이므로
 * 유지 가능한 불변식이 아니고, 그래서 이 레그의 대상이 아니다. 대신 **판별식은 완화하지
 * 않는다** — caret 노드와 CONTENT_ANCHOR 의 금지는 목적(격리 / 클리핑 / 그림자)을 불문한 family
 * 전체 금지 그대로다. 경계를 조상 노드 선택으로 긋고 판별식을 목적별로 헐겁게 만들지 않는 것이
 * 이 설계의 요지다 — 목적은 modifier chain 관측으로 판별되지 않는다.
 *
 * # 판별식은 파일 로컬 복제가 아니다 (SSoT) + 자가 생존 대조 레그
 *
 * 격리 판별식과 부재 단언은
 * [com.starpiece.docunote.testing.compose.isDrawInvalidationIsolationElement] /
 * [com.starpiece.docunote.testing.compose.assertNoDrawInvalidationIsolation] 단일 정의처를 쓴다 —
 * 파일 로컬 복제는 정본만 갱신되는 순간 여기의 **음성** 단언을 조용히 항상-GREEN 으로 만든다
 * (음성 단언은 판별자가 죽어도 실패하지 않아 표류가 자기 신고되지 않는다).
 *
 * 정의처를 공유해도 판별자 사망(Compose 상향에 따른 원소 클래스 개명)은 두 소비 가드를 동시에
 * 무력화하므로, 본 파일도 **같은 실행 안**에 양성 대조 레그를 하나 보유한다 — 격리를 실제로
 * 부여한 프로브 노드에서 같은 판별식이 검출함을 확인한다. 다른 파일(반전 가드)의 GREEN 에 판별자
 * 생존을 암묵 의존하면, 그 파일이 실행되지 않는 부분 실행에서 증명이 통째로 사라진다.
 *
 * # 판별력 확인 절차 (기존 두 격리 가드와 동일 규약)
 *
 * 복귀 swipe(단계 ③ 구동)를 제거하면 최종 `assertExists` 가 RED 여야 한다 — GREEN 이면 본 가드는
 * 노드 복귀를 실제로 보고 있지 않다(중간 부재 단언은 *전이 발생*만 실증할 뿐, 최종 단언이
 * *미복귀*를 잡는지는 증명하지 않는다).
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class CaretViewportTransitionRemountGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `⓪ full-mount 에서 caret 노드가 emit 된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)

        PageNavigationGuardHarness.hostEditor(composeTestRule)

        // IME 세션 프렐류드(editor Spec §18.8) — 진입 직후 세션이 비활성이면 caret 이
        //   렌더되지 않는다. 페이지 안 실 tap 으로 활성화해 본 가드의 관측 대상(caret 노드
        //   재등장)을 세션 축과 분리한다.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()

        // caller chain 관측 실증 — 호출측(EditorCanvas)만이 붙이는 표식 원소(zIndex(3f) 유래)가
        //   관측 창에 실려 있어야 아래 격리 부재 단언이 "프로덕션 호출측 chain 을 본" 것이 된다.
        //   fillMaxSize 는 CursorLayer 자신도 붙이므로 표식으로 쓰지 않는다.
        val caretModifierNames = composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS)
            .fetchSemanticsNode().layoutInfo.getModifierInfo()
            .map { it.modifier.javaClass.simpleName }
        assertWithMessage(
            "caret 노드의 관측 창에 호출측 표식 원소(zIndex)가 없다 — 호출측 modifier 전달이 " +
                "끊겨 아래 격리 부재 단언의 봉인 범위가 caller chain 밖으로 축소됐다" +
                "(관측 원소: $caretModifierNames)"
        ).that(caretModifierNames.any { it.endsWith("ZIndexElement") }).isTrue()

        // caller-side 봉인 — EditorCanvas 가 실제로 주입하는 modifier chain
        //   (Modifier.fillMaxSize().zIndex(3f)) 을 그대로 통과하는 full-mount 노드에서 격리
        //   원소 부재를 재확인한다.
        composeTestRule.assertNoDrawInvalidationIsolation(
            tag = CursorLayerTestTags.CARET_CANVAS,
            subjectDescription = "caret Canvas(프로덕션 호출측 modifier chain)"
        )

        // 조상 체인 봉인 — caret 을 포함한 오버레이 시각 Layer 의 부모 Box 에 격리 원소가 없어야
        //   caret 이 상위에서 우회 latch 되지 않는다(본문 렌더 Canvas 는 이 Box 의 자식이 아니라
        //   sibling — 격리 보유 주체는 그쪽이다). 봉인 경계는 이 Box 까지다 — 그 위의 inner
        //   Box(공유 transform)와 outer VIEWPORT_BOX(viewport 클리핑, ADR-0026)는 설계상 자신의
        //   layer 를 보유하므로 부재 단언의 대상이 아니다(KDoc "봉인 경계" 절).
        composeTestRule.assertNoDrawInvalidationIsolation(
            tag = EditorCanvasTestTags.CONTENT_ANCHOR,
            subjectDescription = "caret 조상 Box(CONTENT_ANCHOR)"
        )
    }

    @Test
    fun `판별자 자가 생존 대조 — 격리를 부여한 프로브에서 검출된다`() {
        // 음성 단언(격리 원소 없음)은 판별자가 죽어도 항상 GREEN 이므로, 같은 실행 안에서 판별자
        //   생존을 양성으로 증명한다. 프로덕션 조립(full-mount)이 필요 없는 순수 판별자 레그다.
        composeTestRule.setContent {
            Canvas(
                modifier = Modifier
                    .size(1.dp)
                    .testTag(ISOLATION_PROBE_TAG)
                    .drawInvalidationIsolation()
            ) { /* no-op — 판별자 검출 여부만 확인, draw 본체 불요 */ }
        }
        composeTestRule.waitForIdle()

        composeTestRule.assertDrawInvalidationIsolationDetected(
            tag = ISOLATION_PROBE_TAG,
            subjectDescription = "대조 프로브 Canvas"
        )
    }

    @Test
    fun `caret 이 viewport 이탈 후 pan 복귀로 재등장한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)

        PageNavigationGuardHarness.hostEditor(composeTestRule)

        // IME 세션 프렐류드(editor Spec §18.8) — 진입 직후 세션이 비활성이면 caret 이
        //   렌더되지 않는다. 페이지 안 실 tap 으로 활성화해 본 가드의 관측 대상(culling 에 의한
        //   caret 이탈·재등장)을 세션 축과 분리한다.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        // 준비 pan — pointerInput coroutine 을 gesture 로 가동한다
        //   (DocumentGrowthPanGuardTest KDoc "첫 pan 이 필수인 이유" 동형 규약 — 작은 이동으로 충분).
        run {
            val vr = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
            val tx = vr.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
            composeTestRule.onRoot().performTouchInput {
                swipe(start = Offset(tx, vr.top + 100f), end = Offset(tx, vr.top + 50f), durationMillis = 100)
            }
            composeTestRule.waitForIdle()
        }

        // ① 초기 상태 + 기하 전제 단언 — culling 성립 조건을 프로덕션 clamp 함수 호출 없이
        //   실측 viewportRect 로 먼저 검증한다. fixture·@Config 가 표류하면 이 단언이 먼저
        //   실패해야 한다("도달 불가" != "전이 미발생").
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX + 2 * PageNavigationGuardHarness.PAGE_GAP_PX
        assertWithMessage(
            "전제 — page 0 이 최대 pan 에서도 가시 밴드를 완전히 벗어날 수 없다 " +
                "(cumulative=$cumulativeHeightPx, viewportHeight=${viewportRect.height}, " +
                "필요 조건: pan 상한 cumulative − viewportHeight/2 >= ${PageNavigationGuardHarness.PAGE_HEIGHT_PX})"
        ).that((cumulativeHeightPx - viewportRect.height / 2f).toDouble())
            .isAtLeast(PageNavigationGuardHarness.PAGE_HEIGHT_PX.toDouble())
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()

        // ② 이탈 — 대형 up-swipe (clamp 흡수 규약, touch x 는 content 폭 안 —
        //   DocumentGrowthPanGuardTest KDoc "터치 hit-test 영역" 동형).
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val departStart = Offset(touchX, viewportRect.top + viewportRect.height - 20f)
        val departEnd = Offset(touchX, departStart.y - (cumulativeHeightPx + viewportRect.height))
        composeTestRule.onRoot().performTouchInput {
            swipe(start = departStart, end = departEnd, durationMillis = 300)
        }
        composeTestRule.waitForIdle()

        // 중간 부재 단언 — culling 발화 실증 (본 가드의 비-vacuous 조건).
        assertWithMessage("전제 — 대형 up-swipe 이후에도 caret 노드가 가시 밴드에 남아 있다(culling 미발화)")
            .that(
                composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS)
                    .fetchSemanticsNodes()
            ).isEmpty()

        // ③ 복귀 — 동량 down-swipe (탭 금지 — tap→MoveCursor 라우팅으로 cursor 가 바뀌면
        //   구동자 리셋이 섞여 관측이 오염된다. swipe 는 pan 전용). down 지점(returnStart)은
        //   EditorInputLayer 의 hit-test 영역(content 영역, origin = viewport 좌상단, 세로
        //   min(cumulative, viewportHeight) — pan 으로 이동하지 않는 화면 고정 영역) **안**이어야
        //   한다 — departEnd 는 그 영역 밖(대형 이탈 swipe 의 종점)이라 down 지점으로 쓸 수 없다
        //   (한 번 down 이 잡히면 이후 move 는 좌표가 영역 밖이어도 같은 핸들러가 계속 수신하므로
        //   종점 좌표 자체는 영역 밖이어도 무방하다).
        val returnStart = Offset(touchX, viewportRect.top + 20f)
        val returnEnd = Offset(touchX, returnStart.y + (cumulativeHeightPx + viewportRect.height))
        composeTestRule.onRoot().performTouchInput {
            swipe(start = returnStart, end = returnEnd, durationMillis = 300)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
    }
}
