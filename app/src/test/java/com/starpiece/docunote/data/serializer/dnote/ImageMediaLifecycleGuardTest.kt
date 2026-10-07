package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.ReachabilityProbe
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.exception.SerializationException
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.zip.ZipInputStream

/**
 * 이미지 원본 바이트의 수명 가드 — 바이트는 그것을 가진 문서 값이 도달 가능한 동안만 산다.
 *
 * 이미지 element 가 자기 미디어([ImageElement.media])를 가지므로, 바이트의 회수 단위는 그 element 를 쥔 문서
 * 값(현재 문서 · Undo/redo 스냅샷 · 진행 중인 저장 · 단발 연산)의 도달성과 같다. 이 클래스는 네 성질을 지킨다.
 *
 * - **G1 단발 연산 회수**: 로드한 문서 값을 놓으면 그 이미지 바이트도 해제된다 — 읽기 경로(직렬화기 · 읽기 serializer)가
 *   바이트를 붙들지 않는다.
 * - **G1 편집 이력 보유**: 현재 문서에서 지운 이미지라도 편집 엔진의 Undo 이력이 쥐는 동안은 살아 있고, 엔진을
 *   놓으면 해제된다.
 * - **G2 Undo 복원 저장**: 지운 이미지를 Undo 로 되살린 문서를 저장하면 그 바이트가 media 항목으로 실려 다시 열린다.
 * - **G3 같은 참조 키의 다른 바이트**: 한 문서에서 같은 참조 키의 element 들이 서로 다른 바이트를 가지면 저장이
 *   실패한다 — 한쪽을 조용히 버리지 않는다.
 *
 * 회수 관측은 [ReachabilityProbe] 로 한다(판별력: `ReachabilityProbeTest`). 관측 대상은 이미지 바이트 래퍼
 * ([MediaBytes]) 다 — 원본 배열은 래퍼 밖에서 그 래퍼를 만든 읽기 호출의 지역 값만 쥔다.
 */
class ImageMediaLifecycleGuardTest {

    private val serializer = DnoteDocumentSerializer()

    /** 대조 leg 가 강한 참조를 쥐는 자리 — 테스트 함수 지역 변수가 아닌 필드. */
    private var held: Any? = null

    private fun bytesA(): ByteArray = byteArrayOf(0x0A, 0x1A, 0x2A, 0x3A)

    private fun bytesB(): ByteArray = byteArrayOf(0x0B, 0x1B, 0x2B)

    private fun image(id: String, media: ImageMedia): ImageElement = ImageElement(
        id = ElementId(id),
        bounds = RectEMU(left = 0, top = 0, right = 5000, bottom = 4000),
        zOrder = 0,
        media = media,
        mimeType = "image/png"
    )

    private fun documentWith(overlays: List<PageElement>): Document {
        val empty = Document.createEmpty()
        val page = empty.pages.first() as PermanentPage
        val withOverlays = PermanentPage(
            id = page.id,
            pageSettings = page.pageSettings,
            overlays = overlays,
            flow = page.flow,
            ephemeralPageIds = page.ephemeralPageIds
        )
        return Document(id = empty.id, pages = listOf(withOverlays), metadata = empty.metadata)
    }

    private fun containerOf(document: Document): ByteArray {
        val output = ByteArrayOutputStream()
        serializer.serialize(document, output)
        return output.toByteArray()
    }

    private fun read(container: ByteArray): Document = serializer.deserialize(ByteArrayInputStream(container))

    private fun imagesOf(document: Document): List<ImageElement> =
        document.pages.flatMap { it.overlays }.filterIsInstance<ImageElement>()

