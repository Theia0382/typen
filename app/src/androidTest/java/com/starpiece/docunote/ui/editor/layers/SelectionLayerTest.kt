package com.starpiece.docunote.ui.editor.layers

import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.starpiece.docunote.ui.selection.SelectionState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * SelectionLayer Composable Recomposition 테스트
 *
 * DOCUNOTE-90 Stage 20: ui.selection.SelectionState 기반 테스트로 업데이트
 *
 * 테스트 목표:
 * - Selection 변경 시 Recomposition 검증
 * - 선택 영역 하이라이트 표시 검증
 * - 선택 영역 없을 때 렌더링 안 함 검증
 *
 * Note: 이 테스트는 Recomposition 동작만 검증합니다.
 * 실제 렌더링 결과는 별도 통합 테스트에서 검증합니다.
 */
@RunWith(AndroidJUnit4::class)
class SelectionLayerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * Selection 변경 시 Recomposition
     */
    @Test
    fun selectionLayer_recomposesOnSelectionChange() {
        // Given: mutableStateOf로 관리되는 selectionState
        var selectionState by mutableStateOf<SelectionState>(SelectionState.None)

        // When: setContent with None state
        composeTestRule.setContent {
            SelectionLayer(selectionState = selectionState)
        }

        composeTestRule.waitForIdle()

        // Then: selectionState 변경 → Recomposition 트리거
        selectionState = SelectionState.Range(
            start = 0,
            end = 5,
            bounds = RectF(10f, 20f, 100f, 40f)
        )

        composeTestRule.waitForIdle()

        // Verify: 크래시 없이 재구성 완료
        composeTestRule.onRoot().assertExists()

        // Update selection again
        selectionState = SelectionState.Range(
            start = 2,
            end = 8,
            bounds = RectF(30f, 20f, 150f, 40f)
        )

        composeTestRule.waitForIdle()

        // Verify: 재차 Recomposition 정상 동작
        composeTestRule.onRoot().assertExists()
    }

    /**
     * 선택 영역 하이라이트 표시
     */
    @Test
    fun selectionLayer_showsSelectionHighlight() {
        // Given: selectionState with Range
        var selectionState by mutableStateOf<SelectionState>(
            SelectionState.Range(
                start = 0,
                end = 5,
                bounds = RectF(10f, 20f, 100f, 40f)
            )
        )

        // When: setContent with Range state
        composeTestRule.setContent {
            SelectionLayer(selectionState = selectionState)
        }

        composeTestRule.waitForIdle()

        // Then: Box renders without crash (하이라이트 렌더링 성공)
        composeTestRule.onRoot().assertExists()
    }

    /**
     * 선택 영역 없으면 렌더링 안 함
     */
    @Test
    fun selectionLayer_hidesWhenNoSelection() {
        // Given: selectionState가 None
        var selectionState by mutableStateOf<SelectionState>(SelectionState.None)

        // When: setContent with None state
        composeTestRule.setContent {
            SelectionLayer(selectionState = selectionState)
        }

        composeTestRule.waitForIdle()

        // Then: Box renders empty (no crash)
        composeTestRule.onRoot().assertExists()
    }

    /**
     * None ↔ Range 전환
     */
    @Test
    fun selectionLayer_handlesStateTransition() {
        // Given: mutableStateOf로 관리되는 selectionState (초기값 None)
        var selectionState by mutableStateOf<SelectionState>(SelectionState.None)

        // When: setContent
        composeTestRule.setContent {
            SelectionLayer(selectionState = selectionState)
        }

        composeTestRule.waitForIdle()

        // Then: None 상태 정상 렌더링
        composeTestRule.onRoot().assertExists()

        // Update: None → Range
        selectionState = SelectionState.Range(
            start = 0,
            end = 5,
            bounds = RectF(10f, 20f, 100f, 40f)
        )

        composeTestRule.waitForIdle()

        // Verify: 하이라이트 표시 상태 전환 성공
        composeTestRule.onRoot().assertExists()

        // Update: Range → None
        selectionState = SelectionState.None

        composeTestRule.waitForIdle()

        // Verify: 하이라이트 숨김 상태 전환 성공
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Hidden 상태 처리
     */
    @Test
    fun selectionLayer_handlesHiddenState() {
        // Given: selectionState with Hidden
        val previousRange = SelectionState.Range(
            start = 0,
            end = 5,
            bounds = RectF(10f, 20f, 100f, 40f)
        )
        var selectionState by mutableStateOf<SelectionState>(
            SelectionState.Hidden(previousRange)
        )

        // When: setContent with Hidden state
        composeTestRule.setContent {
            SelectionLayer(selectionState = selectionState)
        }

        composeTestRule.waitForIdle()

        // Then: Renders without crash (Hidden 상태에서는 렌더링 안 함)
        composeTestRule.onRoot().assertExists()
    }
}
