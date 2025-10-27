package com.starpiece.docunote.ui.contextmenu.model

import org.junit.Assert.*
import org.junit.Test

/**
 * ContextMenuAction 단위 테스트
 *
 * 테스트 범위:
 * - Sealed class의 타입 검증
 * - FormatType enum 검증
 * - when 표현식의 완전성 검증
 *
 * @since DOCUNOTE-33 Phase 1
 */
class ContextMenuActionTest {

    @Test
    fun `Copy 액션 타입 검증`() {
        // Given
        val action: ContextMenuAction = ContextMenuAction.Copy

        // Then
        assertTrue("Copy 타입", action is ContextMenuAction.Copy)
        assertFalse("Paste 타입이 아님", action is ContextMenuAction.Paste)
    }

    @Test
    fun `Paste 액션 타입 검증`() {
        // Given
        val action: ContextMenuAction = ContextMenuAction.Paste

        // Then
        assertTrue("Paste 타입", action is ContextMenuAction.Paste)
        assertFalse("Copy 타입이 아님", action is ContextMenuAction.Copy)
    }

    @Test
    fun `Delete 액션 타입 검증`() {
        // Given
        val action: ContextMenuAction = ContextMenuAction.Delete

        // Then
        assertTrue("Delete 타입", action is ContextMenuAction.Delete)
        assertFalse("Copy 타입이 아님", action is ContextMenuAction.Copy)
    }

    @Test
    fun `ApplyFormat 액션 생성 및 검증`() {
        // Given
        val action: ContextMenuAction = ContextMenuAction.ApplyFormat(FormatType.BOLD)

        // Then
        assertTrue("ApplyFormat 타입", action is ContextMenuAction.ApplyFormat)

        val formatAction = action as ContextMenuAction.ApplyFormat
        assertEquals("서식 타입은 BOLD", FormatType.BOLD, formatAction.formatType)
    }

    @Test
    fun `when 표현식을 통한 액션 처리`() {
        // Given
        val actions = listOf(
            ContextMenuAction.Copy,
            ContextMenuAction.Paste,
            ContextMenuAction.Delete,
            ContextMenuAction.ApplyFormat(FormatType.BOLD)
        )

        // When & Then
        actions.forEach { action ->
            val result = when (action) {
                is ContextMenuAction.Copy -> "copy"
                is ContextMenuAction.Paste -> "paste"
                is ContextMenuAction.Delete -> "delete"
                is ContextMenuAction.ApplyFormat -> "format_${action.formatType.name.lowercase()}"
            }

            when (action) {
                is ContextMenuAction.Copy -> assertEquals("copy", result)
                is ContextMenuAction.Paste -> assertEquals("paste", result)
                is ContextMenuAction.Delete -> assertEquals("delete", result)
                is ContextMenuAction.ApplyFormat -> assertEquals("format_bold", result)
            }
        }
    }

    @Test
    fun `FormatType 모든 값 검증`() {
        // Given & When
        val formatTypes = FormatType.values()

        // Then
        assertEquals("FormatType 개수", 4, formatTypes.size)
        assertTrue("BOLD 포함", formatTypes.contains(FormatType.BOLD))
        assertTrue("ITALIC 포함", formatTypes.contains(FormatType.ITALIC))
        assertTrue("UNDERLINE 포함", formatTypes.contains(FormatType.UNDERLINE))
        assertTrue("STRIKETHROUGH 포함", formatTypes.contains(FormatType.STRIKETHROUGH))
    }

    @Test
    fun `FormatType valueOf 검증`() {
        // Given & When & Then
        assertEquals("BOLD", FormatType.BOLD, FormatType.valueOf("BOLD"))
        assertEquals("ITALIC", FormatType.ITALIC, FormatType.valueOf("ITALIC"))
        assertEquals("UNDERLINE", FormatType.UNDERLINE, FormatType.valueOf("UNDERLINE"))
        assertEquals("STRIKETHROUGH", FormatType.STRIKETHROUGH, FormatType.valueOf("STRIKETHROUGH"))
    }

    @Test
    fun `ApplyFormat 액션의 다양한 FormatType 검증`() {
        // Given
        val boldAction = ContextMenuAction.ApplyFormat(FormatType.BOLD)
        val italicAction = ContextMenuAction.ApplyFormat(FormatType.ITALIC)
        val underlineAction = ContextMenuAction.ApplyFormat(FormatType.UNDERLINE)
        val strikethroughAction = ContextMenuAction.ApplyFormat(FormatType.STRIKETHROUGH)

        // Then
        assertEquals("BOLD 서식", FormatType.BOLD, (boldAction as ContextMenuAction.ApplyFormat).formatType)
        assertEquals("ITALIC 서식", FormatType.ITALIC, (italicAction as ContextMenuAction.ApplyFormat).formatType)
        assertEquals("UNDERLINE 서식", FormatType.UNDERLINE, (underlineAction as ContextMenuAction.ApplyFormat).formatType)
        assertEquals("STRIKETHROUGH 서식", FormatType.STRIKETHROUGH, (strikethroughAction as ContextMenuAction.ApplyFormat).formatType)
    }

    @Test
    fun `Object 액션의 싱글톤 검증`() {
        // Given
        val copy1 = ContextMenuAction.Copy
        val copy2 = ContextMenuAction.Copy

        // Then
        assertSame("Copy는 싱글톤", copy1, copy2)

        val paste1 = ContextMenuAction.Paste
        val paste2 = ContextMenuAction.Paste

        assertSame("Paste는 싱글톤", paste1, paste2)

        val delete1 = ContextMenuAction.Delete
        val delete2 = ContextMenuAction.Delete

        assertSame("Delete는 싱글톤", delete1, delete2)
    }
}
