package com.starpiece.typen.domain.editor.integration

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.domain.testing.ReachabilityProbe
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.BodyStore
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.MediaBodyKey
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.deserialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.document.SerializationException
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.zip.ZipInputStream
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.BodyKeyInterner
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 이미지 원본 바이트의 수명 가드 — 원본은 본문 저장소가 원본 키로 쥐고, 그 키를 쥔 값이 도달 가능한 동안만 산다.
 *
 * 이미지 element 는 원본 키만 가지므로, 원본의 회수 단위는 그 키를 쥔 값(현재 문서 · Undo/redo 스냅샷 · 진행 중인 저장 ·
 * 단발 연산의 열린 문서)의 도달성과 같다. 이 클래스는 네 성질을 지킨다.
 *
 * - **G1 단발 연산 회수**: 연 문서(문서 값 + 그 저장소)를 놓으면 그 이미지 바이트도 해제된다 — 읽기 경로(직렬화기 · 읽기
 *   serializer)가 바이트를 붙들지 않는다.
 * - **G1 편집 이력 보유**: 현재 문서에서 지운 이미지라도 편집 엔진의 Undo 이력이 그 키를 쥐는 동안은 저장소에 살아 있고,
 *   엔진을 놓으면(저장소가 그 키의 항목을 정리한 뒤) 해제된다.
 * - **G2 Undo 복원 저장**: 지운 이미지를 Undo 로 되살린 문서를 저장하면 그 바이트가 media 항목으로 실려 다시 열린다.
 * - **G3 같은 참조 키의 다른 바이트**: 한 문서에서 같은 참조 키의 element 들이 서로 다른 바이트를 가지면 저장이
 *   실패한다 — 한쪽을 조용히 버리지 않는다.
 *
 * 회수 관측은 [ReachabilityProbe] 로 한다(판별력: `ReachabilityProbeTest`). 관측 대상은 이미지 바이트 래퍼
 * ([MediaBytes]) 와 원본 키다. 저장소는 풀린 키의 항목을 다음 접근에서 정리하므로, 키가 풀린 뒤 저장소를 한 번 읽고
 * 바이트를 관측한다.
 */
class ImageMediaLifecycleGuardTest {

    private val serializer = testTypenSerializer()

    /** 대조 leg 가 강한 참조를 쥐는 자리 — 테스트 함수 지역 변수가 아닌 필드. */
    private var held: Any? = null

    private fun bytesA(): ByteArray = byteArrayOf(0x0A, 0x1A, 0x2A, 0x3A)

    private fun bytesB(): ByteArray = byteArrayOf(0x0B, 0x1B, 0x2B)

    /** [store] 에 [bytes] 원본을 새 키로 고정하고 그 키를 돌려준다(항목 이름 [raw]). */
    private fun pinnedMedia(store: BodyStore, raw: String, bytes: ByteArray): MediaBodyKey {
        val key = BodyKeyInterner.create().media(raw)
        store.pin(key, MediaBody(MediaBytes(bytes)))
        return key
    }

    private fun image(id: String, key: MediaBodyKey): ImageElement = ImageElement(
        id = ElementId(id),
        bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(5000), bottom = Emu(4000)),
        zOrder = 0,
        body = key,
        mimeType = "image/png",
        lod = ImageLod.Undecodable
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

    private fun containerOf(document: Document, store: BodyStore): ByteArray {
        val output = ByteArrayOutputStream()
        serializer.serialize(document, store, output)
        return output.toByteArray()
    }

    private fun read(container: ByteArray): OpenedDocument = serializer.deserialize(ByteArrayInputStream(container))

    private fun imagesOf(document: Document): List<ImageElement> =
        document.pages.flatMap { it.overlays }.filterIsInstance<ImageElement>()

    private fun bytesOf(opened: OpenedDocument, element: ImageElement): MediaBytes = opened.bodies.peek(element.body)!!.bytes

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

    private fun container(): ByteArray {
        val store = MemoryBodyStore()
        return containerOf(documentWith(listOf(image("image-g1", pinnedMedia(store, "media/img-g1.png", bytesA())))), store)
    }

