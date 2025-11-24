package com.starpiece.docunote.ui.contextmenu.model

import org.junit.Assert.*
import com.starpiece.docunote.BaseTest
import org.junit.Test
import com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuItem
import com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction

/**
 * ContextMenuItem 단위 테스트
 *
 * 테스트 범위:
 * - 메뉴 항목 생성
 * - 활성화/비활성화 상태
 * - Factory 메서드 (copy, paste, delete)
 * - 속성 검증
 *
 * @since DOCUNOTE-33 Phase 1
 */
class ContextMenuItemTest : BaseTest() {

    @Test
    fun `비활성화된 메뉴 아이템 생성`() {
        // Given & When
        val item = ContextMenuItem(
            id = "paste",
            title = "붙여넣기",
            isEnabled = false,
            action = ContextMenuAction.Paste
        )

        // Then
        assertFalse("비활성화 상태", item.isEnabled)
        assertEquals("ID는 paste", "paste", item.id)
        assertEquals("제목은 붙여넣기", "붙여넣기", item.title)
        assertTrue("액션은 Paste", item.action is ContextMenuAction.Paste)
    }

    @Test
    fun `활성화된 메뉴 아이템 생성 (기본값)`() {
        // Given & When
        val item = ContextMenuItem(
            id = "copy",
            title = "복사",
            action = ContextMenuAction.Copy
        )

        // Then
        assertTrue("기본값은 활성화", item.isEnabled)
        assertNull("아이콘은 null", item.iconResId)
    }

    @Test
    fun `copy factory 메서드로 복사 항목 생성`() {
        // Given & When
        val item = ContextMenuItem.copy()

        // Then
        assertEquals("ID는 copy", "copy", item.id)
        assertEquals("제목은 복사", "복사", item.title)
        assertTrue("기본값은 활성화", item.isEnabled)
        assertTrue("액션은 Copy", item.action is ContextMenuAction.Copy)
    }

    @Test
    fun `copy factory 메서드로 비활성화된 복사 항목 생성`() {
        // Given & When
        val item = ContextMenuItem.copy(isEnabled = false)

        // Then
        assertFalse("비활성화 상태", item.isEnabled)
        assertEquals("ID는 copy", "copy", item.id)
    }

    @Test
    fun `paste factory 메서드로 붙여넣기 항목 생성`() {
        // Given & When
        val item = ContextMenuItem.paste()

        // Then
        assertEquals("ID는 paste", "paste", item.id)
        assertEquals("제목은 붙여넣기", "붙여넣기", item.title)
        assertTrue("기본값은 활성화", item.isEnabled)
        assertTrue("액션은 Paste", item.action is ContextMenuAction.Paste)
    }

    @Test
    fun `paste factory 메서드로 비활성화된 붙여넣기 항목 생성`() {
        // Given & When
        val item = ContextMenuItem.paste(isEnabled = false)

        // Then
        assertFalse("비활성화 상태", item.isEnabled)
        assertEquals("ID는 paste", "paste", item.id)
    }

    @Test
    fun `delete factory 메서드로 삭제 항목 생성`() {
        // Given & When
        val item = ContextMenuItem.delete()

        // Then
        assertEquals("ID는 delete", "delete", item.id)
        assertEquals("제목은 삭제", "삭제", item.title)
        assertTrue("기본값은 활성화", item.isEnabled)
        assertTrue("액션은 Delete", item.action is ContextMenuAction.Delete)
    }

    @Test
    fun `delete factory 메서드로 비활성화된 삭제 항목 생성`() {
        // Given & When
        val item = ContextMenuItem.delete(isEnabled = false)

        // Then
        assertFalse("비활성화 상태", item.isEnabled)
        assertEquals("ID는 delete", "delete", item.id)
    }

    @Test
    fun `아이콘이 있는 메뉴 아이템 생성`() {
        // Given
        val iconResId = android.R.drawable.ic_menu_edit

        // When
        val item = ContextMenuItem(
            id = "copy",
            title = "복사",
            iconResId = iconResId,
            action = ContextMenuAction.Copy
        )

        // Then
        assertNotNull("아이콘이 설정됨", item.iconResId)
        assertEquals("아이콘 리소스 ID", iconResId, item.iconResId)
    }

    @Test
    fun `서식 적용 액션을 가진 메뉴 아이템 생성`() {
        // Given & When
        val item = ContextMenuItem(
            id = "bold",
            title = "굵게",
            action = ContextMenuAction.ApplyFormat(FormatType.BOLD)
        )

        // Then
        assertEquals("ID는 bold", "bold", item.id)
        assertTrue("액션은 ApplyFormat", item.action is ContextMenuAction.ApplyFormat)

        val formatAction = item.action as ContextMenuAction.ApplyFormat
        assertEquals("서식 타입은 BOLD", FormatType.BOLD, formatAction.formatType)
    }

    @Test
    fun `equals 메서드 검증`() {
        // Given
        val item1 = ContextMenuItem.copy()
        val item2 = ContextMenuItem.copy()
        val item3 = ContextMenuItem.paste()

        // Then
        assertEquals("동일한 속성을 가진 항목은 같음", item1, item2)
        assertNotEquals("다른 액션을 가진 항목은 다름", item1, item3)
    }

    @Test
    fun `copy를 통한 항목 업데이트 (불변성 검증)`() {
        // Given
        val originalItem = ContextMenuItem.copy()

        // When
        val updatedItem = originalItem.copy(isEnabled = false)

        // Then
        assertTrue("원본 항목은 활성화 상태 유지", originalItem.isEnabled)
        assertFalse("새 항목은 비활성화 상태", updatedItem.isEnabled)
        assertEquals("ID는 동일", originalItem.id, updatedItem.id)
    }
}
