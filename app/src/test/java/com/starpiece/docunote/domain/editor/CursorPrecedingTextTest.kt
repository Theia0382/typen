package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [CursorPrecedingText.textBefore] 단위 테스트 (CP-1~CP-8, Planning §2.4 / §3.2 S2).
 *
 * 전부 순수 JVM 테스트 — Android / Compose 의존 0, `EditorEngineFixtures` 의 Document
 * builder 만 사용한다.
 */
class CursorPrecedingTextTest {

    // CP-1: 단일 Run 문단의 끝에서 windowChars 만큼 역방향 조회.
    @Test
    fun `CP-1 single run window ending at cursor`() {
        val fixture = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(fixture.paragraphIds[0], charOffset = 11)

        val result = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = 5)

        assertEquals("World", result)
    }

    // CP-2: 다중 Run 경계를 역방향으로 걸어 창을 조립 — run0 "Hello "(6자) + run1 "World"(5자).
    @Test
    fun `CP-2 multi run boundary crossed walking backward`() {
        val fixture = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Hello " to TextFormat(), "World" to TextFormat())
        )
        val cursor = Cursor(fixture.paragraphIds[0], charOffset = 9)

        val result = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = 8)

        assertEquals("ello Wor", result)
    }

    // CP-8: 3개 Run 중 커서보다 뒤쪽 run("EF")이 통째로 창 밖 — overlapEnd <= overlapStart 스킵 분기.
    @Test
    fun `CP-8 trailing run entirely outside window is skipped`() {
        val fixture = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("AB" to TextFormat(), "CD" to TextFormat(), "EF" to TextFormat())
        )
        val cursor = Cursor(fixture.paragraphIds[0], charOffset = 3)

        val result = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = 3)

        assertEquals("ABC", result)
    }

    // CP-3: 문단 선두 — 커서가 charOffset 0 이면 항상 "".
    @Test
    fun `CP-3 paragraph start returns empty string`() {
        val fixture = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(fixture.paragraphIds[0], charOffset = 0)

        val result = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = 5)

        assertEquals("", result)
    }

    // CP-4: 상한 절단(문단이 windowChars 보다 길면 잘림) + offset 이 문단 길이를 넘으면 clamp.
    @Test
    fun `CP-4 window truncation and charOffset overflow clamp`() {
        val fixture = EditorEngineFixtures.singleParagraphDocument("abcdefghij") // 길이 10
        val paragraphId = fixture.paragraphIds[0]

        val truncated = CursorPrecedingText.textBefore(
            fixture.document,
            Cursor(paragraphId, charOffset = 10),
            maxChars = 4
        )
        assertEquals("상한 절단 — 마지막 4자만", "ghij", truncated)

        val clamped = CursorPrecedingText.textBefore(
            fixture.document,
            Cursor(paragraphId, charOffset = 100), // 문단 길이(10) 초과
            maxChars = 20 // 창이 문단 전체보다 커서 절단은 관여하지 않음 — clamp 만 검증
        )
        assertEquals("offset 초과 시 문단 길이로 clamp", "abcdefghij", clamped)
    }

    // CP-5: 문단 경계 비횡단 — 둘째 문단 offset 0 은 첫째 문단 텍스트를 이어 붙이지 않고 "".
    @Test
    fun `CP-5 does not cross paragraph boundary into previous paragraph`() {
        val fixture = EditorEngineFixtures.singlePagePhraseDocument(listOf("가나다", "라마바"))
        val cursor = Cursor(fixture.paragraphIds[1], charOffset = 0)

        val result = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = 10)

        assertEquals("", result)
    }

    // CP-6: 커서의 paragraphId 가 Document 안에 없으면(미해상) null — "" 로 축소하지 않는다.
    @Test
    fun `CP-6 unresolved paragraph returns null`() {
        val fixture = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(ParagraphId.generate(), charOffset = 3)

        val result = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = 5)

        assertNull(result)
    }

    // CP-7: maxChars 가 0 이하이면 문단 중간 offset 이라도 항상 "".
    @Test
    fun `CP-7 non-positive maxChars always returns empty string`() {
        val fixture = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(fixture.paragraphIds[0], charOffset = 5)

        val zeroWindow = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = 0)
        assertEquals("maxChars = 0", "", zeroWindow)

        val negativeWindow = CursorPrecedingText.textBefore(fixture.document, cursor, maxChars = -1)
        assertEquals("maxChars = -1", "", negativeWindow)
    }
}
