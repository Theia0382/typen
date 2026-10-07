package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.json.decodeFromStream
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 이미지 미디어의 `document.json` 형상과 컨테이너 참조 검사 봉인 가드.
 *
 * [ImageElement.media] 는 직렬 이름 `referenceKey` 의 contextual 값이다. 이 클래스는 두 성질을 봉인한다.
 *
 * - **wire 형상 불변 (G7)**: 이미지 element 의 `document.json` 은 참조 키 문자열을 직접 가진 element 와 한
 *   글자도 다르지 않다(`.dnote` 형식 2.7). 기대 JSON 은 수기 리터럴이다.
 * - **누락 항목 거부의 분류 (G6)**: 참조 키의 media 항목이 없는 컨테이너는 `document.json` 해석 안에서
 *   거부되며, 그 예외는 해석 실패([com.starpiece.docunote.domain.exception.DeserializationException])로
 *   감싸이지 않고 [CorruptedContainerException] 그대로 나온다.
 */
class ImageMediaContainerGuardTest {

 private val imageBytes = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55)

 private fun imageElement(referenceKey: String, bytes: ByteArray): ImageElement = ImageElement(
 id = ElementId("image-guard-1"),
 bounds = RectEMU(left = 0, top = 0, right = 5000, bottom = 4000),
 zOrder = 0,
 media = ImageMedia(referenceKey, MediaBytes(bytes)),
 mimeType = "image/png"
 )

 private fun documentWith(element: ImageElement): Document {
 val empty = Document.createEmpty()
 val page = empty.pages.first() as PermanentPage
 val withImage = PermanentPage(
 id = page.id,
 pageSettings = page.pageSettings,
 overlays = listOf(element),
 flow = page.flow,
 ephemeralPageIds = page.ephemeralPageIds
 )
 return Document(id = empty.id, pages = listOf(withImage), metadata = empty.metadata)
 }

 /** 참조 키 → 바이트를 공급하는 조회기로 만든 직렬화기 — media 항목이 실린 정상 컨테이너를 쓴다. */
 private fun containerOf(document: Document, key: String, bytes: ByteArray): ByteArray {
 val resolver = object : ImageByteSourceResolver {
 override fun resolveBytes(referenceKey: String): ByteArray? =
 if (referenceKey == key) bytes else null
 }
 val output = ByteArrayOutputStream()
 DnoteDocumentSerializer(imageByteSourceResolver = resolver).serialize(document, output)
 return output.toByteArray()
 }

 /** [container] 에서 [entryName] 항목만 뺀 ZIP — 나머지 항목은 이름 · 방식 · 바이트를 그대로 옮긴다. */
 private fun withoutEntry(container: ByteArray, entryName: String): ByteArray {
 val output = ByteArrayOutputStream()
 ZipInputStream(ByteArrayInputStream(container)).use { input ->
 ZipOutputStream(output).use { zip ->
 while (true) {
 val entry = input.nextEntry ?: break
 val body = input.readBytes()
 if (entry.name == entryName) continue
 val copy = ZipEntry(entry.name).apply {
 method = entry.method
 if (entry.method == ZipEntry.STORED) {
 size = body.size.toLong()
 compressedSize = body.size.toLong()
 crc = CRC32().apply { update(body) }.value
 }
 }
 zip.putNextEntry(copy)
 zip.write(body)
 zip.closeEntry()
 }
 }
 }
 return output.toByteArray()
 }

 // ============================================================
 // G7 — wire 형상 불변
 // ============================================================

 @Test
 fun `G7 이미지 element 의 document_json 형상은 참조 키 문자열 그대로다`() {
 val element: PageElement = imageElement("media/img-wire.png", imageBytes)

 val encoded = DnoteDocumentSerializer.documentWriteJson()
 .encodeToString(PageElement.serializer(), element)

 assertThat(encoded).isEqualTo(
 """{"type":"image","id":"image-guard-1",""" +
 """"bounds":{"left":0,"top":0,"right":5000,"bottom":4000},"zOrder":0,""" +
 """"referenceKey":"media/img-wire.png","mimeType":"image/png",""" +
 """"transform":{"offsetX":0,"offsetY":0,"rotation":0.0,"scaleX":1.0,"scaleY":1.0},""" +
 """"style":{"border":null,"crop":null}}"""
 )
 }

 // ============================================================
 // G6 — 누락 항목 거부의 분류
 // ============================================================

 @Test
 fun `G6 media 항목이 없는 컨테이너는 CorruptedContainerException 으로 거부된다`() {
 val key = "media/img-guard.png"
 val container = withoutEntry(containerOf(documentWith(imageElement(key, imageBytes)), key, imageBytes), key)

 val thrown = assertThrows(CorruptedContainerException::class.java) {
 DnoteDocumentSerializer().deserialize(ByteArrayInputStream(container))
 }

 assertThat(thrown).hasMessageThat().contains("referenceKey=$key")
 }

 @Test
 fun `G6 대조 - media 항목이 있는 컨테이너는 그 바이트를 element 에 붙여 읽는다`() {
 val key = "media/img-guard.png"
 val container = containerOf(documentWith(imageElement(key, imageBytes)), key, imageBytes)

 val restored = DnoteDocumentSerializer().deserialize(ByteArrayInputStream(container))

 val image = (restored.pages.first() as PermanentPage).overlays.single() as ImageElement
 assertThat(image.referenceKey).isEqualTo(key)
 assertThat(image.media.bytes.contentEquals(MediaBytes(byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55)))).isTrue()
 }

 @Test
 fun `G6 읽기 Json 은 항목이 없는 참조 키에서 CorruptedContainerException 을 그대로 던진다`() {
 val json = """{"type":"image","id":"image-guard-1",""" +
 """"bounds":{"left":0,"top":0,"right":5000,"bottom":4000},"zOrder":0,""" +
 """"referenceKey":"media/img-absent.png","mimeType":"image/png"}"""

 assertThrows(CorruptedContainerException::class.java) {
 DnoteDocumentSerializer.documentReadJson(entries = emptyMap())
 .decodeFromString(PageElement.serializer(), json)
 }
 }

 @Test
 fun `같은 컨테이너의 같은 참조 키는 한 미디어 인스턴스를 공유한다`() {
 val key = "media/img-shared.png"
 val json = """[{"type":"image","id":"a","bounds":{"left":0,"top":0,"right":10,"bottom":10},""" +
 """"zOrder":0,"referenceKey":"$key","mimeType":"image/png"},""" +
 """{"type":"image","id":"b","bounds":{"left":0,"top":0,"right":10,"bottom":10},""" +
 """"zOrder":0,"referenceKey":"$key","mimeType":"image/png"}]"""

 val decoded = DnoteDocumentSerializer.documentReadJson(entries = mapOf(key to imageBytes))
 .decodeFromStream<List<PageElement>>(ByteArrayInputStream(json.toByteArray()))

 val (first, second) = decoded.map { it as ImageElement }
 assertThat(first.media).isSameInstanceAs(second.media)
 }
}
