package com.starpiece.typen.integration

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.MediaFormat
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.BodyStore
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.core.rendering.renderPagesScoped
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.document.storage.adapter.typen.testing.strokesEntryName
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.RectEMU
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 페이지 단위 원본 조회 — 원본으로 그리는 매체의 페이지 루프는 페이지마다 그 페이지의 원본만 쥔 조회를 넘긴다. 단발 연산
 * 저장소로 돌면 원본 메모리가 한 페이지분이고, 편집 세션(저장하지 않은 편집 포함)으로 돌면 메모리의 원본을 그대로 넘긴다.
 *
 * 오라클은 손으로 쓴 리터럴이다 — 호출마다 세 페이지 키의 `peek` 결과 표, 획 점.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PageScopedBodiesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val serializer = testTypenSerializer()
    private val points = listOf(
        listOf(StrokePoint(Emu(1_000), Emu(2_000), 0.5f, 100), StrokePoint(Emu(1_300), Emu(2_600), 0.625f, 108)),
        listOf(StrokePoint(Emu(5_000), Emu(5_000), 1.0f, 200), StrokePoint(Emu(4_000), Emu(6_000), 0.25f, 208)),
        listOf(StrokePoint(Emu(9_000), Emu(100), 0.75f, 300), StrokePoint(Emu(9_500), Emu(900), 0.5f, 308)),
    )
    private val photoBytes = byteArrayOf(0x50, 0x48, 0x4F, 0x54, 0x4F)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun renderPagesScoped_overASingleOperationSession_handsEachCallOnlyItsPageBodies() = runBlocking<Unit> {
        val opened = serializer.open(writeThreePageDocument(), OpenMode.SINGLE_OPERATION)
        val strokes = strokesOf(opened.document)
        val image = imageOf(opened.document)
        val seen = mutableListOf<List<Boolean>>()
        val drawn = mutableListOf<List<StrokePoint>>()

        renderPagesScoped(opened.document.pages, opened.bodies) { page, index, scoped ->
            seen += strokes.map { scoped.peek(it.body) != null } + (scoped.peek(image.body) != null)
            val stroke = page.overlays.filterIsInstance<StrokeElement>().single()
            drawn += absolute(scoped.peek(stroke.body)!!, stroke)
            assertThat(index).isEqualTo(seen.size - 1)
        }

        // 호출 i 에서는 페이지 i 의 원본만 보인다 — 열 = 획 a · b · c, 사진(페이지 B)
        assertThat(seen).containsExactly(
            listOf(true, false, false, false),
            listOf(false, true, false, true),
            listOf(false, false, true, false),
        ).inOrder()
        assertThat(drawn).containsExactly(points[0], points[1], points[2]).inOrder()
        // 단발 연산 저장소는 아무것도 남기지 않는다
        strokes.forEach { assertThat(opened.bodies.peek(it.body)).isNull() }
        opened.close()
    }

    @Test
    fun renderPagesScoped_unreadablePage_failsBeforeThatPageIsRendered() = runBlocking<Unit> {
        val document = documentOf()
        val corrupt = corruptEntry(writeThreePageDocument(document), strokesEntryName(document.pages[1].id))
        val opened = serializer.open(corrupt, OpenMode.SINGLE_OPERATION)
        val rendered = mutableListOf<Int>()

        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { renderPagesScoped(opened.document.pages, opened.bodies) { _, index, _ -> rendered += index } }
        }

        assertThat(rendered).containsExactly(0)
        opened.close()
    }

    /** Editor 화면의 PDF — 저장하지 않은 새 획은 편집 세션 메모리의 원본 인스턴스 그대로 그 페이지 조회에 실린다. */
    @Test
    fun renderPagesScoped_overTheEditorSession_carriesAnUnsavedStrokeInstance() = runBlocking<Unit> {
        val opened = serializer.open(writeThreePageDocument(), OpenMode.EDIT)
        opened.bodies.load(strokesOf(opened.document).map { it.body } + imageOf(opened.document).body)
        val viewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation()),
            initialDocument = opened.document,
            initialBodies = opened.bodies,
        )
        val unsavedPoints = listOf(StrokePoint(Emu(100), Emu(100), 0.5f, 400), StrokePoint(Emu(200), Emu(300), 0.5f, 408))
        val unsaved = strokeOf(opened.bodies, "unsaved", unsavedPoints)
        val pinned = opened.bodies.peek(unsaved.body)!!
        val edited = Document(
            id = opened.document.id,
            pages = opened.document.pages.mapIndexed { i, p ->
                if (i == 2) page(p as PermanentPage, p.overlays + unsaved) else p
            },
            metadata = opened.document.metadata,
        )
        val captured = mutableListOf<BodyLookup>()

        renderPagesScoped(edited.pages, viewModel.bodies) { _, _, scoped -> captured += scoped }

        assertThat(captured[2].peek(unsaved.body)).isSameInstanceAs(pinned)
        assertThat(absolute(captured[2].peek(unsaved.body)!!, unsaved)).isEqualTo(unsavedPoints)
        assertThat(captured[0].peek(unsaved.body)).isNull()
        opened.close()
    }

    // ============================================================
    // 픽스처
    // ============================================================

    private val fixtureBodies = MemoryBodyStore()

    /** 페이지 A(획 a), 페이지 B(획 b · 사진), 페이지 C(획 c). */
    private fun documentOf(): Document {
        val photo = BodyKey.newMedia(MediaFormat.JPEG).also { fixtureBodies.pin(it, MediaBody(MediaBytes(photoBytes))) }
        val pageA = page(createPermanentPage("a"), listOf(strokeOf(fixtureBodies, "a", points[0])))
        val pageB = page(
            createPermanentPage("b"),
            listOf(
                strokeOf(fixtureBodies, "b", points[1]),
                ImageElement(ElementId("photo"), RectEMU(Emu(0), Emu(0), Emu(1_000), Emu(1_000)), 1, photo, "image/jpeg", ImageLod.Undecodable),
            ),
        )
        val pageC = page(createPermanentPage("c"), listOf(strokeOf(fixtureBodies, "c", points[2])))
        return Document(id = DocumentId.generate(), pages = listOf(pageA, pageB, pageC))
    }

    private fun writeThreePageDocument(document: Document = documentOf()): File {
        val file = temp.newFile()
        FileOutputStream(file).use { serializer.serialize(document, fixtureBodies, it) }
        return file
    }

    private fun strokeOf(bodies: BodyStore, id: String, points: List<StrokePoint>): StrokeElement {
        val bounds = RectEMU(Emu(points.minOf { it.x.value }), Emu(points.minOf { it.y.value }), Emu(points.maxOf { it.x.value } + 1), Emu(points.maxOf { it.y.value } + 1))
        val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
        val key = BodyKey.newStroke()
        bodies.pin(key, body)
        return StrokeElement(ElementId(id), bounds, 2, PenType.PEN, 0, Pt(3f), key, ArrayStrokeLod.of(body))
    }

    private fun page(base: PermanentPage, overlays: List<PageElement>) =
        PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)

    private fun strokesOf(document: Document) = document.pages.flatMap { it.overlays }.filterIsInstance<StrokeElement>()

    private fun imageOf(document: Document) = document.pages.flatMap { it.overlays }.filterIsInstance<ImageElement>().single()

    private fun absolute(body: StrokeBody, stroke: StrokeElement): List<StrokePoint> {
        val source = body.pointSource(stroke.origin)
        return body.points.mapIndexed { i, p -> p.copy(x = source.xEmu(i), y = source.yEmu(i)) }
    }

    /** [file] 의 [entryName] 항목 마지막 바이트를 뒤집은 사본 — ZIP CRC 는 맞추고 manifest 체크섬(SHA-256)만 어긋난다. */
    private fun corruptEntry(file: File, entryName: String): File {
        val out = temp.newFile()
        ZipFile(file).use { zip ->
            ZipOutputStream(FileOutputStream(out)).use { zout ->
                for (entry in zip.entries()) {
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    if (entry.name == entryName) bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
                    zout.putNextEntry(
                        ZipEntry(entry.name).apply {
                            method = entry.method
                            if (entry.method == ZipEntry.STORED) {
                                size = bytes.size.toLong()
                                compressedSize = bytes.size.toLong()
                                crc = CRC32().apply { update(bytes) }.value
                            }
                        }
                    )
                    zout.write(bytes)
                    zout.closeEntry()
                }
            }
        }
        return out
    }
}
