package com.starpiece.typen.presentation.library.thumbnail

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.document.storage.adapter.typen.testing.SessionProbe
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.MediaFormat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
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
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.RectEMU
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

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
        val serializer = testTypenSerializer()
        val bodies = MemoryBodyStore()
        fun strokeOf(id: String, points: List<StrokePoint>): StrokeElement {
            val bounds = RectEMU(Emu(points.minOf { it.x.value }), Emu(points.minOf { it.y.value }), Emu(points.maxOf { it.x.value } + 1), Emu(points.maxOf { it.y.value } + 1))
            val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
            val key = BodyKey.newStroke()
            bodies.pin(key, body)
            return StrokeElement(ElementId(id), bounds, 2, PenType.PEN, 0xFF000000.toInt(), Pt(3f), key, ArrayStrokeLod.of(body))
        }
        val photo = BodyKey.newMedia(MediaFormat.JPEG).also { bodies.pin(it, MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))) }
        val pageA = page(createPermanentPage("a"), listOf(strokeOf("a", listOf(StrokePoint(Emu(1_000), Emu(2_000), 0.5f, 0), StrokePoint(Emu(90_000), Emu(80_000), 0.5f, 8)))))
        val pageB = page(
            createPermanentPage("b"),
            listOf(
                strokeOf("b", listOf(StrokePoint(Emu(5_000), Emu(5_000), 0.5f, 0), StrokePoint(Emu(6_000), Emu(7_000), 0.5f, 8))),
                ImageElement(ElementId("photo"), RectEMU(Emu(0), Emu(0), Emu(1_000), Emu(1_000)), 1, photo, "image/jpeg", ImageLod.Undecodable),
            ),
        )
        val file = File(context.cacheDir, "thumbnail-first-page.typen")
        FileOutputStream(file).use { serializer.serialize(Document(id = DocumentId.generate(), pages = listOf(pageA, pageB)), bodies, it) }
        val opened = serializer.open(file, OpenMode.SINGLE_OPERATION)
        val session = SessionProbe(opened.bodies)
        val generator = CanvasThumbnailGenerator(
            renderStackAssembler = RenderStackAssembler(fontResolver = FontResolver(context.assets), logger = NoOpLogger, formulaFonts = TestFormulaFonts, formulaRenderer = RecordingFormulaRenderer(), cropGeometry = DefaultImageCropGeometry()),
            width = 100,
            height = 140,
            dispatcher = Dispatchers.Unconfined,
        )

        val ok = generator.generate(opened.document, opened.bodies, File(context.cacheDir, "thumbnail-first-page.webp"))

        assertThat(ok).isTrue()
        assertThat(session.entryReads).isEqualTo(1)
        opened.close()
    }

    private fun page(base: PermanentPage, overlays: List<PageElement>) =
        PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)
}