    /** 컨테이너를 열어 이미지 바이트의 약한 참조만 돌려준다 — 연 문서는 이 함수 밖으로 나가지 않는다. */
    private fun loadAndDrop(container: ByteArray): WeakReference<MediaBytes> {
        val opened = read(container)
        return WeakReference(bytesOf(opened, imagesOf(opened.document).single()))
    }

    /** 컨테이너를 열어 연 문서를 [held] 에 쥐고 이미지 바이트의 약한 참조를 돌려준다. */
    private fun loadAndHold(container: ByteArray): WeakReference<MediaBytes> {
        val opened = read(container)
        held = opened
        return WeakReference(bytesOf(opened, imagesOf(opened.document).single()))
    }

    @Test
    fun `G1 연 문서를 놓으면 그 이미지 바이트가 해제된다`() {
        val reference = loadAndDrop(container())

        assertWithMessage("연 문서를 놓았는데 이미지 바이트가 해제되지 않았다 — 읽기 경로가 바이트를 붙들고 있다")
            .that(ReachabilityProbe.awaitCollected(reference)).isTrue()
    }

    @Test
    fun `G1 대조 - 연 문서를 쥐는 동안은 이미지 바이트가 해제되지 않는다`() {
        val reference = loadAndHold(container())

        assertThat(ReachabilityProbe.awaitCollected(reference)).isFalse()

        held = null
        assertThat(ReachabilityProbe.awaitCollected(reference)).isTrue()
    }

    // ============================================================
    // G1 — 편집 이력 보유 · G2 — Undo 복원 저장
    // ============================================================

    /** 편집 세션 — 엔진(Undo 이력 보유)과 현재 문서 · 커서 · 선택. 본문 저장소는 세션 밖([store])이 쥔다. */
    private class Session(
        val engine: EditorEngineImpl,
        var document: Document,
        var cursor: Cursor,
        var selection: Selection,
    )

    /** 편집 세션의 본문 저장소 — 편집 화면처럼 세션과 따로 산다. */
    private val store = MemoryBodyStore()

