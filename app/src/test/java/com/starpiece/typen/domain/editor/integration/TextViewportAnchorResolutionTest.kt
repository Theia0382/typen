package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.captureTextViewportAnchor
import com.starpiece.typen.core.rendering.resolveTextViewportAnchor
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * [captureTextViewportAnchor] · [resolveTextViewportAnchor] — 페이지 명령 뒤 화면 유지의 내용 기준
 * 앵커가 용지 변경으로 글이 다른 장으로 흘러간 뒤에도 같은 글자 위로 다시 해상되고, 다른 흐름의 장으로
 * 넘어가지 않는지 실 [LayoutEngineImpl] 로 확인한다(ADR-0234).
 *
 * # 픽스처
 *
 * 한 줄 = 50,000 EMU, 문단 하나 = 한 줄(`MockSingleLineBreaker`). owner 흐름은 문단 "P1" … "P15",
 * 용지 높이 200,000 EMU → 한 장 4 줄 — owner(P1~P4) · E1(P5~P8) · E2(P9~P12) · E3(P13~P15). 그 뒤에 다른
 * 흐름의 PermanentPage "Q" 를 둔다(평탄 순서 owner · E1 · E2 · E3 · Q).
 *
 * 하이라이트 E2(평탄 순번 2)의 "P10" 위에 화면 중앙이 있을 때 owner 용지를 높이 400,000 EMU(한 장 8 줄)로
 * 바꾸면 chain 은 owner(P1~P8) · E1(P9~P15) 둘로 줄어 평탄 순서가 owner · E1 · Q 가 된다 — "P10" 은 E1 에
 * 있다. page 앵커의 평탄 순번 폴백(2)은 다른 흐름의 Q 에 떨어진다.
 */
class TextViewportAnchorResolutionTest {

    private val layoutEngine = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )
    private val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())

    /** owner(P1~P15 — 4 줄/장) 흐름 + 뒤에 다른 흐름 Q. 배치 완료 문서와 owner · Q 반환. */
    private fun laidOutDocument(): Triple<Document, PermanentPage, PermanentPage> {
        val (base, ownerId) = LayoutEngineV2Fixtures.overflowDocument15()
        val q = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L),
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "Q"))
        )
        val raw = Document(id = base.id, pages = base.pages + q, metadata = base.metadata)
        val laid = layoutEngine.layoutDocument(raw)
        val owner = laid.pages.first { it.id == ownerId } as PermanentPage
        return Triple(laid, owner, q)
    }

    /** "P10" 문단 offset 1 의 caret 사각형 왼쪽 위에서 (10,000, 20,000) EMU 떨어진 지점의 page 앵커. */
    private fun pageAnchorOnP10(doc: Document, owner: PermanentPage): Pair<ViewportAnchor, Cursor> {
        val p10 = owner.flow.paragraphs.first { it.plainText() == "P10" }
        val caret = layoutEngine.resolveCaretPosition(doc, p10.id, 1, CursorAffinity.Downstream)!!
        val anchor = ViewportAnchor(
            pageId = caret.pageId,
            pageIndex = doc.pages.indexOfFirst { it.id == caret.pageId },
            point = PointEMU(caret.rect.left + Emu(10_000L), caret.rect.top + Emu(20_000L))
        )
        return anchor to Cursor(p10.id, 1)
    }

    private fun applyTallerPaper(doc: Document, owner: PermanentPage): Document {
        val cursor = Cursor(owner.flow.paragraphs.first().id, 0)
        val result = editorEngine.execute(
            document = doc,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.ApplyPageSettings(
                pageId = owner.id,
                pageSettings = PageSettings(
                    pageSize = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 400_000L).pageSize,
                    margins = owner.pageSettings.margins
                )
            )
        )
        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        return result.document
    }

    @Test
    fun `용지를 키워 chain 이 줄어도 내용 앵커는 같은 흐름에서 보던 글자 위로 다시 해상된다`() {
        val (doc, owner, q) = laidOutDocument()
        // non-vacuity — 픽스처가 chain 3 개를 만들고 "P10" 이 둘째 자식(E2, 평탄 순번 2)에 있다.
        assertThat(owner.ephemeralPageIds).hasSize(3)
        val (pageAnchor, p10Cursor) = pageAnchorOnP10(doc, owner)
        assertThat(pageAnchor.pageId).isEqualTo(owner.ephemeralPageIds[1])
        assertThat(pageAnchor.pageIndex).isEqualTo(2)

        val text = captureTextViewportAnchor(doc, layoutEngine, pageAnchor)!!
        assertThat(text.paragraphId).isEqualTo(p10Cursor.paragraphId)

        val after = applyTallerPaper(doc, owner)
        val newOwner = after.pages.first { it.id == owner.id } as PermanentPage
        // non-vacuity — chain 이 하나로 줄어 평탄 순번 2 가 다른 흐름 Q 가 되었다.
        assertThat(newOwner.ephemeralPageIds).hasSize(1)
        assertThat(after.pages.map { it.id }).containsExactly(owner.id, newOwner.ephemeralPageIds[0], q.id).inOrder()

        val resolved = resolveTextViewportAnchor(after, layoutEngine, text)!!

        assertWithMessage("\"P10\" 은 한 장 8 줄 배치에서 첫 자식(평탄 순번 1)에 있다")
            .that(resolved.pageId).isEqualTo(newOwner.ephemeralPageIds[0])
        assertThat(resolved.pageIndex).isEqualTo(1)
        val hit = layoutEngine.hitTestText(after, resolved.pageId, resolved.point)!!
        assertWithMessage("다시 해상한 지점은 같은 문단 위다").that(hit.paragraphId).isEqualTo(p10Cursor.paragraphId)
    }

    @Test
    fun `내용 앵커는 caret 사각형 왼쪽 위에서 화면 중앙까지의 차이를 그대로 옮긴다`() {
        val (doc, owner, _) = laidOutDocument()
        val (pageAnchor, _) = pageAnchorOnP10(doc, owner)
        val text = captureTextViewportAnchor(doc, layoutEngine, pageAnchor)!!

        // 같은 문서에 되돌려 해상하면 원래 page 앵커와 같은 페이지 · 같은 점이다(왕복 항등).
        val roundTrip = resolveTextViewportAnchor(doc, layoutEngine, text)!!

        assertThat(roundTrip).isEqualTo(pageAnchor)
    }

    @Test
    fun `화면 중앙이 페이지 밖이면 내용 앵커는 없다`() {
        val (doc, owner, _) = laidOutDocument()
        val outside = ViewportAnchor(
            pageId = owner.ephemeralPageIds[1],
            pageIndex = 2,
            point = PointEMU(Emu(50_000L), Emu(-1_000_000L))
        )

        assertThat(captureTextViewportAnchor(doc, layoutEngine, outside)).isNull()
    }
}
