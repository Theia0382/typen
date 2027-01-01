package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.CorruptedContainerException
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.RectEMU
import kotlinx.serialization.json.decodeFromStream
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.model.domain.testing.mediaBytes
import com.starpiece.typen.document.model.domain.testing.testMedia
import kotlinx.serialization.builtins.ListSerializer

/**
 * 이미지 element 의 `document.json` 형상과 media 항목 참조 검사 봉인 가드.
 *
 * 이미지 element 의 원본 키([ImageElement.body])는 `document.json` 에 항목 이름(`referenceKey`)으로 쓰인다. 이 클래스는
 * 두 성질을 봉인한다.
 *
 * - **wire 형상 불변 (G7)**: 이미지 element 의 `document.json` 은 참조 키 문자열을 직접 가진 element(형식 2.7 의 기점 앱)와
 *   한 글자도 다르지 않다(`.typen` 형식 2.7). 기대 JSON 은 수기 리터럴이다.
 * - **누락 항목 거부의 분류 (G6)**: 참조 키의 media 항목이 없는 컨테이너는 `document.json` 해석 안에서
 *   거부되며, 그 예외는 해석 실패([com.starpiece.typen.document.DeserializationException])로
 *   감싸이지 않고 [CorruptedContainerException] 그대로 나온다.
 */
class ImageMediaContainerGuardTest : BaseTest() {

 private val imageBytes = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55)

 private fun imageElement(referenceKey: String, bytes: ByteArray): ImageElement = testImage(
 id = ElementId("image-guard-1"),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(5000), bottom = Emu(4000)),
 zOrder = 0,
 media = testMedia(referenceKey, bytes),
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

 /** [document] 의 정상 컨테이너 — 이미지 원본 바이트(본문 저장소)가 media 항목으로 실린다. */
 private fun containerOf(document: Document): ByteArray {
 val output = ByteArrayOutputStream()
 testTypenSerializer().serialize(document, output)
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

 val encoded = testOverlayWriteJson()
 .encodeToString(PageElementSerializer, element)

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
 val container = withoutEntry(containerOf(documentWith(imageElement(key, imageBytes))), key)

 val thrown = assertThrows(CorruptedContainerException::class.java) {
 testTypenSerializer().deserializeDocument(ByteArrayInputStream(container))
 }

 assertThat(thrown).hasMessageThat().contains("referenceKey=$key")
 }

 @Test
 fun `G6 대조 - media 항목이 있는 컨테이너는 그 바이트를 이미지 원본으로 고정해 읽는다`() {
 val key = "media/img-guard.png"
 val container = containerOf(documentWith(imageElement(key, imageBytes)))

 val restored = testTypenSerializer().deserializeDocument(ByteArrayInputStream(container))

 val image = (restored.pages.first() as PermanentPage).overlays.single() as ImageElement
 assertThat(image.body.raw).isEqualTo(key)
 assertThat(image.mediaBytes.contentEquals(MediaBytes(byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55)))).isTrue()
 }

 @Test
 fun `G6 읽기 Json 은 항목이 없는 참조 키에서 CorruptedContainerException 을 그대로 던진다`() {
 val json = """{"type":"image","id":"image-guard-1",""" +
 """"bounds":{"left":0,"top":0,"right":5000,"bottom":4000},"zOrder":0,""" +
 """"referenceKey":"media/img-absent.png","mimeType":"image/png"}"""

 assertThrows(CorruptedContainerException::class.java) {
 testOverlayReadJson(entries = emptyMap())
 .decodeFromString(PageElementSerializer, json)
 }
 }

 @Test
 fun `같은 컨테이너의 같은 참조 키는 한 원본 키 인스턴스를 공유한다`() {
 val key = "media/img-shared.png"
 val json = """[{"type":"image","id":"a","bounds":{"left":0,"top":0,"right":10,"bottom":10},""" +
 """"zOrder":0,"referenceKey":"$key","mimeType":"image/png"},""" +
 """{"type":"image","id":"b","bounds":{"left":0,"top":0,"right":10,"bottom":10},""" +
 """"zOrder":0,"referenceKey":"$key","mimeType":"image/png"}]"""

 val decoded = testOverlayReadJson(entries = mapOf(key to imageBytes))
 .decodeFromStream(ListSerializer(PageElementSerializer), ByteArrayInputStream(json.toByteArray()))

 val (first, second) = decoded.map { it as ImageElement }
 assertThat(first.body).isSameInstanceAs(second.body)
 }
}