    private fun newSession(): Session {
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack(bufferWindowMs = 0L), pageTranslation = DefaultElementPageTranslation())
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
        val result = engine.execute(document, cursor, selection, EditorCommand.Undo)
        document = result.document
        cursor = result.cursor
        selection = result.selection
    }

    private fun Session.pageId() = document.pages.first().id

    /** 이미지를 넣었다 지운 세션 — 지운 이미지(의 원본 키 [key])는 Undo 이력에만 남는다. */
    private fun sessionWithDeletedImage(key: MediaBodyKey): Session {
        val session = newSession()
        val element = image("image-g2", key)
        session.execute(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(session.pageId()), element))
        session.execute(EditorCommand.RemoveOverlay(session.pageId(), element.id))
        assertThat(imagesOf(session.document)).isEmpty()
        return session
    }

    /** 지운 이미지가 Undo 이력에만 남은 세션을 [held] 에 쥐고 그 원본 키 · 바이트의 약한 참조를 돌려준다. */
    private fun holdSessionWithDeletedImage(): Pair<WeakReference<MediaBodyKey>, WeakReference<MediaBytes>> {
        val key = pinnedMedia(store, "media/img-g1-history.png", bytesA())
        held = sessionWithDeletedImage(key)
        return WeakReference(key) to WeakReference(store.peek(key)!!.bytes)
    }

    @Test
    fun `G1 현재 문서에서 지운 이미지는 Undo 이력이 쥐는 동안 살아 있고 세션을 놓으면 해제된다`() {
        val (key, bytes) = holdSessionWithDeletedImage()

        assertWithMessage("Undo 이력이 쥔 원본 키가 해제됐다 — Undo 로 되살릴 수 없다")
            .that(ReachabilityProbe.awaitCollected(key)).isFalse()
        store.peek(BodyKey.newStroke())
        assertWithMessage("Undo 이력이 쥔 이미지 바이트가 해제됐다 — Undo 로 되살릴 수 없다")
            .that(ReachabilityProbe.awaitCollected(bytes)).isFalse()

        held = null
        assertWithMessage("세션을 놓았는데 원본 키가 해제되지 않았다")
            .that(ReachabilityProbe.awaitCollected(key)).isTrue()
        assertWithMessage("세션을 놓고 저장소를 읽었는데 이미지 바이트가 해제되지 않았다")
            .that(ReachabilityProbe.awaitCollected(bytes) { store.peek(BodyKey.newStroke()) }).isTrue()
    }

    @Test
    fun `G2 지운 이미지를 Undo 로 되살린 문서는 그 바이트를 실어 저장되고 다시 열린다`() {
        val session = sessionWithDeletedImage(pinnedMedia(store, "media/img-g2.png", bytesA()))

        session.undo()
        val restoredInSession = imagesOf(session.document).single()
        assertThat(restoredInSession.body.raw).isEqualTo("media/img-g2.png")

        val reopened = read(containerOf(session.document, store))
        val image = imagesOf(reopened.document).single()
        assertThat(image.body.raw).isEqualTo("media/img-g2.png")
        assertThat(bytesOf(reopened, image).contentEquals(MediaBytes(byteArrayOf(0x0A, 0x1A, 0x2A, 0x3A)))).isTrue()
    }

    @Test
    fun `G2 대조 - 지우지 않은 이미지의 문서는 그 바이트를 실어 저장되고 다시 열린다`() {
        val session = newSession()
        val element = image("image-g2-control", pinnedMedia(store, "media/img-g2-control.png", bytesB()))
        session.execute(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(session.pageId()), element))

        val reopened = read(containerOf(session.document, store))
        val image = imagesOf(reopened.document).single()
        assertThat(bytesOf(reopened, image).contentEquals(MediaBytes(byteArrayOf(0x0B, 0x1B, 0x2B)))).isTrue()
    }

    // ============================================================
    // G3 — 같은 참조 키의 다른 바이트
    // ============================================================

    @Test
    fun `G3 같은 참조 키의 element 들이 서로 다른 바이트를 가지면 저장이 실패한다`() {
        val raw = "media/img-g3.png"
        val document = documentWith(
            listOf(
                image("image-g3-a", pinnedMedia(store, raw, bytesA())),
                image("image-g3-b", pinnedMedia(store, raw, bytesB()))
            )
        )

        val thrown = assertThrows(SerializationException::class.java) { containerOf(document, store) }
        assertThat(thrown).hasMessageThat().contains("referenceKey=$raw")
    }

    @Test
    fun `G3 대조 - 같은 원본 키를 공유하는 두 배치는 media 항목 하나로 저장된다`() {
        val key = pinnedMedia(store, "media/img-g3-shared.png", bytesA())
        val container = containerOf(documentWith(listOf(image("image-g3-c", key), image("image-g3-d", key))), store)

        assertThat(mediaEntryNames(container)).containsExactly("media/img-g3-shared.png")
        val reopened = imagesOf(read(container).document)
        assertThat(reopened).hasSize(2)
        assertThat(reopened[0].body).isSameInstanceAs(reopened[1].body)
    }

    @Test
    fun `G3 대조 - 같은 참조 키에 내용이 같은 다른 원본 키는 media 항목 하나로 저장된다`() {
        val raw = "media/img-g3-equal.png"
        val container = containerOf(
            documentWith(
                listOf(
                    image("image-g3-e", pinnedMedia(store, raw, bytesA())),
                    image("image-g3-f", pinnedMedia(store, raw, bytesA()))
                )
            ),
            store
        )

        assertThat(mediaEntryNames(container)).containsExactly(raw)
        val reopened = read(container)
        assertThat(bytesOf(reopened, imagesOf(reopened.document).first()).contentEquals(MediaBytes(byteArrayOf(0x0A, 0x1A, 0x2A, 0x3A))))
            .isTrue()
    }
}
