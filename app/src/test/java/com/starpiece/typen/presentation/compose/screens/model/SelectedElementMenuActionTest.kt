package com.starpiece.typen.presentation.compose.screens.model

import com.starpiece.typen.core.document.OverlayReorder
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SelectedElementMenuAction] 확장(`toOverlayReorder`/`isEnabledFor`/`selectedElementMenuActionsFor`)
 * 단위 검증(T-S6-1).
 *
 * 세 함수는 순수 함수라 Compose host 없이 JVM 에서 직접 도달한다 — context menu Composable
 * ([SelectedElementContextMenu])과 INSERT 탭 활성 판정이 공유하는 지식을 이 파일 하나가
 * 독립 리터럴로 봉인한다.
 */
class SelectedElementMenuActionTest : BaseTest() {

    // ==================== toOverlayReorder — 6항목 매핑 리터럴 ====================

    @Test
    fun `BringToFront maps to TO_FRONT`() {
        assertEquals(OverlayReorder.TO_FRONT, SelectedElementMenuAction.BringToFront.toOverlayReorder())
    }

    @Test
    fun `BringForward maps to FORWARD`() {
        assertEquals(OverlayReorder.FORWARD, SelectedElementMenuAction.BringForward.toOverlayReorder())
    }

    @Test
    fun `SendBackward maps to BACKWARD`() {
        assertEquals(OverlayReorder.BACKWARD, SelectedElementMenuAction.SendBackward.toOverlayReorder())
    }

    @Test
    fun `SendToBack maps to TO_BACK`() {
        assertEquals(OverlayReorder.TO_BACK, SelectedElementMenuAction.SendToBack.toOverlayReorder())
    }

    @Test
    fun `Crop maps to null`() {
        assertNull(SelectedElementMenuAction.Crop.toOverlayReorder())
    }

    @Test
    fun `Delete maps to null`() {
        assertNull(SelectedElementMenuAction.Delete.toOverlayReorder())
    }

    // ==================== isEnabledFor — 활성 술어 표 ====================

    private val backwardAndToBack = setOf(OverlayReorder.BACKWARD, OverlayReorder.TO_BACK)

    @Test
    fun `BACKWARD와 TO_BACK만 활성인 집합에서 BringToFront는 비활성`() {
        assertFalse(SelectedElementMenuAction.BringToFront.isEnabledFor(backwardAndToBack))
    }

    @Test
    fun `BACKWARD와 TO_BACK만 활성인 집합에서 BringForward는 비활성`() {
        assertFalse(SelectedElementMenuAction.BringForward.isEnabledFor(backwardAndToBack))
    }

    @Test
    fun `BACKWARD와 TO_BACK만 활성인 집합에서 SendBackward는 활성`() {
        assertTrue(SelectedElementMenuAction.SendBackward.isEnabledFor(backwardAndToBack))
    }

    @Test
    fun `BACKWARD와 TO_BACK만 활성인 집합에서 SendToBack은 활성`() {
        assertTrue(SelectedElementMenuAction.SendToBack.isEnabledFor(backwardAndToBack))
    }

    @Test
    fun `이 집합에서 Crop은 항상 활성`() {
        assertTrue(SelectedElementMenuAction.Crop.isEnabledFor(backwardAndToBack))
    }

    @Test
    fun `이 집합에서 Delete는 항상 활성`() {
        assertTrue(SelectedElementMenuAction.Delete.isEnabledFor(backwardAndToBack))
    }

    @Test
    fun `enabledReorders가 null이면 순서 4항목 전부 비활성`() {
        assertFalse(SelectedElementMenuAction.BringToFront.isEnabledFor(null))
        assertFalse(SelectedElementMenuAction.BringForward.isEnabledFor(null))
        assertFalse(SelectedElementMenuAction.SendBackward.isEnabledFor(null))
        assertFalse(SelectedElementMenuAction.SendToBack.isEnabledFor(null))
    }

    @Test
    fun `enabledReorders가 null이어도 Crop과 Delete는 활성`() {
        assertTrue(SelectedElementMenuAction.Crop.isEnabledFor(null))
        assertTrue(SelectedElementMenuAction.Delete.isEnabledFor(null))
    }

    @Test
    fun `잘라내기 · 복사는 순서 연산이 아니고 선택이 없어도 활성`() {
        assertEquals(null, SelectedElementMenuAction.Cut.toOverlayReorder())
        assertEquals(null, SelectedElementMenuAction.Copy.toOverlayReorder())
        assertTrue(SelectedElementMenuAction.Cut.isEnabledFor(null))
        assertTrue(SelectedElementMenuAction.Copy.isEnabledFor(emptySet()))
    }

    @Test
    fun `전 4종 활성 집합에서 순서 4항목 전부 활성`() {
        val all = OverlayReorder.entries.toSet()
        assertTrue(SelectedElementMenuAction.BringToFront.isEnabledFor(all))
        assertTrue(SelectedElementMenuAction.BringForward.isEnabledFor(all))
        assertTrue(SelectedElementMenuAction.SendBackward.isEnabledFor(all))
        assertTrue(SelectedElementMenuAction.SendToBack.isEnabledFor(all))
    }

    // ==================== selectedElementMenuActionsFor — 3 target 리터럴 목록 ====================

    @Test
    fun `IMAGE 목록은 잘라내기 · 복사 + 자르기 + 순서 4항목 + 삭제 순서`() {
        assertEquals(
            listOf(
                SelectedElementMenuAction.Cut,
                SelectedElementMenuAction.Copy,
                SelectedElementMenuAction.Crop,
                SelectedElementMenuAction.BringToFront,
                SelectedElementMenuAction.BringForward,
                SelectedElementMenuAction.SendBackward,
                SelectedElementMenuAction.SendToBack,
                SelectedElementMenuAction.Delete
            ),
            selectedElementMenuActionsFor(SelectedElementDeleteTarget.IMAGE)
        )
    }

    @Test
    fun `SHAPE 목록은 잘라내기 · 복사 + 순서 4항목 + 삭제 순서 (자르기 없음)`() {
        assertEquals(
            listOf(
                SelectedElementMenuAction.Cut,
                SelectedElementMenuAction.Copy,
                SelectedElementMenuAction.BringToFront,
                SelectedElementMenuAction.BringForward,
                SelectedElementMenuAction.SendBackward,
                SelectedElementMenuAction.SendToBack,
                SelectedElementMenuAction.Delete
            ),
            selectedElementMenuActionsFor(SelectedElementDeleteTarget.SHAPE)
        )
    }

    @Test
    fun `NONE 목록은 삭제 1항목`() {
        assertEquals(
            listOf(SelectedElementMenuAction.Delete),
            selectedElementMenuActionsFor(SelectedElementDeleteTarget.NONE)
        )
    }
}
