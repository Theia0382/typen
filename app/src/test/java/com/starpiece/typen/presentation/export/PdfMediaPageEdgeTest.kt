package com.starpiece.typen.presentation.export

import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.rendering.ColorSpaceHint
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.typography.FontResolver
import com.starpiece.typen.platform.logging.api.NoOpLogger
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry

/**
 * PDF 매체로 그린 페이지에는 페이지 테두리가 없고 페이지 밖에 아무것도 그려지지 않는다 — 렌더 파이프라인은 문서(흰 용지 ·
 * 내용)만 그리고, 페이지를 캔버스 배경과 구분하는 테두리는 편집 화면 전용 레이어가 그린다(Renderer Spec §27).
 *
 * # 구동
 *
 * 격리 조립한 렌더 스택([com.starpiece.typen.core.rendering.assembly.RenderStackAssembler.assembleIsolated], 래스터 DPI 72)의 `renderPage` 를 `RenderTarget.Pdf` 문맥으로
 * 600 × 846 ARGB Bitmap 에 그린다. 72 dpi 에서 A4(7,560,000 × 10,692,000 EMU) = 595.2756 × 841.8898 px —
 * 용지는 안티에일리어싱 없는 채움이라 화소 중심이 용지 안인 열 0 ~ 594 · 행 0 ~ 841 만 칠해진다. 비트맵을
 * 페이지보다 크게 잡아 페이지 오른쪽 · 아래 바깥 화소를 읽는다.
 *
 * # 표본
 *
 * - 페이지 오른쪽 바로 밖 열 x = 595 (행 0 ~ 841): 용지 바로 바깥 1 px 테두리 띠 `[595.2756, 596.2756)` 가 그려지면 화소
 *   중심 595.5 를 품는 이 열이 칠해진다.
 * - 페이지 바깥 띠 x ∈ [596, 598] · y = 400, 그리고 x = 300 · y ∈ [842, 845]: 페이지 오른쪽 · 아래 바깥에 무엇이든
 *   그려지면 칠해진다.
 * - 용지의 첫 열 x = 0 (행 0 ~ 841) · 첫 행 y = 0 (열 0 ~ 594): 흰색.
 * - 대조: 빨간 채움 도형(300,000 ~ 1,200,000 EMU = 23.62 ~ 94.49 px) 안 (50, 50) 은 빨강, 용지 안
 *   (300, 400) 은 흰색 — 문서 내용은 그대로 그려진다.
 *
 * 왼쪽 · 위 가장자리의 바깥 화소는 비트맵 밖이라 읽지 않는다.
 *
 * 실 Bitmap 화소를 읽으므로 `@GraphicsMode(NATIVE)` 다(LEGACY 는 화소를 증명하지 못한다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfMediaPageEdgeTest : BaseTest() {

    private lateinit var assembler: RenderStackAssembler

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assembler = RenderStackAssembler(fontResolver = FontResolver(context.assets), logger = NoOpLogger, formulaFonts = TestFormulaFonts, formulaRenderer = RecordingFormulaRenderer(), cropGeometry = DefaultImageCropGeometry())
    }

    @Test
    fun `PDF 매체 페이지 밖에는 테두리 등 아무것도 없고 용지 가장자리는 흰색이다`() {
        val bitmap = renderPdfPage(redSquareDocument())
        try {
            assertWithMessage("도형 안 (50,50)").that(bitmap.getPixel(50, 50)).isEqualTo(Color.RED)
            assertWithMessage("용지 안 (300,400)").that(bitmap.getPixel(300, 400)).isEqualTo(WHITE)

            for (y in 0..841) {
                assertWithMessage("페이지 오른쪽 밖 열 (595,$y)").that(bitmap.getPixel(595, y)).isEqualTo(TRANSPARENT)
            }
            for (x in 596..598) {
                assertWithMessage("오른쪽 바깥 띠 ($x,400)").that(bitmap.getPixel(x, 400)).isEqualTo(TRANSPARENT)
            }
            for (y in 842..845) {
                assertWithMessage("아래 바깥 띠 (300,$y)").that(bitmap.getPixel(300, y)).isEqualTo(TRANSPARENT)
            }
            for (y in 0..841) {
                assertWithMessage("용지 첫 열 (0,$y)").that(bitmap.getPixel(0, y)).isEqualTo(WHITE)
            }
            for (x in 0..594) {
                assertWithMessage("용지 첫 행 ($x,0)").that(bitmap.getPixel(x, 0)).isEqualTo(WHITE)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun renderPdfPage(document: Document): Bitmap {
        val stack = assembler.assembleIsolated(document)
        val bitmap = Bitmap.createBitmap(BITMAP_WIDTH, BITMAP_HEIGHT, Bitmap.Config.ARGB_8888)
        val mediaContext = RenderMediaContext(
            target = RenderTarget.Pdf,
            dpi = PdfFormat.RASTER_DPI,
            bodies = TestBodies.store,
            reservedColor = ColorSpaceHint.SRGB,
            dirtyRect = null,
        )
        stack.pipeline.renderPage(Canvas(bitmap), stack.document, stack.document.pages.first(), mediaContext)
        return bitmap
    }

    /** A4 단일 페이지 + 빨간 채움 사각형(300,000 ~ 1,200,000 EMU) — 텍스트 없음. */
    private fun redSquareDocument(): Document {
        val square = ShapeElement(
            id = ElementId("shape-pdf-page-edge"),
            bounds = RectEMU(left = 300_000, top = 300_000, right = 1_200_000, bottom = 1_200_000),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(300_000, 300_000), PointEMU(1_200_000, 1_200_000))
            ),
            style = ShapeStyle.DEFAULT.withFillColor(Color.RED)
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(square),
            flow = TextFlow(paragraphs = emptyList())
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private companion object {
        const val BITMAP_WIDTH = 600
        const val BITMAP_HEIGHT = 846
        const val WHITE = 0xFFFFFFFF.toInt()
        const val TRANSPARENT = 0x00000000
    }
}
