package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [InsertTab] 겹침 층 순서 조정 섹션 — 노출 게이트(도형·이미지 선택 시에만 노출) · 방향별
 * 활성(enabledReorders) · 탭 dispatch 실 노드 검증(T-S6-5).
 *
 * | 시나리오 | oracle |
 * |---------|--------|
 * | `enabledReorders = null` (무선택) | "순서" 라벨 · 4버튼 전부 부재 |
 * | `enabledReorders = {}` (조작 중 — 자르기 세션 포함) | "순서" 라벨 존재, 4버튼 전부 비활성 |
 * | `enabledReorders = {BACKWARD, TO_BACK}` | 맨 앞으로 · 앞으로 비활성, 뒤로 · 맨 뒤로 활성 |
 * | "뒤로" 탭 | `onReorder(BACKWARD)` 정확히 1회 |
 *
 * INSERT 섹션의 버튼은 라벨 없는 아이콘 버튼(contentDescription 만 보유 — 아이콘 + 라벨 행인
 * 컨텍스트 메뉴와는 다른 표면)이라 [onNodeWithContentDescription] 으로 식별한다.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33], qualifiers = "w1280dp-h800dp-land")`
 * + Theme [DocunoteTheme]. [InsertTabSliderCommitTest] 의 240dp 툴바 호스팅 패턴을 따른다.
 *
 * @see InsertTab
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class InsertTabReorderSectionTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val bringToFrontLabel = "맨 앞으로"
    private val bringForwardLabel = "앞으로"
    private val sendBackwardLabel = "뒤로"
    private val sendToBackLabel = "맨 뒤로"
    private val sectionLabel = "순서"

    private fun setInsertTab(
        enabledReorders: Set<OverlayReorder>?,
        onReorder: (OverlayReorder) -> Unit = {}
    ) {
        composeRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.RECTANGLE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = {},
                    enabledReorders = enabledReorders,
                    onReorder = onReorder,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
    }

    /**
     * `enabledReorders = null`(무선택) 이면 "순서" 섹션 자체가 렌더되지 않는다 — 라벨과 4버튼 전부 부재.
     */
    @Test
    fun `enabledReorders가 null이면 섹션 부재`() {
        setInsertTab(enabledReorders = null)

        composeRule.onNodeWithText(sectionLabel).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(bringToFrontLabel).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(bringForwardLabel).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(sendBackwardLabel).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(sendToBackLabel).assertDoesNotExist()
    }

    /**
     * `enabledReorders` 가 빈 집합(조작 중 — 자르기 세션 포함)이면 섹션은 그대로 있고 4버튼이 전부
     * 비활성이다 — 선택이 있는 한 섹션을 숨기지 않고 비활성으로 처분한다.
     */
    @Test
    fun `enabledReorders가 빈 집합이면 섹션은 있고 4버튼 전부 비활성`() {
        setInsertTab(enabledReorders = emptySet())

        composeRule.onNodeWithText(sectionLabel).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(bringToFrontLabel).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(bringForwardLabel).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(sendBackwardLabel).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(sendToBackLabel).assertIsNotEnabled()
    }

    /**
     * `enabledReorders = {BACKWARD, TO_BACK}` 이면 맨 앞으로 · 앞으로(대상이 이미 겹침 층 맨
     * 아래인 상황을 흉내)는 비활성, 뒤로 · 맨 뒤로는 활성이다.
     */
    @Test
    fun `BACKWARD와 TO_BACK만 활성이면 앞 둘 비활성 뒤 둘 활성`() {
        setInsertTab(enabledReorders = setOf(OverlayReorder.BACKWARD, OverlayReorder.TO_BACK))

        composeRule.onNodeWithContentDescription(bringToFrontLabel).performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(bringForwardLabel).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(sendBackwardLabel).assertIsEnabled()
        composeRule.onNodeWithContentDescription(sendToBackLabel).assertIsEnabled()
    }

    /**
     * "뒤로" 버튼 탭 시 `onReorder(BACKWARD)` 가 정확히 1회 호출된다.
     */
    @Test
    fun `뒤로 탭 시 onReorder에 BACKWARD 전달`() {
        val reordered = mutableListOf<OverlayReorder>()
        setInsertTab(
            enabledReorders = setOf(OverlayReorder.BACKWARD, OverlayReorder.TO_BACK),
            onReorder = { reordered += it }
        )

        composeRule.onNodeWithContentDescription(sendBackwardLabel).performScrollTo()
            .performClick()

        assertThat(reordered).containsExactly(OverlayReorder.BACKWARD)
    }
}
