package com.starpiece.typen.presentation.library.thumbnail

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.platform.logging.api.NoOpLogger
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.generate
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 썸네일 생성 중 이미지 원본 디코드가 메모리 부족이면 그 생성은 실패다 — [CanvasThumbnailGenerator.generate] 가 `false` 를
 * 돌려주고 출력 파일을 남기지 않는다. 원본이 손상돼 디코드되지 않는 경우(메모리 부족이 아님)는 대체 표시를 담은 썸네일이
 * 생성된다.
 *
 * 실 생성기와 그 격리 렌더 스택을 그대로 쓰고 [BitmapFactory.decodeStream] 만 static mock 으로 바꾼다 — 크기만 읽는
 * 디코드(`inJustDecodeBounds`)는 100 × 100 을 채우고, 픽셀 디코드는 메모리 부족을 던지거나 `null`(손상)을 돌려준다. 이미지
 * 렌더러가 낸 실패가 렌더 파이프라인을 지나 생성기의 실패 경로까지 닿는지를 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasThumbnailGeneratorImageOutOfMemoryTest : BaseTest() {

    private lateinit var generator: CanvasThumbnailGenerator
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        generator = CanvasThumbnailGenerator(
            renderStackAssembler = RenderStackAssembler(fontResolver = FontResolver(context.assets), logger = NoOpLogger, formulaFonts = TestFormulaFonts, formulaRenderer = RecordingFormulaRenderer(), cropGeometry = DefaultImageCropGeometry()),
            width = 100,
            height = 140,
            dispatcher = Dispatchers.Unconfined,
        )
        tempDir = File(context.cacheDir, "thumbnail-image-oom").apply { mkdirs() }
        mockkStatic(BitmapFactory::class)
    }

    @After
    fun tearDown() {
        unmockkStatic(BitmapFactory::class)
        tempDir.deleteRecursively()
    }

    @Test
    fun `이미지 원본 디코드가 메모리 부족이면 생성이 실패하고 파일을 남기지 않는다`() = runBlocking {
        pixelDecode(outOfMemory = true)
        val outputFile = File(tempDir, "oom.webp")

        val ok = generator.generate(documentWithImage("media/img-thumb-oom.png"), outputFile)

        assertWithMessage("생성 결과").that(ok).isFalse()
        assertWithMessage("출력 파일").that(outputFile.exists()).isFalse()
    }

    @Test
    fun `대조 - 손상 원본은 대체 표시를 담아 생성이 성공한다`() = runBlocking {
        pixelDecode(outOfMemory = false)
        val outputFile = File(tempDir, "corrupt.webp")

        val ok = generator.generate(documentWithImage("media/img-thumb-corrupt.png"), outputFile)

        assertWithMessage("생성 결과").that(ok).isTrue()
        assertWithMessage("출력 파일").that(outputFile.exists()).isTrue()
    }

    private fun pixelDecode(outOfMemory: Boolean) {
        every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
            val options = arg<BitmapFactory.Options?>(2)
            if (options?.inJustDecodeBounds == true) {
                options.outWidth = 100
                options.outHeight = 100
                null
            } else if (outOfMemory) {
                throw OutOfMemoryError("simulated out-of-memory decode")
            } else {
                null
            }
        }
    }

    private fun documentWithImage(referenceKey: String): Document {
        val image = testImage(
            id = ElementId("image-thumb-oom"),
            bounds = RectEMU(left = Emu(300_000), top = Emu(300_000), right = Emu(1_200_000), bottom = Emu(1_200_000)),
            zOrder = 0,
            media = testMedia(referenceKey),
            mimeType = "image/png",
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(image),
            flow = TextFlow(paragraphs = emptyList()),
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }
}
