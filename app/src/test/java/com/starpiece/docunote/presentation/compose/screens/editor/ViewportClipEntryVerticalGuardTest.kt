package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.docunote.testing.compose.CLIP_EQUATION_TOLERANCE_PX
import com.starpiece.docunote.testing.compose.assertClipIntersectionEquation
import com.starpiece.docunote.testing.compose.assertClippedAreaIsPositive
import com.starpiece.docunote.testing.compose.assertViewportBoxMatchesRect
import com.starpiece.docunote.testing.compose.clippedBoundsInRoot
import com.starpiece.docunote.testing.compose.unclippedBoundsInRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 캔버스 콘텐츠가 자기 viewport rect 를 넘지 않는다는 불변식의 세로 축 회귀 가드 — 실
 * `EditorScreenHost` 조립(실 Koin + 실 패널/AppBar) 위에서 [PageNavigationGuardHarness] 를
 * 호출-only 로 승계한다(하네스 자체는 무변경).
 *
 * # 무엇을 재는가 — 교집합 등식
 *
 * [EditorCanvasTestTags.CONTENT_ANCHOR] 는 페이지 콘텐츠 origin 에 정합하는 노드다. 이 노드의
 * **clipped** bounds(조상 clip 을 반영해 교집합된 rect)가 **unclipped** bounds(같은 노드를 clip
 * 을 걷어내고 잰 전체 변형 rect)와 viewport rect 의 교집합과 같아야 한다:
 * `clipped == unclipped ∩ viewportRect`. 두 면 모두 같은 노드의 같은 `layoutInfo.coordinates`
 * 인스턴스에서 `localBoundingBoxOf(clipBounds=…)` 로 뜬다([clippedBoundsInRoot],
 * [unclippedBoundsInRoot]) — `SemanticsNode.boundsInRoot`(= `findCoordinatorToGetBounds()` 가
 * 고르는 **최외곽** coordinator 경유)는 이 조립에서 실측상 `layoutInfo.coordinates`(**최내곽**)와
 * 다른 좌표계를 참조해(예: attach 상태 차이로 인한 조기 `Rect.Zero` 반환, 또는 다른 조상 기준
 * 원점) 신뢰할 수 없다 — 두 면 모두 같은 최내곽 coordinator 인스턴스로 통일해 이 불일치를
 * 원천 차단한다.
 *
 * # 관측 범위 — 레이아웃 대리 관측
 *
 * 이 가드가 재는 것은 CONTENT_ANCHOR 의 clipped **layout bounds** 이며, 실제로 흰 용지를 그리는
 * 본문 Canvas 와 그림자 · 테두리를 그리는 페이지 chrome 레이어는 CONTENT_ANCHOR 의 형제 노드다. "패널을 덮는 화면이 실제로 잘려 그려진다"
 * 는 명제는 이 가드가 직접 관측하지 않으며, 공통 조상의 clip 면을 공유한다는 사실로만 연결된다 —
 * 래스터(픽셀) 효력의 1차 근거는 실기기 확인이다.
 *
 * # 목적 — 결선 판별이 아니라 실 조립 정합 감시
 *
 * 이 클래스는 outer Box 의 clip 결선 유무를 판별하지 않는다. 세로 축 결선 판별의 재현 절차와
 * 자동 증거는 직접 호스팅(clipping 조상 0) 위에서 도는 `ViewportClipFitFloorVerticalGuardTest`
 * KDoc 이 단독 소유한다. 이 클래스가 `EditorScreenHost` 전체 조립 위에서 감시하는 것은
 * **과도 절단**(이탈하지 않은 변까지 잘리는 회귀)과 **clip 면 드리프트**(호출자 padding 삽입 등
 * 으로 clip 면 자체가 옮겨가는 회귀)다.
 *
 * # 세로 축 clipping 조상 — 확정 사실 (실측)
 *
 * `EditorScreenHost` 전체 조립에서 CONTENT_ANCHOR 위쪽에 clip 하는 조상은 둘이다:
 *
 * 1. **내부** Scaffold(`EditorScreen` 내부)의 Material3 Surface — clip 면 (0,64)-(1280,1280).
 *    세로 선점의 주체이며 CONTENT_ANCHOR 의 clipped top(64)·bottom(1280) 을 그대로 만든다.
 * 2. **외곽** Scaffold(`EditorScreenHost` 최외곽)의 Surface — clip 면 (0,0)-(1280,1280),
 *    화면 전체.
 *
 * root LayoutNode 자신은 clip 하지 않는다(`isClipping=false`, 실측). 두 조상 clip 면의 하변이
 * 모두 1280 인 것은 우연이다 — 담지 변은 내부 Surface 의 clip 면이지 root 경계가 아니다.
 *
 * 위 clip 면 수치는 이 클래스의 `@Config` 측정 환경(`w1280dp-h1280dp-land-mdpi`, 전역
 * SDK, density 1.0) 기준이다 — bottom inset 이 있는 호스트에서는 두 clip 면의 하변이 갈린다. 축을
 * 가르는 구조(내부 Surface 가 세로를 선점한다)는 그대로이나 수치는 환경 산물이므로, qualifier
 * 를 바꾸면 clip 면부터 재실측한다.
 *
 * # 한정 사실 — 판별력 0 의 구조 (정본)
 *
 * 레이아웃 오라클의 판별력은 조상 clip 면이 측정 축에서 viewport 와 겹치지 않는 호스트에 한한다.
 * 이 클래스가 서는 full-assembly 세로 축은 viewport 세로 구간과 내부 Surface clip 면 세로 구간이
 * 기하적으로 항등이라, outer Box 의 clip 결선을 걷어내도 CONTENT_ANCHOR 의 clipped 값이 조금도
 * 바뀌지 않는다 — 이 클래스가 그 구조의 실증 사례다. ADR-0026 귀결(레이아웃 계층 오라클이
 * 판별력을 갖는다)의 해당 항은 이 사실에 비추어 호스트 조건부다.
 *
 * # 재현 절차 — 이 클래스가 아니라 `ViewportClipFitFloorVerticalGuardTest` 가 소유한다
 *
 * **명명 규약**: `ViewportClipFitFloor*`(가로·세로 쌍, 직접 호스팅) = 결선 판별 /
 * `ViewportClipEntry*`(본 클래스, full-assembly) = 실 조립 정합 감시. 두 접두어 모두 진입 상태
 * (fit-floor 진입 / 조립 진입)를 가리키는 어휘일 뿐 역할을 가르지 않으므로, 회귀 조사자는 위
 * 목적 절과 이 규약으로 역할을 분해한다.
 *
 * outer Box 의 `.clipToBounds()` 1행을 제거해도 이 클래스의 두 테스트는 GREEN 을 유지한다 — 내부
 * Surface clip 면의 세로 구간이 viewport 세로 구간(이 측정 환경에서 64..1280)과 같아 세로를 이미
 * 제한하므로, 교집합 등식이 결선과 무관하게 성립한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class ViewportClipEntryVerticalGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 진입 상태(추가 조작 0) — 하변 봉인. 진입은 첫 페이지를 세로 중앙에 둔다 — scale 1 에서
     * offsetY = (PAGE_HEIGHT_PX − viewportHeight)/2 (주축 clamp 밴드 `[−viewportHeight/2, …]` 안이라
     * clamp 비개입)이므로 상변은 viewport 상변보다 (viewportHeight − PAGE_HEIGHT_PX)/2 아래(viewport
     * 안)에 놓이고, 누적 높이(2700)가 그 아래로 viewport 를 넘어 하변만 이탈한다.
     *
     * 클래스 KDoc "세로 축 clipping 조상 — 확정 사실" 참조 — 내부 Surface clip 이 이미 하변을
     * viewportRect 하변으로 제한하므로, 이 테스트가 감시하는 것은 결선 유무가 아니라 과도 절단·
     * clip 면 드리프트다.
     *
     * 이 fixture 에서는 그와 **별개로** 하변이 담지 변이 될 수 없다 — `w1280dp-h1280dp` qualifier
     * 아래 실측 `viewportRect.bottom` 이 내부 Surface clip 면 하변(1280)과 정확히 일치해, 하변의
     * 절단이 viewport clip 때문인지 그 조상 clip 면 때문인지 구조적으로 구분되지 않는다(창 경계는
     * 경쟁 원인이 아니다 — root LayoutNode 는 clip 하지 않아 layout bounds 를 자르지 못한다).
     * qualifier 나 화면 구성을 바꾸면 이 판별 지위가 달라지므로 그때 재평가한다.
     */
    @Test
    fun `진입 상태 — 하변이 viewport 를 벗어나고 교집합 등식이 성립해야 한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        assertViewportBoxMatchesRect(
            composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX).fetchSemanticsNode(),
            viewportRect,
            "형제 노드 유도 viewportRect",
            CLIP_EQUATION_TOLERANCE_PX
        )

        val contentAnchor = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val unclipped = unclippedBoundsInRoot(contentAnchor)
        val clipped = clippedBoundsInRoot(contentAnchor)

        // 첫 페이지 세로 중앙 진입: 상변 = viewportTop + (viewportHeight − PAGE_HEIGHT_PX)/2 (viewport 안).
        val expectedEntryTop =
            viewportRect.top + (viewportRect.height - PageNavigationGuardHarness.PAGE_HEIGHT_PX) / 2f
        assertWithMessage(
            "전제 — 진입 상태의 상변이 첫 페이지 세로 중앙 배치 위치가 아니다. " +
                "실측 unclippedTop=${unclipped.top}, 기대=$expectedEntryTop, viewportRect.top=${viewportRect.top}"
        ).that(unclipped.top.toDouble()).isWithin(CLIP_EQUATION_TOLERANCE_PX).of(expectedEntryTop.toDouble())
        assertWithMessage(
            "전제 — 진입 상태의 상변이 viewport 안이 아니다(상변 이탈이면 이 leg 가 하변 단독 봉인이 아니다). " +
                "실측 unclippedTop=${unclipped.top}, viewportRect.top=${viewportRect.top}"
        ).that(unclipped.top.toDouble()).isGreaterThan(viewportRect.top.toDouble() + MIN_OVERFLOW_PX)
        assertWithMessage(
            "전제 — 진입 상태의 하변이 viewport 를 벗어나지 못했다(fixture 결함 — 누적 높이 부족). " +
                "실측 unclippedBottom=${unclipped.bottom}, viewportRect.bottom=${viewportRect.bottom}"
        ).that(unclipped.bottom.toDouble()).isGreaterThan(viewportRect.bottom.toDouble() + MIN_OVERFLOW_PX)
        assertClippedAreaIsPositive(clipped)

        assertClipIntersectionEquation(
            label = "진입 상태(하변)",
            clipped = clipped,
            unclipped = unclipped,
            viewportRect = viewportRect,
            tolerancePx = CLIP_EQUATION_TOLERANCE_PX
        )
    }

    /**
     * pageJump 상태(사이드바 2번째 항목 클릭) — 상변 봉인. pageJump 는 offsetY 전용 경로라 pan
     * 구동 없이 세로 이탈 상태를 조성한다. 클래스 KDoc "세로 축 clipping 조상 — 확정 사실" 참조 —
     * 내부 Surface clip 이 이미 상변을 viewportRect 상변으로 제한하므로, 이 테스트도 결선 유무가
     * 아니라 과도 절단·clip 면 드리프트를 감시한다.
     */
    @Test
    fun `pageJump 상태 — 상변이 viewport 를 벗어나고 교집합 등식이 성립해야 한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        assertViewportBoxMatchesRect(
            composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX).fetchSemanticsNode(),
            viewportRect,
            "형제 노드 유도 viewportRect",
            CLIP_EQUATION_TOLERANCE_PX
        )

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "2").performClick()
        composeTestRule.waitForIdle()

        val contentAnchor = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val unclipped = unclippedBoundsInRoot(contentAnchor)
        val clipped = clippedBoundsInRoot(contentAnchor)

        assertWithMessage(
            "전제 — pageJump 이후 상변이 viewport 상변을 벗어나지 못했다(점프 결선 결함 — 세로 축" +
                " 회귀 가드의 전제 붕괴). 실측 unclippedTop=${unclipped.top}, " +
                "viewportRect.top=${viewportRect.top}"
        ).that(unclipped.top.toDouble()).isLessThan(viewportRect.top.toDouble() - MIN_OVERFLOW_PX)
        assertClippedAreaIsPositive(clipped)

        assertClipIntersectionEquation(
            label = "pageJump 상태(상변)",
            clipped = clipped,
            unclipped = unclipped,
            viewportRect = viewportRect,
            tolerancePx = CLIP_EQUATION_TOLERANCE_PX
        )
    }

    private companion object {
        /** 이탈 전제 판별의 최소 초과량(px) — float 노이즈와 실제 이탈을 구분하는 여유. */
        private const val MIN_OVERFLOW_PX = 5.0
    }
}
