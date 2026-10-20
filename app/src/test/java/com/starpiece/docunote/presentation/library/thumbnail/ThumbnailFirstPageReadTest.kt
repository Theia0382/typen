package com.starpiece.docunote.presentation.library.thumbnail

import com.starpiece.docunote.presentation.rendering.fixtures.RecordingFormulaRenderer
import com.starpiece.docunote.TestFormulaFonts
import com.starpiece.docunote.domain.document.format.MediaFormat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.TestImageLodEncoder
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.data.document.session.SessionBodyStore
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.rendering.assembly.RenderStackAssembler
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 썸네일은 첫 페이지 원본만 읽는다 — 단발 연산 세션으로 만들면 둘째 페이지의 본문 항목 · media 항목을 읽지 않는다(세션의 항목
 * 읽기 계수 = 첫 페이지 본문 항목 1).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThumbnailFirstPageReadTest : BaseTest() {

    @Test
    fun thumbnail_readsOnlyTheFirstPageBodyEntry() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val serializer = DnoteDocumentSerializer(TestImageLodEncoder)
        val bodies = MemoryBodyStore()
        fun strokeOf(id: String, points: List<StrokePoint>): StrokeElement {
            val bounds = RectEMU(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x } + 1, points.maxOf { it.y } + 1)
            val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
            val key = BodyKeys.newStroke()
            bodies.pin(key, body)
            return StrokeElement(ElementId(id), bounds, 2, PenType.PEN, 0xFF000000.toInt(), 3f, key, LodFactory.strokeLod(body))
        }
        val photo = BodyKeys.newMedia(MediaFormat.JPEG).also { bodies.pin(it, MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))) }
        val pageA = page(createPermanentPage("a"), listOf(strokeOf("a", listOf(StrokePoint(1_000, 2_000, 0.5f, 0), StrokePoint(90_000, 80_000, 0.5f, 8)))))
        val pageB = page(
            createPermanentPage("b"),
            listOf(
                strokeOf("b", listOf(StrokePoint(5_000, 5_000, 0.5f, 0), StrokePoint(6_000, 7_000, 0.5f, 8))),
                ImageElement(ElementId("photo"), RectEMU(0, 0, 1_000, 1_000), 1, photo, "image/jpeg", ImageLod.Undecodable),
            ),
        )
        val file = File(context.cacheDir, "thumbnail-first-page.dnote")
        FileOutputStream(file).use { serializer.serialize(Document(id = DocumentId.generate(), pages = listOf(pageA, pageB)), bodies, it) }
        val opened = serializer.open(file, OpenMode.SINGLE_OPERATION)
        val reads = (opened.bodies as SessionBodyStore).containerForTest!!.entryReads
        val generator = CanvasThumbnailGenerator(
            renderStackAssembler = RenderStackAssembler(fontResolver = FontResolver(context.assets), logger = NoOpLogger, formulaFonts = TestFormulaFonts, formulaRenderer = RecordingFormulaRenderer()),
            width = 100,
            height = 140,
            dispatcher = Dispatchers.Unconfined,
        )

        val ok = generator.generate(opened.document, opened.bodies, File(context.cacheDir, "thumbnail-first-page.webp"))

        assertThat(ok).isTrue()
        assertThat(reads.get()).isEqualTo(1)
        opened.close()
    }

    private fun page(base: PermanentPage, overlays: List<PageElement>) =
        PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)
}
