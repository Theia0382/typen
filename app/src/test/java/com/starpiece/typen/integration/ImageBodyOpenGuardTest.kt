package com.starpiece.typen.integration

import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.lod.BitmapImageLodEncoder
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import com.starpiece.typen.document.storage.adapter.typen.testing.deserialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 2.7 컨테이너를 열 때 이미지 원본 키 · LOD 가 서는 방식 — 같은 항목 이름의 이미지들은 원본 키 하나를 공유하고, 디코드할 수
 * 없는 이미지도 문서가 열리며 화면은 대체 표시를 그린다.
 *
 * - **키 공유**: 같은 `referenceKey` 의 이미지 element 셋은 열린 뒤 같은 원본 키 인스턴스를 가지고, 저장소에서 같은 원본을
 *   찾는다. 이 공유가 깨지면 같은 원본이 키마다 따로 고정되고 따로 디코딩된다.
 * - **디코드 불가**: 디코드할 수 없는 바이트의 이미지도 열기가 실패하지 않고 LOD 가 [ImageLod.Undecodable] 이다. 원본이
 *   메모리에 없을 때 화면은 그 이미지 자리에 대체 표시(밝은 회색 박스)를 그리고, 원본으로만 그리는 매체(PDF)는 원본이
 *   없다고 실패한다.
 *
 * 이미지 디코드 · 인코딩은 실 그래픽(NATIVE)으로 한다 — LOD 인코더는 생산 [BitmapImageLodEncoder] 다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageBodyOpenGuardTest : BaseTest() {

    private val serializer = testTypenSerializer(BitmapImageLodEncoder())

    /** 4×4 [color] 단색 PNG 바이트. */
    private fun solidPng(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun image(id: String, referenceKey: String, bytes: ByteArray): ImageElement = testImage(
        id = ElementId(id),
        bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(914_400), bottom = Emu(914_400)),
        zOrder = 0,
        media = testMedia(referenceKey, bytes),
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

    private fun reopen(overlays: List<PageElement>): OpenedDocument {
        val output = ByteArrayOutputStream()
        Typen27TestWriter.write(documentWith(overlays), TestBodies.store, output)
        return serializer.deserialize(ByteArrayInputStream(output.toByteArray()))
    }

    private fun imagesOf(opened: OpenedDocument): List<ImageElement> =
        opened.document.pages.flatMap { it.overlays }.filterIsInstance<ImageElement>()

    // ============================================================
    // 키 공유
    // ============================================================

    @Test
    fun `같은 항목 이름의 이미지 셋은 열린 뒤 원본 키 하나와 원본 하나를 공유한다`() {
        val media = testMedia("media/img-shared.png", solidPng(Color.RED))
        val element = { id: String ->
            testImage(
                id = ElementId(id),
                bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(914_400), bottom = Emu(914_400)),
                zOrder = 0,
                media = media,
                mimeType = "image/png"
            )
        }
        val opened = reopen(listOf(element("a"), element("b"), element("c")))
        val images = imagesOf(opened)

        assertThat(images).hasSize(3)
        assertThat(images[1].body).isSameInstanceAs(images[0].body)
        assertThat(images[2].body).isSameInstanceAs(images[0].body)
        assertThat(opened.bodies.peek(images[2].body)).isSameInstanceAs(opened.bodies.peek(images[0].body))
    }

    @Test
    fun `대조 - 항목 이름이 다른 이미지는 원본 키가 다르다`() {
        val opened = reopen(listOf(image("a", "media/img-a.png", solidPng(Color.RED)), image("b", "media/img-b.png", solidPng(Color.RED))))
        val images = imagesOf(opened)

        assertThat(images[1].body).isNotSameInstanceAs(images[0].body)
    }

    // ============================================================
    // 디코드 불가
    // ============================================================

    private val undecodable = byteArrayOf(0x01, 0x02, 0x03, 0x04)

    @Test
    fun `디코드할 수 없는 이미지도 열리고 LOD 가 Undecodable 이다`() {
        val opened = reopen(listOf(image("broken", "media/img-broken.png", undecodable)))

        assertThat(imagesOf(opened).single().lod).isEqualTo(ImageLod.Undecodable)
    }

    @Test
    fun `대조 - 디코드할 수 있는 이미지는 LOD 가 인코딩된 축소판이다`() {
        val opened = reopen(listOf(image("ok", "media/img-ok.png", solidPng(Color.RED))))

        val lod = imagesOf(opened).single().lod
        assertWithMessage("디코드 가능한 4×4 PNG 의 LOD 가 $lod").that(lod).isInstanceOf(ImageLod.Encoded::class.java)
        lod as ImageLod.Encoded
        assertThat(lod.widthPx to lod.heightPx).isEqualTo(4 to 4)
    }

    /** 원본이 메모리에 없는 [element] 를 [target] 매체로 160 dpi 캔버스에 그린 비트맵. */
    private fun renderWithoutOriginal(element: ImageElement, target: RenderTarget): Bitmap {
        val bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        ImageRendererImpl(ImageBitmapCache(), cropGeometry = DefaultImageCropGeometry())
            .render(Canvas(bitmap), element, RenderMediaContext(target = target, dpi = 160f, bodies = MemoryBodyStore()))
        return bitmap
    }

    private fun lodOnly(lod: ImageLod): ImageElement = ImageElement(
        id = ElementId("lod-only"),
        bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(914_400), bottom = Emu(914_400)),
        zOrder = 0,
        body = testMedia("media/img-lod-only.png").key,
        mimeType = "image/png",
        lod = lod
    )

    @Test
    fun `원본이 없고 LOD 가 Undecodable 이면 화면은 대체 표시를 그린다`() {
        val bitmap = renderWithoutOriginal(lodOnly(ImageLod.Undecodable), RenderTarget.Screen)

        // (80, 30) 은 1 inch 박스 안이고 대각선 X 와 테두리에서 떨어진 점 — 대체 표시의 채우기 색 #F0F0F0.
        assertThat(bitmap.getPixel(80, 30)).isEqualTo(0xFFF0F0F0.toInt())
    }

    @Test
    fun `대조 - 원본이 없어도 LOD 가 있으면 화면은 LOD 를 그린다`() {
        val encoded = BitmapImageLodEncoder().encode(
            com.starpiece.typen.document.MediaBody(
                com.starpiece.typen.document.MediaBytes(solidPng(Color.BLUE))
            )
        )
        val bitmap = renderWithoutOriginal(lodOnly(encoded), RenderTarget.Screen)

        // LOD 는 WebP lossy 라 색이 몇 단계 어긋날 수 있다 — 파랑이 우세한지만 본다(대체 표시 #F0F0F0 · 흰 배경과 구별).
        val pixel = bitmap.getPixel(80, 80)
        assertWithMessage("LOD 자리의 픽셀 #%s", Integer.toHexString(pixel))
            .that(Color.blue(pixel) > 200 && Color.red(pixel) < 60 && Color.green(pixel) < 60).isTrue()
    }

    @Test
    fun `원본으로만 그리는 PDF 는 원본이 없으면 실패한다`() {
        assertThrows(BodyUnavailableException::class.java) {
            renderWithoutOriginal(lodOnly(ImageLod.Undecodable), RenderTarget.Pdf)
        }
    }
}
