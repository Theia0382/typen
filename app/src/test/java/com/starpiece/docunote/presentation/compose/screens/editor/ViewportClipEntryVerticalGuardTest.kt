package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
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
 * 이 가드가 재는 것은 CONTENT_ANCHOR 의 clipped **layout bounds** 이며, 실제로 흰 용지·그림자를
 * 그리는 본문 Canvas 는 CONTENT_ANCHOR 의 형제 노드다. "패널을 덮는 화면이 실제로 잘려 그려진다"
 * 는 명제는 이 가드가 직접 관측하지 않으며, 공통 조상의 clip 면을 공유한다는 사실로만 연결된다 —
 * 래스터(픽셀) 효력의 1차 근거는 실기기 확인이다.
 *
 * # 세로 축의 실측 한계 — 두 케이스 모두 결선과 무관하게 등식이 성립한다
 *
 * `EditorScreenHost` 전체 조립에는 CONTENT_ANCHOR 위쪽 조상 어딘가(outer Box 자신이 아닌, Row/
 * Scaffold 층)에 outer Box 의 clip 결선과 **무관하게** 이미 CONTENT_ANCHOR 를 세로로만
 * `(viewport 상변, root 하변)` 범위로 제한하는 clip 면이 실측된다 — outer Box 자신의
 * `boundsInRoot`/`getModifierInfo()` 에는 아무 clip 원소가 없는데도 CONTENT_ANCHOR 의 clipped
 * top/bottom 이 이미 viewportRect 의 top/bottom 과 일치한다(가로는 이 조상의 clip 폭이 root 전체
 * 폭이라 이 표준 fixture 처럼 콘텐츠가 viewport 보다 좁을 때는 무관하게 통과한다). 그 결과 두
 * 테스트 모두 교집합 등식이 **결선 전에도 이미 성립**해, 이 가드는 outer Box 의 clip 결선 유무를
 * 판별하지 못한다 — 가로 축(직접 호스팅, [PageNavigationGuardHarness] 밖의 다른 클래스)이 결선
 * 판별의 1차 증거를 담당한다. 이 클래스는 결선 후에도 값이 바뀌지 않는 회귀 가드로 남는다
 * (등식이 유지되는지 감시).
 *
 * # 재현 절차 — 이 클래스에는 적용되지 않는다
 *
 * 결선 가드의 표준 재현 절차("outer Box 의 `clipToBounds()` 1행 제거 → 재실행 → 실측 FAIL,
 * `git diff -- app/src/main` 이 그 1행만")는 이 클래스에서 **성립하지 않는다** — 위 실측 한계대로
 * 그 1행을 제거해도 두 테스트는 GREEN 을 유지한다(조상 clip 이 이미 세로를 제한한다). 결선 판별의
 * 재현 절차는 가로 축 가드(`ViewportClipFitFloorHorizontalGuardTest`)의 KDoc 이 소유한다. 이
 * 클래스가 검출하는 회귀는 결선 제거가 아니라 **과도 절단**(이탈하지 않은 변까지 잘림)과 clip 면
 * 드리프트(호출자 padding 삽입 등)다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ViewportClipEntryVerticalGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 진입 상태(추가 조작 0) — 하변 봉인. 표준 3-페이지 fixture 는 누적 높이가 viewport 높이를
     * 넘고, 진입 offsetY 는 첫 페이지 세로중앙 산출값이 `[0, cumulative-viewport]` 범위로
     * clamp 되어 0 이 된다 — 상변은 viewport 상변과 경계 일치, 하변만 이탈한다.
     *
     * 클래스 KDoc "세로 축의 실측 한계" 참조 — outer Box 결선과 무관한 조상 clip 이 이미
     * 하변을 viewportRect 하변으로 제한해, 이 테스트는 결선 전에도 등식이 성립한다(회귀 감시용).
     *
     * 이 fixture 에서는 그와 **별개로** 하변이 담지 변이 될 수 없다 — `w1280dp-h1280dp` qualifier
     * 아래 실측 `viewportRect.bottom` 이 root 하변(1280)과 정확히 일치해, 하변의 절단이 viewport
     * clip 때문인지 창 경계 때문인지 구조적으로 구분되지 않는다. qualifier 나 화면 구성을 바꾸면
     * 이 판별 지위가 달라지므로 그때 재평가한다.
     */
    @Test
    fun `진입 상태 — 하변이 viewport 를 벗어나고 교집합 등식이 성립해야 한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        assertViewportBoxMatchesMeasuredRect(viewportRect)

        val contentAnchor = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val unclipped = unclippedBoundsInRoot(contentAnchor)
        val clipped = clippedBoundsInRoot(contentAnchor)

        assertWithMessage(
            "전제 — 진입 상태의 상변이 viewport 상변과 일치하지 않는다(offsetY=0 미도달). " +
                "실측 unclippedTop=${unclipped.top}, 기대 viewportRect.top=${viewportRect.top}"
        ).that(unclipped.top.toDouble()).isWithin(TOLERANCE_PX).of(viewportRect.top.toDouble())
        assertWithMessage(
            "전제 — 진입 상태의 하변이 viewport 를 벗어나지 못했다(fixture 결함 — 누적 높이 부족). " +
                "실측 unclippedBottom=${unclipped.bottom}, viewportRect.bottom=${viewportRect.bottom}"
        ).that(unclipped.bottom.toDouble()).isGreaterThan(viewportRect.bottom.toDouble() + MIN_OVERFLOW_PX)
        assertClippedAreaIsPositive(clipped)

        assertClipIntersectionEquation(
            label = "진입 상태(하변)",
            clipped = clipped,
            unclipped = unclipped,
            viewportRect = viewportRect
        )
    }

    /**
     * pageJump 상태(사이드바 2번째 항목 클릭) — 상변 봉인. pageJump 는 offsetY 전용 경로라 pan
     * 구동 없이 세로 이탈 상태를 조성한다. 클래스 KDoc "세로 축의 실측 한계" 참조 — outer Box
     * 결선과 무관한 조상 clip 이 이미 상변을 viewportRect 상변으로 제한해, 이 테스트도 결선 전에
     * 등식이 성립한다(회귀 감시용).
     */
    @Test
    fun `pageJump 상태 — 상변이 viewport 를 벗어나고 교집합 등식이 성립해야 한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        assertViewportBoxMatchesMeasuredRect(viewportRect)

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
            viewportRect = viewportRect
        )
    }

    /**
     * clip 면 소유 노드([EditorCanvasTestTags.VIEWPORT_BOX])의 실측 rect 가
     * [PageNavigationGuardHarness.measureViewportRect] 가 형제 노드에서 유도한 [viewportRect] 와
     * 같다는 전제를 봉인한다 — 다르면 이 가드가 엉뚱한 rect 를 기준으로 clip 여부를 판별하게 된다.
     * 노드 자신의 clip 은 자기 bounds 에 무영향이므로(자기 자신과의 교집합은 항등) `boundsInRoot`
     * 값은 결선 전후 불변이다.
     */
    private fun assertViewportBoxMatchesMeasuredRect(viewportRect: Rect) {
        val viewportBoxNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
            .fetchSemanticsNode()
        val viewportBoxBounds = unclippedBoundsInRoot(viewportBoxNode)
        assertWithMessage(
            "전제 — VIEWPORT_BOX 실측 rect 가 형제 노드 유도 viewportRect 와 다르다. " +
                "VIEWPORT_BOX=$viewportBoxBounds, viewportRect=$viewportRect"
        ).that(rectsWithinTolerance(viewportBoxBounds, viewportRect, TOLERANCE_PX)).isTrue()
    }

    private companion object {
        /** 등식 판별 허용 오차(px) — 실 조립의 layout 반올림 여유. */
        private const val TOLERANCE_PX = 1.5

        /** 이탈 전제 판별의 최소 초과량(px) — float 노이즈와 실제 이탈을 구분하는 여유. */
        private const val MIN_OVERFLOW_PX = 5.0

        /**
         * 전제 — clipped 면적이 0 보다 크다. `localBoundingBoxOf` 가 노드 미부착 등으로
         * [Rect.Zero] 를 조기 반환하면 교집합 등식도 함께 RED 로 떨어지는데(fail-safe 방향),
         * 그 RED 가 "clip 미결선" 인지 "측정 경로 붕괴" 인지 구분되지 않는다. 전제를 판별 등식과
         * 분리해 두 실패 모드를 육안으로 가른다.
         */
        private fun assertClippedAreaIsPositive(clipped: Rect) {
            assertWithMessage(
                "전제 붕괴(측정 경로) — clipped 면적이 0 이다(localBoundingBoxOf 조기 반환 의심). " +
                    "clipped=$clipped"
            ).that(clipped.width > 0f && clipped.height > 0f).isTrue()
        }

        private fun rectsWithinTolerance(a: Rect, b: Rect, tolerance: Double): Boolean {
            return kotlin.math.abs(a.left - b.left) <= tolerance &&
                kotlin.math.abs(a.top - b.top) <= tolerance &&
                kotlin.math.abs(a.right - b.right) <= tolerance &&
                kotlin.math.abs(a.bottom - b.bottom) <= tolerance
        }

        /**
         * [node] 를 clip 을 걷어내고 잰 root 좌표 bounding box — 노드의 `layoutInfo.coordinates`
         * 를 root 좌표계로 변형만 적용하고(clipBounds=false) 조상 clip 교집합은 적용하지 않는다.
         */
        private fun unclippedBoundsInRoot(node: SemanticsNode): Rect {
            val coordinates = node.layoutInfo.coordinates
            return coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
        }

        /**
         * [node] 의 조상 clip 을 반영해 교집합된 root 좌표 bounding box — [unclippedBoundsInRoot]
         * 와 **같은** `layoutInfo.coordinates` 인스턴스에서 `clipBounds=true` 로 뜬다.
         * `SemanticsNode.boundsInRoot` 는 쓰지 않는다 — 그 프로퍼티는 `findCoordinatorToGetBounds()`
         * 가 고르는 별도 coordinator(실측상 `layoutInfo.coordinates` 와 다른 좌표계를 참조)를
         * 경유해, 이 조립에서 `Rect.Zero` 조기 반환 등 신뢰할 수 없는 값을 낸다(실측 확인).
         */
        private fun clippedBoundsInRoot(node: SemanticsNode): Rect {
            val coordinates = node.layoutInfo.coordinates
            return coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = true)
        }

        /**
         * 교집합 등식 `clipped == unclipped ∩ viewportRect` 을 4변으로 전개해 편차를 모아 한 번에
         * 보고한다. 이 형식 하나가 부족 절단(clip 없음) / 과도 절단(엉뚱한 축까지 잘림) / clip 면
         * 드리프트를 모두 검출한다 — 포함형(`clipped ⊂ unclipped`) 단언은 다른 조상 clip 이 이미
         * clipped 를 창 경계로 자를 수 있어 pre-fix 위양(false GREEN)을 낳으므로 쓰지 않는다.
         */
        private fun assertClipIntersectionEquation(
            label: String,
            clipped: Rect,
            unclipped: Rect,
            viewportRect: Rect
        ) {
            val expected = Rect(
                left = maxOf(unclipped.left, viewportRect.left),
                top = maxOf(unclipped.top, viewportRect.top),
                right = minOf(unclipped.right, viewportRect.right),
                bottom = minOf(unclipped.bottom, viewportRect.bottom)
            )
            val deviations = mutableListOf<String>()
            fun check(edge: String, actual: Float, expectedValue: Float) {
                if (kotlin.math.abs(actual - expectedValue) > TOLERANCE_PX) {
                    deviations += "$edge: 실측 clipped=$actual / 기대(unclipped∩viewport)=$expectedValue"
                }
            }
            check("left", clipped.left, expected.left)
            check("top", clipped.top, expected.top)
            check("right", clipped.right, expected.right)
            check("bottom", clipped.bottom, expected.bottom)

            assertWithMessage(
                "$label — clipped bounds 가 unclipped ∩ viewportRect 와 다르다(viewport clip 이" +
                    " 결선되지 않았거나 잘못된 rect 를 자른다). unclipped=$unclipped, " +
                    "viewportRect=$viewportRect, 기대 clipped=$expected, 어긋난 변:\n" +
                    deviations.joinToString("\n")
            ).that(deviations).isEmpty()
        }
    }
}
