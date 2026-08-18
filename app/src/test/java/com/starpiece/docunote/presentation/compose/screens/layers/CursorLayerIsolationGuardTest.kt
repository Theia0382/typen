package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.PageViewport
import io.mockk.every
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [CursorLayer] 의 caret [androidx.compose.foundation.Canvas] 가 draw 무효화 격리 원소를
 * 실노드로 보유함을 봉인하는 caret 측 구조 가드(AC4).
 *
 * # 판별자 — 원소 값 동치 containment (extra != null 비판별 실측 근거)
 *
 * `ModifierInfo.extra != null` 은 판별자로 채택하지 않는다 — plain 노드(격리 원소가 전혀 없는
 * 노드)조차 Compose UI 1.7.3 Robolectric 호스팅 환경에서 `GraphicsLayerOwnerLayer` 를 extra 로
 * 보고하므로(coordinator 가 layer 를 광범위 보유) 이 판별은 pre-fix 에도 GREEN 이 되는 vacuous
 * 오라클이다. 대신 `layoutInfo.getModifierInfo().map { it.modifier }.contains(Modifier.graphicsLayer())`
 * 를 쓴다 — [androidx.compose.ui.graphics.GraphicsLayerElement] 는 필드 단위 equals 를 갖는
 * `ModifierNodeElement` 라 무인자 파라미터 overload(`Modifier.graphicsLayer()`, 전 필드 identity
 * 기본값)와의 값 동치 판정이 성립한다. 이 값 동치 자체가 격리 layer 의 transform-neutral 성질
 * (scale/translation/transformOrigin 등 정변환 인자 0)을 상시 봉인한다 — 이후 누군가 격리 layer
 * 에 정변환 인자를 넣으면 동치가 깨져 본 가드가 RED 로 전환된다.
 *
 * # 봉인 범위 — 구조 한정(R11)
 *
 * 본 가드가 봉인하는 것은 **구조**(격리 원소의 실노드 잔존 + 전 인자 identity)이지 실효(유휴
 * 재렌더율 감소)가 아니다. 실효의 1차 판정 근거는 실기기 configurePaint 발화율 사전/사후 대조다.
 *
 * # fixture — CursorLayer 직접 호스팅
 *
 * [CursorLayerBlinkRecompositionGuardTest] 와 동일한 조립 수단을 쓴다 — `layoutEngine` 은
 * `mockk(relaxed = true)` + `resolveCaretPosition` 만 스텁(조립 방식 분열 금지). 두
 * early-return(caretPosition null / page culling)을 통과해 caret Canvas 가 실제 배치되는 것이
 * fixture 자가 단언([androidx.compose.ui.test.assertExists])의 대상이다.
 *
 * # 재현 절차 (판별력 유효성 확인)
 *
 * 본 가드가 실제로 격리 원소를 보고 있는지 의심되면 다음으로 확인한다:
 * [CursorLayer] 의 `drawInvalidationIsolation()` 호출 **1행만** 제거 → 본 가드 재실행 → FAIL
 * (fixture 자가 단언은 PASS 를 유지한 채 판별 단언만 `expected to be true` 로 실패해야 한다).
 * 이때 `git diff -- app/src/main` 이 그 1행 외의 변경을 보이면 채록은 무효다 — 다른 변경이
 * 섞인 RED 는 격리 부재를 증명하지 않는다.
 *
 * # Compose UI 버전 전제
 *
 * 본 가드의 판별자(`getModifierInfo` 도달성 + `extra` 비판별 실측)는 Compose UI 1.7.3
 * (Compose BOM 2024.09.03) 기준이다. 상향 시 재확인이 필요할 수 있다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CursorLayerIsolationGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun caret_canvas_owns_invalidation_isolation_element() {
        val document = createSimpleDocument("caret isolation host paragraph")
        val page = document.pages.first() as PermanentPage
        val paragraph = page.flow.paragraphs.first()
        val cursor = Cursor(pageId = page.id, paragraphId = paragraph.id, charOffset = 0)

        val caretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 200_000L),
            baselineOffsetEmu = 160_000L
        )
        val layoutEngine = mockk<LayoutEngine>(relaxed = true)
        every {
            layoutEngine.resolveCaretPosition(document = any(), paragraphId = any(), charOffset = any())
        } returns caretPosition

        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val pageViewports = listOf(PageViewport(page = page, pageTopContentPx = 0f))

        composeTestRule.setContent {
            CursorLayer(
                cursor = cursor,
                document = document,
                layoutEngine = layoutEngine,
                pageViewports = pageViewports,
                dpi = 160f,
                positionCalculator = positionCalculator
            )
        }
        composeTestRule.waitForIdle()

        // fixture 자가 단언 — 두 early-return 을 통과해 caret Canvas 가 실제 배치됐다.
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()

        // 판별 단언 — 격리 원소(원소 값 동치)의 실노드 잔존.
        val ownsIsolationElement = composeTestRule
            .onNodeWithTag(CursorLayerTestTags.CARET_CANVAS)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
            .map { it.modifier }
            .contains(Modifier.graphicsLayer())
        assertThat(ownsIsolationElement).isTrue()
    }
}
