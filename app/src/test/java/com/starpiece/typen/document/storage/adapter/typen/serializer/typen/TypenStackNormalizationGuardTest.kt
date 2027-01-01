package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeForRecoveryDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest

/**
 * `.typen` reader 의 겹침 층 로드 정규화(`normalizedStacking`) 가드.
 *
 * writer 가 겹침 층(`StackingTier`) 값을 지키지 않은 구·외래 문서를
 * [TypenDocumentSerializer.open] / [TypenDocumentSerializer.openForRecovery]
 * 로 읽으면, 구 실효 순서(옛 `zOrder` 오름차순, 동률은 리스트 순서)를 보존한 채 각
 * element 의 `zOrder` 가 자기 겹침 층 값으로 재배정됨을 검증한다.
 */
class TypenStackNormalizationGuardTest : BaseTest() {

    private val referenceKey = "media/img-normalization-guard.png"
    private val serializer = testTypenSerializer()

    private val sampleBounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100_000), bottom = Emu(100_000))

    private fun image(zOrder: Int, idHint: String): ImageElement = testImage(
        id = ElementId(idHint),
        bounds = sampleBounds,
        zOrder = zOrder,
        media = testMedia(referenceKey),
        mimeType = "image/png"
    )

    private fun stroke(zOrder: Int, idHint: String): StrokeElement = testStroke(
        id = ElementId(idHint),
        bounds = sampleBounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = Emu(0), y = Emu(0), pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = Emu(100_000), y = Emu(100_000), pressure = 0.5f, timestamp = 1L)
        )
    )

    private fun shape(zOrder: Int, idHint: String): ShapeElement = ShapeElement(
        id = ElementId(idHint),
        bounds = sampleBounds,
        zOrder = zOrder,
        shapeType = ShapeType.LINE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(sampleBounds.left, sampleBounds.top),
                PointEMU(sampleBounds.right, sampleBounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

    private fun wrapInDocument(overlays: List<PageElement>): Document {
        val initialRun = Run(id = RunId.generate(), text = "", format = TextFormat())
        val initialParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(initialRun)
        )
        val flow = TextFlow(paragraphs = listOf(initialParagraph))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private fun serializedBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    // G-S3-1
    @Test
    fun `구 문서의 이미지 손글씨 도형이 전부 zOrder 0 이면 로드 시 리스트 순서를 보존한 채 겹침 층 값으로 재배정된다`() {
        val i = image(zOrder = 0, idHint = "I")
        val k = stroke(zOrder = 0, idHint = "K")
        val s = shape(zOrder = 0, idHint = "S")
        val bytes = serializedBytes(wrapInDocument(listOf(i, k, s)))

        val restored = serializer.deserializeDocument(ByteArrayInputStream(bytes))
        val overlays = (restored.pages.first() as PermanentPage).overlays

        assertThat(overlays.map { it.id.raw }).containsExactly("I", "K", "S").inOrder()
        assertThat(overlays.map { it.zOrder }).containsExactly(0, 1, 0).inOrder()
    }

    // G-S3-2
    @Test
    fun `외래 문서의 겹침 층 규칙 위반 zOrder 는 옛 값 오름차순으로 재정렬된 뒤 겹침 층 값으로 재배정된다`() {
        val k = stroke(zOrder = 0, idHint = "K")
        val s = shape(zOrder = 5, idHint = "S")
        val i = image(zOrder = 3, idHint = "I")
        val bytes = serializedBytes(wrapInDocument(listOf(k, s, i)))

        val restored = serializer.deserializeDocument(ByteArrayInputStream(bytes))
        val overlays = (restored.pages.first() as PermanentPage).overlays

        assertThat(overlays.map { it.id.raw }).containsExactly("K", "I", "S").inOrder()
        assertThat(overlays.map { it.zOrder }).containsExactly(1, 0, 0).inOrder()
    }

    // G-S3-3
    @Test
    fun `deserializeForRecovery 도 같은 겹침 층 정규화를 적용한다`() {
        val i = image(zOrder = 0, idHint = "I")
        val k = stroke(zOrder = 0, idHint = "K")
        val s = shape(zOrder = 0, idHint = "S")
        val bytes = serializedBytes(wrapInDocument(listOf(i, k, s)))

        val restored = serializer.deserializeForRecoveryDocument(ByteArrayInputStream(bytes))
        val overlays = (restored.pages.first() as PermanentPage).overlays

        assertThat(overlays.map { it.id.raw }).containsExactly("I", "K", "S").inOrder()
        assertThat(overlays.map { it.zOrder }).containsExactly(0, 1, 0).inOrder()
    }

    // L-S3-1 — 인접 대조 leg: 이미 정규형인 문서는 로드 정규화가 항등이다.
    @Test
    fun `이미 겹침 층 정규형인 문서는 로드 후 순서와 값이 그대로다`() {
        val s = shape(zOrder = 0, idHint = "S")
        val k = stroke(zOrder = 1, idHint = "K")
        val i = image(zOrder = 0, idHint = "I")
        val bytes = serializedBytes(wrapInDocument(listOf(s, k, i)))

        val restored = serializer.deserializeDocument(ByteArrayInputStream(bytes))
        val overlays = (restored.pages.first() as PermanentPage).overlays

        assertThat(overlays.map { it.id.raw }).containsExactly("S", "K", "I").inOrder()
        assertThat(overlays.map { it.zOrder }).containsExactly(0, 1, 0).inOrder()
    }

    // T-S3-7 — 순서 연산 결과(정규형, 리스트상 손글씨가 도형·이미지 앞에 섞인 배열)는
    // 저장 → 불러오기 뒤 리스트 순서와 값이 그대로다. 리스트를 겹침 층으로 재정렬하지
    // 않음을 raw 리스트 순서로 확인한다.
    @Test
    fun `순서 연산 결과인 정규형 overlays 는 저장 후 불러와도 리스트 순서와 값이 그대로다`() {
        val k1 = stroke(zOrder = 1, idHint = "K1")
        val i0 = image(zOrder = 0, idHint = "I0")
        val s0 = shape(zOrder = 0, idHint = "S0")
        val s2 = shape(zOrder = 0, idHint = "S2")
        val k2 = stroke(zOrder = 1, idHint = "K2")
        val bytes = serializedBytes(wrapInDocument(listOf(k1, i0, s0, s2, k2)))

        val restored = serializer.deserializeDocument(ByteArrayInputStream(bytes))
        val overlays = (restored.pages.first() as PermanentPage).overlays

        assertThat(overlays.map { it.id.raw }).containsExactly("K1", "I0", "S0", "S2", "K2").inOrder()
        assertThat(overlays.map { it.zOrder }).containsExactly(1, 0, 0, 0, 1).inOrder()
    }
}
