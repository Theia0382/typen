package com.starpiece.docunote.domain.editor.engine

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.LayoutBasis
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

/**
 * 좌표 해석 규칙 [resolveTextHit] — 해석 기준 문서([LayoutBasis])가 있을 때 어느 문서의 hit 를 쓰는가.
 *
 * 레이아웃 질의는 문서 참조마다 다른 hit 를 돌려주는 가짜다(기준 문서 = 문단 P offset 5, 지금 문서 = 문단 P offset 2 —
 * 같은 좌표가 두 레이아웃에서 다른 글자를 가리키는 상황). 문서는 문단 P 하나짜리이고, 기준 문서와 지금 문서는 글자가
 * 같은 쌍(칸 확정 — 문단 서식만 다름)과 글자가 다른 쌍(같은 프레임에 엔진 문서가 앞섬)을 쓴다.
 */
class TextHitResolutionTest {

    private val pageId = PageId.generate()
    private val paragraphId = ParagraphId.generate()
    private val point = PointEMU(100L, 200L)

    private fun document(text: String, lineSpacing: Float = 1.0f, id: ParagraphId = paragraphId): Document {
        val paragraph = Paragraph(
            id = id,
            format = ParagraphFormat(lineSpacing = lineSpacing),
            runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
        )
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph))
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private fun hit(offset: Int, id: ParagraphId = paragraphId) =
        TextHitResult(paragraphId = id, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = offset)

    private fun query(vararg answers: Pair<Document, TextHitResult?>): TextGeometryQuery = mockk {
        for ((document, result) in answers) {
            every { hitTestText(match { it === document }, pageId, point) } returns result
        }
    }

    @Test
    fun `without a basis the current document is hit`() {
        val current = document("가나다라마바")
        val resolution = resolveTextHit(query(current to hit(2)), current, null, pageId, point)

        assertThat(resolution.kind).isEqualTo(TextHitBasisKind.NONE)
        assertThat(resolution.document).isSameInstanceAs(current)
        assertThat(resolution.hit?.charOffset).isEqualTo(2)
    }

    @Test
    fun `a basis that is the current document hits the current document`() {
        val current = document("가나다라마바")
        val resolution = resolveTextHit(query(current to hit(2)), current, LayoutBasis(current), pageId, point)

        assertThat(resolution.kind).isEqualTo(TextHitBasisKind.SAME)
        assertThat(resolution.hit?.charOffset).isEqualTo(2)
    }

    @Test
    fun `a basis with the same paragraph text is hit on the basis layout`() {
        val basis = document("가나다라마바", lineSpacing = 1.0f)
        val current = document("가나다라마바", lineSpacing = 3.0f)
        val resolution = resolveTextHit(query(basis to hit(5), current to hit(2)), current, LayoutBasis(basis), pageId, point)

        assertThat(resolution.kind).isEqualTo(TextHitBasisKind.DISTINCT)
        assertThat(resolution.document).isSameInstanceAs(basis)
        assertThat(resolution.hit?.charOffset).isEqualTo(5)
    }

    @Test
    fun `a basis whose paragraph text differs falls back to the current document`() {
        val basis = document("가나다라마바")
        val current = document("가나X다라마바")
        val resolution = resolveTextHit(query(basis to hit(5), current to hit(2)), current, LayoutBasis(basis), pageId, point)

        assertThat(resolution.kind).isEqualTo(TextHitBasisKind.FALLBACK)
        assertThat(resolution.document).isSameInstanceAs(current)
        assertThat(resolution.hit?.charOffset).isEqualTo(2)
    }

    @Test
    fun `a basis whose paragraph is missing from the current document falls back to the current document`() {
        val otherId = ParagraphId.generate()
        val basis = document("가나다라마바", id = otherId)
        val current = document("가나다라마바")
        val resolution = resolveTextHit(
            query(basis to hit(5, otherId), current to hit(2)),
            current,
            LayoutBasis(basis),
            pageId,
            point
        )

        assertThat(resolution.kind).isEqualTo(TextHitBasisKind.FALLBACK)
        assertThat(resolution.hit?.paragraphId).isEqualTo(paragraphId)
        assertThat(resolution.hit?.charOffset).isEqualTo(2)
    }

    @Test
    fun `a basis miss stays a miss even when the current document would hit`() {
        val basis = document("가나다라마바")
        val current = document("가나다라마바", lineSpacing = 3.0f)
        val resolution = resolveTextHit(query(basis to null, current to hit(2)), current, LayoutBasis(basis), pageId, point)

        assertThat(resolution.kind).isEqualTo(TextHitBasisKind.DISTINCT)
        assertThat(resolution.hit).isNull()
    }

    @Test
    fun `layout bases are equal by document reference and print no document content`() {
        val basis = document("비밀 글자")
        val sameContent = document("비밀 글자")

        assertThat(LayoutBasis(basis)).isEqualTo(LayoutBasis(basis))
        assertThat(LayoutBasis(basis)).isNotEqualTo(LayoutBasis(sameContent))
        assertThat(LayoutBasis(basis).toString()).doesNotContain("비밀")
    }
}
