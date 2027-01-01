package com.starpiece.typen.typography.adapter.android

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.VerticalDirection
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 레이아웃 질의(caret · hit test · 선택 · 시각 라인 · 상하 이웃)가 문단 정렬 · 첫 줄 들여쓰기 ·
 * 양쪽 정렬로 그려진 글자와 같은 X 를 쓰는지 — 공개 질의만으로 단언하는 수정 가드.
 *
 * 조립: 실 [LineBreaker] + [MockTextMeasurement](글자당 1,000 EMU, 줄 높이 50,000). 페이지
 * 12,000 × 400,000 EMU, 여백 왼쪽 1,000 · 오른쪽 1,000 · 위 2,000 → contentArea left 1,000 · top 2,000 ·
 * 폭 10,000 (양쪽 정렬 케이스만 폭 10,500). 첫 줄 탭 y = 2,000 + 25,000 = 27,000.
 *
 * 기대값은 손으로 계산한 리터럴이다 — "abcd"(4,000) CENTER 의 줄 시작 X = (10,000 − 4,000)/2 = 3,000,
 * RIGHT = 6,000. 정렬을 모르는 질의는 줄 시작 X 를 0 으로 보므로 이 리터럴과 어긋난다.
 */
class LayoutEngineImplAlignmentGeometryGuardTest {

    private val engine = LayoutEngineImpl(MockTextMeasurement(), LineBreaker(MockTextMeasurement(), TestFormulaFonts), formulaFonts = TestFormulaFonts, logger = NoOpLogger)
    private val firstLineY = 27_000L

    private fun settings(pageWidth: Long = 12_000L) = PageSettings(
        pageSize = PageSize(widthEmu = Emu(pageWidth), heightEmu = Emu(400_000L)),
        margins = PageMargins(top = Emu(2_000L), right = Emu(1_000L), bottom = Emu(0L), left = Emu(1_000L))
    )

    private fun para(text: String, alignment: TextAlignment = TextAlignment.LEFT, firstLineIndent: Long = 0L): Paragraph =
        LayoutEngineV2Fixtures.paragraph(text = text, format = ParagraphFormat(alignment = alignment, firstLineIndent = Emu(firstLineIndent)))

    private fun docOf(vararg paragraphs: Paragraph, pageWidth: Long = 12_000L): Document =
        LayoutEngineV2Fixtures.document(
            pages = listOf(LayoutEngineV2Fixtures.permanentPage(pageSettings = settings(pageWidth), paragraphs = paragraphs.toList()))
        )

    private fun Document.pageId() = pages.first().id

    // ---------------------------------------------------------------- caret

    @Test
    fun `caret x of a single line centered or right aligned paragraph includes the alignment offset`() {
        val center = para("abcd", TextAlignment.CENTER)
        val right = para("abcd", TextAlignment.RIGHT)
        val left = para("abcd")

        // 대조 — LEFT: 1,000 + 0 + 1,000. 정렬 leg 보다 먼저 확인해 정렬을 모르는 산식에서도 통과를 관측한다.
        assertThat(engine.resolveCaretPosition(docOf(left), left.id, 1, CursorAffinity.Downstream)!!.rect.left)
            .isEqualTo(Emu(2_000L))
        // 1,000(contentArea.left) + 3,000(CENTER 시작) + 1,000(글자 1개)
        assertThat(engine.resolveCaretPosition(docOf(center), center.id, 1, CursorAffinity.Downstream)!!.rect.left)
            .isEqualTo(Emu(5_000L))
        // 1,000 + 6,000(RIGHT 시작) + 1,000
        assertThat(engine.resolveCaretPosition(docOf(right), right.id, 1, CursorAffinity.Downstream)!!.rect.left)
            .isEqualTo(Emu(8_000L))
    }

    // ---------------------------------------------------------------- hit test