    private fun mediaEntryNames(container: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(container)).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (entry.name.startsWith("media/")) names += entry.name
            }
        }
        return names
    }

    // ============================================================
    // G1 — 단발 연산 회수
    // ============================================================

    private fun container(): ByteArray =
        containerOf(documentWith(listOf(image("image-g1", ImageMedia("media/img-g1.png", MediaBytes(bytesA()))))))

    /** 컨테이너를 읽어 이미지 바이트의 약한 참조만 돌려준다 — 읽은 문서 값은 이 함수 밖으로 나가지 않는다. */
    private fun loadAndDrop(container: ByteArray): WeakReference<MediaBytes> =
        WeakReference(imagesOf(read(container)).single().media.bytes)

    /** 컨테이너를 읽어 문서 값을 [held] 에 쥐고 이미지 바이트의 약한 참조를 돌려준다. */
    private fun loadAndHold(container: ByteArray): WeakReference<MediaBytes> {
        val document = read(container)
        held = document
        return WeakReference(imagesOf(document).single().media.bytes)
    }

    @Test
    fun `G1 로드한 문서 값을 놓으면 그 이미지 바이트가 해제된다`() {
        val reference = loadAndDrop(container())

        assertWithMessage("로드한 문서 값을 놓았는데 이미지 바이트가 해제되지 않았다 — 읽기 경로가 바이트를 붙들고 있다")
            .that(ReachabilityProbe.awaitCollected(reference)).isTrue()
    }

    @Test
    fun `G1 대조 - 로드한 문서 값을 쥐는 동안은 이미지 바이트가 해제되지 않는다`() {
        val reference = loadAndHold(container())

        assertThat(ReachabilityProbe.awaitCollected(reference)).isFalse()

        held = null
        assertThat(ReachabilityProbe.awaitCollected(reference)).isTrue()
    }

    // ============================================================
    // G1 — 편집 이력 보유 · G2 — Undo 복원 저장
    // ============================================================

    /** 편집 세션 — 엔진(Undo 이력 보유)과 현재 문서 · 커서 · 선택. */
    private class Session(
        val engine: EditorEngineImpl,
        var document: Document,
        var cursor: Cursor,
        var selection: Selection,
    )

    private fun newSession(): Session {
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default()
        )
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack(bufferWindowMs = 0L))
        val document = layoutEngine.layoutDocument(Document.createEmpty())
        val page = document.pages.first() as PermanentPage
        val cursor = Cursor(paragraphId = page.flow.paragraphs.first().id, charOffset = 0)
        return Session(engine, document, cursor, Selection.collapsed(cursor))
    }

    private fun Session.execute(command: EditorCommand) {
        val result = engine.execute(document, cursor, selection, command)
        document = result.document
        cursor = result.cursor
        selection = result.selection
    }

    private fun Session.undo() {
        val result = engine.undo(document, cursor, selection)
        document = result.document
        cursor = result.cursor
        selection = result.selection
    }

    private fun Session.pageId() = document.pages.first().id

    /** 이미지를 넣었다 지운 세션 — 지운 이미지는 Undo 이력에만 남는다. */
    private fun sessionWithDeletedImage(media: ImageMedia): Session {
        val session = newSession()
        val element = image("image-g2", media)
        session.execute(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(session.pageId()), element))
        session.execute(EditorCommand.RemoveOverlay(session.pageId(), element.id))
        assertThat(imagesOf(session.document)).isEmpty()
        return session
    }

    /** 지운 이미지가 Undo 이력에만 남은 세션을 [held] 에 쥐고 그 바이트의 약한 참조를 돌려준다. */
    private fun holdSessionWithDeletedImage(): WeakReference<MediaBytes> {
        val media = ImageMedia("media/img-g1-history.png", MediaBytes(bytesA()))
        held = sessionWithDeletedImage(media)
        return WeakReference(media.bytes)
    }

    @Test
    fun `G1 현재 문서에서 지운 이미지는 Undo 이력이 쥐는 동안 살아 있고 세션을 놓으면 해제된다`() {
        val reference = holdSessionWithDeletedImage()

        assertWithMessage("Undo 이력이 쥔 이미지 바이트가 해제됐다 — Undo 로 되살릴 수 없다")
            .that(ReachabilityProbe.awaitCollected(reference)).isFalse()

        held = null
        assertWithMessage("세션을 놓았는데 이미지 바이트가 해제되지 않았다")
            .that(ReachabilityProbe.awaitCollected(reference)).isTrue()
    }

    @Test
    fun `G2 지운 이미지를 Undo 로 되살린 문서는 그 바이트를 실어 저장되고 다시 열린다`() {
        val session = sessionWithDeletedImage(ImageMedia("media/img-g2.png", MediaBytes(bytesA())))

        session.undo()
        val restoredInSession = imagesOf(session.document).single()
        assertThat(restoredInSession.referenceKey).isEqualTo("media/img-g2.png")

        val reopened = imagesOf(read(containerOf(session.document))).single()
        assertThat(reopened.referenceKey).isEqualTo("media/img-g2.png")
        assertThat(reopened.media.bytes.contentEquals(MediaBytes(byteArrayOf(0x0A, 0x1A, 0x2A, 0x3A)))).isTrue()
    }

    @Test
    fun `G2 대조 - 지우지 않은 이미지의 문서는 그 바이트를 실어 저장되고 다시 열린다`() {
        val session = newSession()
        val element = image("image-g2-control", ImageMedia("media/img-g2-control.png", MediaBytes(bytesB())))
        session.execute(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(session.pageId()), element))

        val reopened = imagesOf(read(containerOf(session.document))).single()
        assertThat(reopened.media.bytes.contentEquals(MediaBytes(byteArrayOf(0x0B, 0x1B, 0x2B)))).isTrue()
    }

    // ============================================================
    // G3 — 같은 참조 키의 다른 바이트
    // ============================================================

    @Test
    fun `G3 같은 참조 키의 element 들이 서로 다른 바이트를 가지면 저장이 실패한다`() {
        val key = "media/img-g3.png"
        val document = documentWith(
            listOf(
                image("image-g3-a", ImageMedia(key, MediaBytes(bytesA()))),
                image("image-g3-b", ImageMedia(key, MediaBytes(bytesB())))
            )
        )

        val thrown = assertThrows(SerializationException::class.java) { containerOf(document) }
        assertThat(thrown).hasMessageThat().contains("referenceKey=$key")
    }

    @Test
    fun `G3 대조 - 같은 미디어를 공유하는 두 배치는 media 항목 하나로 저장된다`() {
        val media = ImageMedia("media/img-g3-shared.png", MediaBytes(bytesA()))
        val container = containerOf(documentWith(listOf(image("image-g3-c", media), image("image-g3-d", media))))

        assertThat(mediaEntryNames(container)).containsExactly("media/img-g3-shared.png")
        val reopened = imagesOf(read(container))
        assertThat(reopened).hasSize(2)
        assertThat(reopened[0].media).isSameInstanceAs(reopened[1].media)
    }

    @Test
    fun `G3 대조 - 같은 참조 키에 내용이 같은 다른 인스턴스는 media 항목 하나로 저장된다`() {
        val key = "media/img-g3-equal.png"
        val container = containerOf(
            documentWith(
                listOf(
                    image("image-g3-e", ImageMedia(key, MediaBytes(bytesA()))),
                    image("image-g3-f", ImageMedia(key, MediaBytes(bytesA())))
                )
            )
        )

        assertThat(mediaEntryNames(container)).containsExactly(key)
        assertThat(imagesOf(read(container)).first().media.bytes.contentEquals(MediaBytes(byteArrayOf(0x0A, 0x1A, 0x2A, 0x3A))))
            .isTrue()
    }
}
