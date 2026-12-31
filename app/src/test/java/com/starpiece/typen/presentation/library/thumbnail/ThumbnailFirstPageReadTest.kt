package com.starpiece.typen.presentation.library.thumbnail

import com.starpiece.typen.core.document.testing.createPermanentPage
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.testing.SessionProbe
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.typography.FontResolver
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.core.document.format.MediaFormat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.document.body.StrokeBody
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.stroke.StrokePoint
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.geometry.RectEMU
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.core.document.body.BodyKey
import com.starpiece.typen.core.document.body.ArrayStrokeLod
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry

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
            val bounds = RectEMU(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x } + 1, points.maxOf { it.y } + 1)
            val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
            val key = BodyKey.newStroke()
            bodies.pin(key, body)
            return StrokeElement(ElementId(id), bounds, 2, PenType.PEN, 0xFF000000.toInt(), 3f, key, ArrayStrokeLod.of(body))
        }
        val photo = BodyKey.newMedia(MediaFormat.JPEG).also { bodies.pin(it, MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))) }
        val pageA = page(createPermanentPage("a"), listOf(strokeOf("a", listOf(StrokePoint(1_000, 2_000, 0.5f, 0), StrokePoint(90_000, 80_000, 0.5f, 8)))))
        val pageB = page(
            createPermanentPage("b"),
            listOf(
                strokeOf("b", listOf(StrokePoint(5_000, 5_000, 0.5f, 0), StrokePoint(6_000, 7_000, 0.5f, 8))),
                ImageElement(ElementId("photo"), RectEMU(0, 0, 1_000, 1_000), 1, photo, "image/jpeg", ImageLod.Undecodable),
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