    @Test
    fun `tap on a centered line maps through the line start`() {
        val center = para("abcd", TextAlignment.CENTER)
        val doc = docOf(center)

        // 글자 'b' 안: 1,000 + 3,000 + 1,500 → 줄 안 1,500 → 1 글자
        assertThat(engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(5_500L), Emu(firstLineY)))!!.charOffset).isEqualTo(1)
        // 줄 시작 왼쪽 빈 곳: 줄 안 X 음수 → 줄 시작
        assertThat(engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(2_000L), Emu(firstLineY)))!!.charOffset).isEqualTo(0)
        // 줄 끝 오른쪽 빈 곳 → 줄 끝
        assertThat(engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(10_000L), Emu(firstLineY)))!!.charOffset).isEqualTo(4)
    }

    @Test
    fun `tap on a left aligned line is unchanged`() {
        val left = para("abcd")
        val doc = docOf(left)
        // 1,000 + 1,500 → 1 글자
        assertThat(engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(2_500L), Emu(firstLineY)))!!.charOffset).isEqualTo(1)
    }

    // ---------------------------------------------------------------- selection

    @Test
    fun `selection rectangle of a right aligned line includes the alignment offset`() {
        // 대조 — LEFT: 1,000 + 1,000 · 1,000 + 3,000 (정렬 leg 보다 먼저)
        val left = para("abcd")
        val leftRect = engine.resolveSelectionBounds(docOf(left), left.id, 1, left.id, 3).single().rects.single()
        assertThat(leftRect.left).isEqualTo(Emu(2_000L))
        assertThat(leftRect.right).isEqualTo(Emu(4_000L))

        val right = para("abcd", TextAlignment.RIGHT)
        val rect = engine.resolveSelectionBounds(docOf(right), right.id, 1, right.id, 3).single().rects.single()
        // 1,000 + 6,000 + 1,000 · 1,000 + 6,000 + 3,000
        assertThat(rect.left).isEqualTo(Emu(8_000L))
        assertThat(rect.right).isEqualTo(Emu(10_000L))
    }

    // ---------------------------------------------------------------- vertical move

    @Test
    fun `moving down into a centered line keeps the visual column`() {
        val upper = para("abcdefgh")
        val lowerCenter = para("ab", TextAlignment.CENTER)
        val doc = docOf(upper, lowerCenter)

        val goal = engine.locateVisualLine(doc, upper.id, 5, CursorAffinity.Downstream)!!.xInContent
        assertThat(goal.value).isEqualTo(5_000L)
        // 아래 줄 "ab" CENTER 시작 4,000 → 줄 안 1,000 → offset 1
        val neighbor = engine.resolveVerticalNeighbor(doc, upper.id, 5, CursorAffinity.Downstream, VerticalDirection.Down, goal)!!
        assertThat(neighbor.paragraphId).isEqualTo(lowerCenter.id)
        assertThat(neighbor.charOffset).isEqualTo(1)
        // 그 자리의 시각 열도 같은 5,000
        assertThat((engine.locateVisualLine(doc, lowerCenter.id, 1, CursorAffinity.Downstream)!!.xInContent).value).isEqualTo(5_000L)
    }

    @Test
    fun `moving down into a left aligned short line lands at its end`() {
        val upper = para("abcdefgh")
        val lowerLeft = para("ab")
        val doc = docOf(upper, lowerLeft)
        val neighbor = engine.resolveVerticalNeighbor(doc, upper.id, 5, CursorAffinity.Downstream, VerticalDirection.Down, Emu(5_000L))!!
        assertThat(neighbor.charOffset).isEqualTo(2)
    }

    // ---------------------------------------------------------------- justify

    /**
     * 본문 10,500, 12 글자 → 첫 줄 10 글자(10,000) · 둘째 줄 2 글자. 첫 줄 slack 500 / 간격 9 = 55.
     */
    @Test
    fun `justified line spreads the slack between units for caret and tap`() {
        val justified = para("가나다라마바사아자차카타", TextAlignment.JUSTIFY)
        val doc = docOf(justified, pageWidth = 12_500L)

        // 대조 — 마지막 줄은 왼쪽 정렬: offset 11 = 1,000 + 1,000 (간격 leg 보다 먼저)
        assertThat(engine.resolveCaretPosition(doc, justified.id, 11, CursorAffinity.Downstream)!!.rect.left).isEqualTo(Emu(2_000L))
        // offset 5: 1,000 + 5,000 + 5 × 55
        assertThat(engine.resolveCaretPosition(doc, justified.id, 5, CursorAffinity.Downstream)!!.rect.left).isEqualTo(Emu(6_275L))
        // 첫 줄 끝(Upstream 10): 1,000 + 10,000 + 9 × 55
        assertThat(engine.resolveCaretPosition(doc, justified.id, 10, CursorAffinity.Upstream)!!.rect.left).isEqualTo(Emu(11_495L))
        // 줄 안 5,175 — 단위 4 의 오른쪽(4,000 + 220 + 1,000 = 5,220)이 넘으므로 4 단위만 들어간다
        assertThat(engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(6_175L), Emu(firstLineY)))!!.charOffset).isEqualTo(4)
        // 왕복 — offset 5 의 caret X(6,275)를 탭하면 offset 5
        assertThat(engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(6_275L), Emu(firstLineY)))!!.charOffset).isEqualTo(5)
    }

    /**
     * 위 문단 "abcdefghij"(LEFT, 10,000) 끝에서 ↓ — 아래 양쪽 정렬 첫 줄의 시각 끝은 10,000 + 9 × 55 = 10,495.
     * 목표 X 10,200 은 글자 폭 합(10,000)은 넘지만 시각 끝 안이라 줄 끝으로 접히지 않고 단위 9(왼쪽
     * 9,000 + 495 = 9,495, 오른쪽 10,495) 앞 경계 offset 9 에 착지한다.
     */
    @Test
    fun `moving down into a justified line uses its visual end not its glyph width`() {
        val upper = para("abcdefghij")
        val justified = para("가나다라마바사아자차카타", TextAlignment.JUSTIFY)
        val doc = docOf(upper, justified, pageWidth = 12_500L)

        val neighbor = engine.resolveVerticalNeighbor(
            doc, upper.id, 10, CursorAffinity.Downstream, VerticalDirection.Down, Emu(10_200L)
        )!!
        assertThat(neighbor.paragraphId).isEqualTo(justified.id)
        assertThat(neighbor.charOffset).isEqualTo(9)
    }

    // ---------------------------------------------------------------- first line indent

    @Test
    fun `first line indent moves the first line caret`() {
        val indented = para("abcd", firstLineIndent = 2_000L)
        // 1,000 + 2,000
        assertThat(engine.resolveCaretPosition(docOf(indented), indented.id, 0, CursorAffinity.Downstream)!!.rect.left)
            .isEqualTo(Emu(3_000L))
    }

    @Test
    fun `glyph drawn in the left margin by a hanging first line is hit`() {
        val hanging = para("abcd", firstLineIndent = -1_000L)
        val doc = docOf(hanging)
        // 'a' 는 page-local [0, 1,000) 에 그려진다 — contentArea 밖 왼쪽 여백
        val hit = engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(500L), Emu(firstLineY)))
        assertThat(hit).isNotNull()
        assertThat(hit!!.charOffset).isEqualTo(0)
        assertThat(engine.resolveCaretPosition(doc, hanging.id, 0, CursorAffinity.Downstream)!!.rect.left).isEqualTo(Emu(0L))
    }

    @Test
    fun `left margin stays inert for a paragraph without indent`() {
        val plain = para("abcd")
        val doc = docOf(plain)
        assertThat(engine.hitTestText(doc, doc.pageId(), PointEMU(Emu(500L), Emu(firstLineY)))).isNull()
    }
}
