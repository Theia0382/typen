package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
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
 * [InsertTab] 신설 3버튼(새 페이지 삽입 / 페이지 병합 / 페이지 삭제) 실 노드 배관 —
 * Robolectric UI 단위 테스트 (Stage 7, T27).
 *
 * # 오라클
 *
 * | 시나리오 | oracle |
 * |---|---|
 * | "새 페이지 삽입" 클릭 | `onPageInsertRequested` 정확히 1회 |
 * | "이전 페이지와 합치기"(병합) 클릭, `canMergeWithPreviousPage=true` | `onPageMergeRequested` 정확히 1회 |
 * | "페이지 삭제" 클릭, `canDeleteCurrentPage=true` | `onPageDeleteRequested` 정확히 1회 |
 * | `canMergeWithPreviousPage=false` | 병합 버튼 `assertIsNotEnabled()` |
 * | `canDeleteCurrentPage=false` | 삭제 버튼 `assertIsNotEnabled()` |
 * | `canMergeWithPreviousPage=true` / `canDeleteCurrentPage=true` (양성 컨트롤) | 각 버튼 `assertIsEnabled()` |
 *
 * 노드 식별은 [InsertTabSliderCommitTest] 선례([androidx.compose.ui.test.onNodeWithContentDescription])와
 * 동형이다 — `OutlinedButton` 이 `Icon(contentDescription = ...)` 을 감싸는 merged semantics
 * 트리에서 contentDescription 매칭 노드가 곧 클릭 가능한 버튼 노드다.
 *
 * @see InsertTab
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class InsertTabPageManagementButtonsTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setInsertTab(
        onPageInsertRequested: () -> Unit = {},
        onPageMergeRequested: () -> Unit = {},
        onPageDeleteRequested: () -> Unit = {},
        canMergeWithPreviousPage: Boolean = false,
        canDeleteCurrentPage: Boolean = false,
    ) {
        composeRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.LINE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = {},
                    onPageInsertRequested = onPageInsertRequested,
                    onPageMergeRequested = onPageMergeRequested,
                    onPageDeleteRequested = onPageDeleteRequested,
                    canMergeWithPreviousPage = canMergeWithPreviousPage,
                    canDeleteCurrentPage = canDeleteCurrentPage,
                    modifier = Modifier.width(240.dp)
                )
            }
        }
    }

    @Test
    fun `새 페이지 삽입 버튼 클릭 시 onPageInsertRequested 정확히 1회 발화`() {
        var invokedCount = 0
        setInsertTab(onPageInsertRequested = { invokedCount++ })

        composeRule.onNodeWithContentDescription("새 페이지 삽입").performScrollTo().performClick()

        assertThat(invokedCount).isEqualTo(1)
    }

    @Test
    fun `페이지 병합 버튼 활성 상태 클릭 시 onPageMergeRequested 정확히 1회 발화`() {
        var invokedCount = 0
        setInsertTab(onPageMergeRequested = { invokedCount++ }, canMergeWithPreviousPage = true)

        composeRule.onNodeWithContentDescription("이전 페이지와 합치기").performScrollTo().performClick()

        assertThat(invokedCount).isEqualTo(1)
    }

    @Test
    fun `페이지 삭제 버튼 활성 상태 클릭 시 onPageDeleteRequested 정확히 1회 발화`() {
        var invokedCount = 0
        setInsertTab(onPageDeleteRequested = { invokedCount++ }, canDeleteCurrentPage = true)

        composeRule.onNodeWithContentDescription("페이지 삭제").performScrollTo().performClick()

        assertThat(invokedCount).isEqualTo(1)
    }

    @Test
    fun `canMergeWithPreviousPage false 이면 병합 버튼 비활성이고 클릭해도 무발화`() {
        var invokedCount = 0
        setInsertTab(onPageMergeRequested = { invokedCount++ }, canMergeWithPreviousPage = false)

        composeRule.onNodeWithContentDescription("이전 페이지와 합치기").performScrollTo().assertIsNotEnabled()
        // Planning T27 오라클 — 비활성 상태의 클릭이 콜백을 발화시키지 않는다 (enabled 만
        // 단언하면 disabled 노드가 여전히 클릭 가능한 회귀를 놓친다).
        composeRule.onNodeWithContentDescription("이전 페이지와 합치기").performClick()
        assertThat(invokedCount).isEqualTo(0)
    }

    @Test
    fun `canDeleteCurrentPage false 이면 삭제 버튼 비활성이고 클릭해도 무발화`() {
        var invokedCount = 0
        setInsertTab(onPageDeleteRequested = { invokedCount++ }, canDeleteCurrentPage = false)

        composeRule.onNodeWithContentDescription("페이지 삭제").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("페이지 삭제").performClick()
        assertThat(invokedCount).isEqualTo(0)
    }

    /**
     * 양성 컨트롤 — `canMergeWithPreviousPage=true` / `canDeleteCurrentPage=true` 주입 시
     * 두 버튼이 실제로 활성화됨을 확인한다. 위 두 비활성 오라클이 semantics 드리프트로
     * 공허 통과(vacuous pass)하지 않도록 matcher 도달 가능성을 스위트 안에서 고정한다
     * ([InsertTabSliderCommitTest] 의 양성 컨트롤 관례와 동형).
     */
    @Test
    fun `canMergeWithPreviousPage true 와 canDeleteCurrentPage true 이면 두 버튼 모두 활성`() {
        setInsertTab(canMergeWithPreviousPage = true, canDeleteCurrentPage = true)

        composeRule.onNodeWithContentDescription("이전 페이지와 합치기").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithContentDescription("페이지 삭제").performScrollTo().assertIsEnabled()
    }
}
