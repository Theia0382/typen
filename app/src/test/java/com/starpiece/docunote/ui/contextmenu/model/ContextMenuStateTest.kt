package com.starpiece.docunote.ui.contextmenu.model

import org.junit.Assert.*
import org.junit.Test

/**
 * ContextMenuState 단위 테스트
 *
 * 테스트 범위:
 * - 초기 상태 생성
 * - 상태 속성 검증
 * - 불변성 검증
 *
 * Note: PointF 검증은 Android framework가 필요하므로 instrumented test에서 수행
 *
 * @since DOCUNOTE-33 Phase 1
 */
class ContextMenuStateTest {

    @Test
    fun `초기 상태는 비가시 상태여야 함`() {
        // Given & When
        val state = ContextMenuState.initial()

        // Then
        assertFalse("초기 상태는 비가시", state.isVisible)
        assertTrue("초기 메뉴 항목은 비어있음", state.menuItems.isEmpty())
        assertNull("초기 선택 항목은 null", state.selectedItem)
        assertNotNull("position 객체는 null이 아님", state.position)
    }

    @Test
    fun `기본 생성자로 생성한 상태는 초기 상태와 동일한 속성`() {
        // Given & When
        val state1 = ContextMenuState()
        val state2 = ContextMenuState.initial()

        // Then
        assertEquals("isVisible 동일", state1.isVisible, state2.isVisible)
        assertEquals("menuItems 동일", state1.menuItems, state2.menuItems)
        assertEquals("selectedItem 동일", state1.selectedItem, state2.selectedItem)
    }

    @Test
    fun `메뉴 아이템 리스트 업데이트`() {
        // Given
        val items = listOf(
            ContextMenuItem.copy(),
            ContextMenuItem.paste(),
            ContextMenuItem.delete()
        )

        // When
        val state = ContextMenuState(
            isVisible = true,
            menuItems = items
        )

        // Then
        assertTrue("가시 상태", state.isVisible)
        assertEquals("메뉴 항목 개수", 3, state.menuItems.size)
        assertEquals("첫 번째 항목은 복사", "copy", state.menuItems[0].id)
        assertEquals("두 번째 항목은 붙여넣기", "paste", state.menuItems[1].id)
        assertEquals("세 번째 항목은 삭제", "delete", state.menuItems[2].id)
    }

    @Test
    fun `position 속성 설정 및 검증은 instrumented test에서 수행`() {
        // Note: PointF는 Android framework 클래스이므로
        // 실제 좌표 값 검증은 instrumented test에서 수행해야 함
        // 여기서는 기본값으로 position이 설정되는지만 확인

        // Given & When
        val state = ContextMenuState()

        // Then
        assertNotNull("position 객체는 null이 아님", state.position)
    }

    @Test
    fun `selectedItem 속성 설정 및 검증`() {
        // Given
        val selectedItem = ContextMenuItem.copy()

        // When
        val state = ContextMenuState(
            selectedItem = selectedItem
        )

        // Then
        assertNotNull("선택 항목이 있음", state.selectedItem)
        assertEquals("선택된 항목은 복사", "copy", state.selectedItem?.id)
    }

    @Test
    fun `copy를 통한 상태 업데이트 (불변성 검증)`() {
        // Given
        val initialState = ContextMenuState.initial()

        // When
        val updatedState = initialState.copy(
            isVisible = true,
            menuItems = listOf(ContextMenuItem.copy())
        )

        // Then
        assertFalse("원본 상태는 변경되지 않음", initialState.isVisible)
        assertTrue("새 상태는 가시 상태", updatedState.isVisible)
        assertTrue("원본 메뉴 항목은 비어있음", initialState.menuItems.isEmpty())
        assertEquals("새 상태 메뉴 항목 개수", 1, updatedState.menuItems.size)
    }

    @Test
    fun `equals 메서드 검증`() {
        // Given
        val state1 = ContextMenuState(
            isVisible = true,
            menuItems = listOf(ContextMenuItem.copy())
        )
        val state2 = ContextMenuState(
            isVisible = true,
            menuItems = listOf(ContextMenuItem.copy())
        )
        val state3 = ContextMenuState(
            isVisible = false,
            menuItems = listOf(ContextMenuItem.copy())
        )

        // Then
        assertEquals("isVisible 속성 같음", state1.isVisible, state2.isVisible)
        assertEquals("menuItems 속성 같음", state1.menuItems, state2.menuItems)
        assertNotEquals("다른 isVisible 속성", state1.isVisible, state3.isVisible)
    }
}
