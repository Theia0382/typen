package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.BodyStore
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.MediaBodyKey
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.testCreateStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.notice.UserNotice
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * [ElementClipboardController] — 복사(원본을 쥠 · 표지) · 붙여넣기(새 id · 원본 키 규칙 · 누른 점 · 페이지 안 최소 이동 · Undo 한
 * 단위) · 실패 처분을 실 [EditorViewModel] 위에서 본다.
 *
 * 페이지 사각형은 테스트 고정 (0, 0)-(100 000, 100 000) EMU. 획은 PEN 2pt(잉크 반폭 12 700 EMU — 손 계산). 표지는 메모리 가짜
 * [FakeMarker] — 시스템 클립보드 결선은 `SystemTextClipboardHostTest` 가 본다. 복사의 작업 디스패처 · scope 는 Unconfined 라
 * 복사가 호출 안에서 끝난다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ElementClipboardControllerTest : BaseTest() {

    private class FakeMarker : ElementClipMarker {
        var latest: String? = null
        override fun write(token: String) {
            latest = token
        }
        override fun latestToken(): String? = latest
    }

    private val pageA = PageId("page-a")
    private val pageRect = RectEMU(Emu(0L), Emu(0L), Emu(100_000L), Emu(100_000L))
    private val clipboard = ElementClipboard()
    private val marker = FakeMarker()
    private val notices = mutableListOf<UserNotice>()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun restoreRealMainDispatcher() {
        Dispatchers.resetMain()
    }

    private fun stroke(id: String, from: Pair<Long, Long>, to: Pair<Long, Long>): StrokeElement {
        val created = testCreateStroke(
            points = listOf(
                StrokePoint(x = Emu(from.first), y = Emu(from.second), pressure = 0.5f, timestamp = 0L),
                StrokePoint(x = Emu(to.first), y = Emu(to.second), pressure = 0.5f, timestamp = 1L)
            ),
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2f
        )
        return StrokeElement(ElementId(id), created.bounds, created.zOrder, created.penType, created.color, created.baseWidth, created.body, created.lod)
    }

    private fun image(id: String, bounds: RectEMU): ImageElement = testImage(
        id = ElementId(id),
        bounds = bounds,
        zOrder = StackingTier.GRAPHICS.zOrder,
        media = testMedia("media/clip-$id.png"),
        mimeType = "image/png"
    )

    private fun editor(
        overlays: List<PageElement>,
        documentId: DocumentId = DocumentId.generate(),
        bodies: BodyStore = TestBodies.store
    ): EditorViewModel {
        val page = PermanentPage(
            id = pageA,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = overlays,
            flow = TextFlow(listOf(Paragraph(ParagraphId("p"), ParagraphFormat(), listOf(Run(RunId("r"), "x", TextFormat()))))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = documentId, pages = listOf<Page>(page), metadata = null)
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(bufferWindowMs = 0L), pageTranslation = DefaultElementPageTranslation())
        return EditorViewModel(editorEngine = engine, initialDocument = document, initialBodies = bodies)
    }

    private fun controller(editorViewModel: EditorViewModel) = ElementClipboardController(
        editorViewModel = editorViewModel,
        clipboard = clipboard,
        marker = marker,
        notifier = { notices += it },
        pageRect = { pageRect },
        scope = CoroutineScope(Dispatchers.Unconfined),
        workDispatcher = Dispatchers.Unconfined,
        placement = DefaultElementPagePlacement()
    )

    private fun overlaysOf(editorViewModel: EditorViewModel): List<PageElement> =
        (editorViewModel.document.value.findPage(pageA) as PermanentPage).overlays

    @Test
    fun `copy holds the original bodies and writes the marker so paste becomes available`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val vm = editor(listOf(s1))
        val clip = controller(vm)
        var copied = false

        clip.copy(pageA, listOf(ElementId("s1"))) { copied = true }

        assertThat(copied).isTrue()
        assertThat(clipboard.current?.elements?.map { it.id }).containsExactly(ElementId("s1"))
        assertThat(clipboard.current?.strokeBodies?.get(s1.body)).isSameInstanceAs(TestBodies.store.peek(s1.body))
        assertThat(marker.latest).isEqualTo(clipboard.current?.token)
        assertThat(clip.hasLatestClip()).isTrue()
    }

    @Test
    fun `paste puts a new id stroke with a new body key centred on the point in one undoable command`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val vm = editor(listOf(s1))
        val clip = controller(vm)
        clip.copy(pageA, listOf(ElementId("s1")))
        val before = vm.document.value

        val pasted = clip.paste(pageA, PointEMU(Emu(50_000L), Emu(50_000L)))

        val added = overlaysOf(vm).last() as StrokeElement
        assertThat(pasted).isEqualTo(PastedElements(pageA, listOf(added.id)))
        assertThat(added.id).isNotEqualTo(ElementId("s1"))
        assertThat(added.body).isNotSameInstanceAs(s1.body)
        assertThat(TestBodies.store.peek(added.body)).isSameInstanceAs(TestBodies.store.peek(s1.body))
        // 중심 (15 000, 15 000) → (50 000, 50 000).
        assertThat(added.bounds).isEqualTo(RectEMU(Emu(45_000L), Emu(45_000L), Emu(55_000L), Emu(55_000L)))

        vm.dispatch(EditorCommand.Undo)
        assertThat(vm.document.value.pages).isEqualTo(before.pages)
    }

    @Test
    fun `paste without a pressed point centres the bundle on the page`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val vm = editor(listOf(s1))
        val clip = controller(vm)
        clip.copy(pageA, listOf(ElementId("s1")))

        clip.paste(pageA, null)

        // 페이지 (0, 0)-(100 000, 100 000) 의 가운데 (50 000, 50 000).
        assertThat(overlaysOf(vm).last().bounds).isEqualTo(RectEMU(Emu(45_000L), Emu(45_000L), Emu(55_000L), Emu(55_000L)))
    }

    @Test
    fun `paste near the page edge moves the bundle inside by the minimum`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val vm = editor(listOf(s1))
        val clip = controller(vm)
        clip.copy(pageA, listOf(ElementId("s1")))

        clip.paste(pageA, PointEMU(Emu(99_000L), Emu(50_000L)))

        // 중심 99 000 → 점 범위 (94 000, 104 000), 잉크 경계는 점 범위를 반폭 12 700 + LOD 허용 오차 1 440 = 14 140 만큼 넓힌 것 —
        // 오른쪽 118 140 이 100 000 을 18 140 넘어 그만큼 들인다.
        assertThat(overlaysOf(vm).last().bounds).isEqualTo(RectEMU(Emu(75_860L), Emu(45_000L), Emu(85_860L), Emu(55_000L)))
    }

    @Test
    fun `paste keeps relative positions of the bundle`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val s2 = stroke("s2", 30_000L to 20_000L, 40_000L to 30_000L)
        val vm = editor(listOf(s1, s2))
        val clip = controller(vm)
        clip.copy(pageA, listOf(ElementId("s1"), ElementId("s2")))

        clip.paste(pageA, PointEMU(Emu(50_000L), Emu(50_000L)))

        // 합집합 (10 000, 10 000)-(40 000, 30 000) 의 중심 (25 000, 20 000) → (50 000, 50 000): (+25 000, +30 000).
        assertThat(overlaysOf(vm).takeLast(2).map { it.bounds })
            .containsExactly(RectEMU(Emu(35_000L), Emu(40_000L), Emu(45_000L), Emu(50_000L)), RectEMU(Emu(55_000L), Emu(50_000L), Emu(65_000L), Emu(60_000L))).inOrder()
    }

    @Test
    fun `paste does nothing when another clip is the latest`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val vm = editor(listOf(s1))
        val clip = controller(vm)
        clip.copy(pageA, listOf(ElementId("s1")))
        marker.latest = null // 다른 앱 · 텍스트 복사가 최신

        val before = vm.document.value
        assertThat(clip.paste(pageA, PointEMU(Emu(50_000L), Emu(50_000L)))).isNull()
        assertThat(vm.document.value).isSameInstanceAs(before)
    }

    @Test
    fun `image keeps its body key in the same document and gets a new one in another document`() {
        val img = image("img", RectEMU(Emu(10_000L), Emu(10_000L), Emu(30_000L), Emu(30_000L)))
        val source = editor(listOf(img))
        controller(source).copy(pageA, listOf(ElementId("img")))

        val sameDoc = controller(source)
        sameDoc.paste(pageA, PointEMU(Emu(60_000L), Emu(60_000L)))
        val inSame = overlaysOf(source).last() as ImageElement
        assertThat(inSame.body).isSameInstanceAs(img.body)

        val other = editor(emptyList())
        controller(other).paste(pageA, PointEMU(Emu(60_000L), Emu(60_000L)))
        val inOther = overlaysOf(other).single() as ImageElement
        assertThat(inOther.body).isNotSameInstanceAs(img.body)
        assertThat(TestBodies.store.peek(inOther.body)).isSameInstanceAs(TestBodies.store.peek(img.body))
    }

    @Test
    fun `same document image whose body is not resident is pinned under its own key from the clip`() {
        val img = image("img", RectEMU(Emu(10_000L), Emu(10_000L), Emu(30_000L), Emu(30_000L)))
        val documentId = DocumentId.generate()
        controller(editor(listOf(img), documentId)).copy(pageA, listOf(ElementId("img")))

        // 같은 문서를 새 세션으로 다시 연 경우 — 그 키의 원본이 아직 저장소에 없다.
        val reopenedBodies = MemoryBodyStore()
        val reopened = editor(emptyList(), documentId, reopenedBodies)
        assertThat(reopenedBodies.peek(img.body)).isNull()
        controller(reopened).paste(pageA, PointEMU(Emu(60_000L), Emu(60_000L)))

        val pasted = overlaysOf(reopened).single() as ImageElement
        assertThat(pasted.body).isSameInstanceAs(img.body)
        assertThat(reopenedBodies.peek(img.body)).isSameInstanceAs(TestBodies.store.peek(img.body))
    }

    @Test
    fun `same document image paste keeps a body that became resident between the check and the pin`() {
        val img = image("img", RectEMU(Emu(10_000L), Emu(10_000L), Emu(30_000L), Emu(30_000L)))
        val documentId = DocumentId.generate()
        controller(editor(listOf(img), documentId)).copy(pageA, listOf(ElementId("img")))
        val clipped = TestBodies.store.peek(img.body)

        // 경합 창을 고정한 저장소 — 원본 상주가 같은 키를 다른 인스턴스(resident)로 이미 올렸지만, 붙여넣기가 확인하는 순간의
        //   조회는 아직 비어 있다(상주 적재가 확인과 고정 사이에 낀 경우).
        val inner = MemoryBodyStore()
        val resident = MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))
        inner.pin(img.body, resident)
        val racy = object : BodyStore by inner {
            override fun peek(key: MediaBodyKey): MediaBody? = null
        }
        val reopened = editor(emptyList(), documentId, racy)

        controller(reopened).paste(pageA, PointEMU(Emu(60_000L), Emu(60_000L)))

        val pasted = overlaysOf(reopened).single() as ImageElement
        assertThat(pasted.body).isSameInstanceAs(img.body)
        // 이미 있던 원본을 바꾸지 않는다 — 클립의 원본으로 덮어쓰거나 실패하지 않는다.
        assertThat(inner.peek(img.body)).isSameInstanceAs(resident)
        assertThat(resident).isNotSameInstanceAs(clipped)
    }

    @Test
    fun `copy failure keeps the clipboard, writes no marker, notifies and skips the cut deletion`() {
        val orphan = StrokeElement(
            id = ElementId("orphan"),
            bounds = RectEMU(Emu(10_000L), Emu(10_000L), Emu(20_000L), Emu(20_000L)),
            zOrder = StackingTier.HANDWRITING.zOrder,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = Pt(2f),
            body = BodyKey.newStroke(), // 저장소에 없는 원본
            lod = stroke("lod-source", 10_000L to 10_000L, 20_000L to 20_000L).lod
        )
        val s1 = stroke("s1", 40_000L to 40_000L, 50_000L to 50_000L)
        val vm = editor(listOf(orphan, s1))
        val clip = controller(vm)
        clip.copy(pageA, listOf(ElementId("s1")))
        val previous = clipboard.current
        val previousToken = marker.latest
        var deleted = false

        clip.copy(pageA, listOf(ElementId("orphan"))) { deleted = true }

        assertThat(previous).isNotNull()
        assertThat(deleted).isFalse()
        assertThat(clipboard.current).isSameInstanceAs(previous)
        assertThat(marker.latest).isEqualTo(previousToken)
        assertThat(notices).containsExactly(UserNotice.CopyFailed)
    }
}
