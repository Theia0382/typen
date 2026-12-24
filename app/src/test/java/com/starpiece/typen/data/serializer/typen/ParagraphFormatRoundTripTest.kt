package com.starpiece.typen.data.serializer.typen

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.BaseTest
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.TextAlignment
import com.starpiece.typen.core.document.testing.TestImageLodEncoder
import com.starpiece.typen.deserializeDocument
import com.starpiece.typen.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.typen.serialize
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

    private val serializer = TypenDocumentSerializer(TestImageLodEncoder)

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
            ParagraphFormat(alignment = TextAlignment.RIGHT, lineSpacing = 2.0f, firstLineIndent = 285_750L),
            ParagraphFormat(alignment = TextAlignment.JUSTIFY, lineSpacing = 3.0f, firstLineIndent = -114_300L)
        )
        val paragraphs = formats.mapIndexed { index, format ->
            LayoutEngineV2Fixtures.paragraph(text = "문단 $index", format = format)
        }
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = paragraphs)
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val restored = roundTrip(document)
        val restoredParagraphs = (restored.pages.single { it.id == page.id } as PermanentPage).flow.paragraphs

        assertWithMessage("재열기 문단 수").that(restoredParagraphs).hasSize(formats.size)
        restoredParagraphs.forEachIndexed { index, paragraph ->
            assertWithMessage("문단 $index 의 id").that(paragraph.id).isEqualTo(paragraphs[index].id)
            assertWithMessage("문단 $index 의 서식").that(paragraph.format).isEqualTo(formats[index])
        }
    }
}
