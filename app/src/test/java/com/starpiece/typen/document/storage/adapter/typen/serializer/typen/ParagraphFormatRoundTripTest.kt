package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * 문단 서식(정렬 · 줄 간격 · 첫 줄 들여쓰기)이 .typen 컨테이너 저장 → 재열기에서 그대로 보존되는지.
 *
 * 직렬화 코드는 [ParagraphFormat] 을 document.json 에 그대로 싣는다 — 이 테스트는 컨테이너 경로 전체의 왕복을
 * 봉인한다(단락 앞뒤 간격의 모델 단위 JSON 왕복은 `ParagraphFormatSpaceTest` 가 잰다). 정렬 4종 · 줄 간격 1.0 이 아닌 값 · 양수와 음수
 * 들여쓰기 문단을 한 문서에 담아 저장 전후 문단별 서식을 비교한다.
 */
class ParagraphFormatRoundTripTest : BaseTest() {

    private val serializer = testTypenSerializer()

    private fun roundTrip(document: Document): Document {
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)
        return serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))
    }

    @Test
    fun `alignment line spacing and first line indent survive save and reopen`() {
        val formats = listOf(
            ParagraphFormat(alignment = TextAlignment.LEFT, lineSpacing = 1.15f),
            ParagraphFormat(alignment = TextAlignment.CENTER, lineSpacing = 1.5f),
            ParagraphFormat(alignment = TextAlignment.RIGHT, lineSpacing = 2.0f, firstLineIndent = Emu(285_750L)),
            ParagraphFormat(alignment = TextAlignment.JUSTIFY, lineSpacing = 3.0f, firstLineIndent = Emu(-114_300L))
        )
        val paragraphs = formats.mapIndexed { index, format ->
            Paragraph(ParagraphId.generate(), format, listOf(Run(RunId.generate(), "문단 $index", TextFormat())))
        }
        val page = PermanentPage(PageId.generate(), PageSettings.DEFAULT, emptyList(), TextFlow(paragraphs), emptyList())
        val document = Document(DocumentId.generate(), listOf(page), null)

        val restored = roundTrip(document)
        val restoredParagraphs = (restored.pages.single { it.id == page.id } as PermanentPage).flow.paragraphs

        assertWithMessage("재열기 문단 수").that(restoredParagraphs).hasSize(formats.size)
        restoredParagraphs.forEachIndexed { index, paragraph ->
            assertWithMessage("문단 $index 의 id").that(paragraph.id).isEqualTo(paragraphs[index].id)
            assertWithMessage("문단 $index 의 서식").that(paragraph.format).isEqualTo(formats[index])
        }
    }
}
