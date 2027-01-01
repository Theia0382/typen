package com.starpiece.typen.core.rendering.assembly

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.CanonicalLayoutDpi
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.typography.PaintPoolRole
import com.starpiece.typen.platform.logging.api.NoOpLogger
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.FontFamily
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import io.mockk.spyk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [RenderStackAssembler] 단위 테스트 — 조립 산출의 격리 · 폰트 해석기 주입 · 측정 풀의 역할 · 넘긴 비트맵 캐시의 결선을 본다.
 *
 * - **격리**: 호출마다 측정 풀부터 파이프라인까지 새 인스턴스다. [RenderStackAssembler.assemble] 에 같은 캐시를 두 번 넘겨도
 *   스택 자체는 새것이다 — 편집 스코프가 재생성될 때 앞 세대 엔진 · 파이프라인을 다시 쓰지 않는다
 * - **폰트 해석기 주입**: 측정 풀은 Typeface 캐시를 풀마다 따로 쥐므로, 새 스택의 측정 풀이 처음 Paint 를 꺼낼 때 반드시 폰트
 *   해석기의 `resolve` 를 부른다. 조립 함수에 넘긴 해석기를 `spyk` 로 감싸 그 호출이 그 인스턴스에 닿는지 본다
 * - **측정 풀**: 역할이 측정이고 dpi 가 정준 측정 DPI 다 — 매체 dpi 가 측정 격자에 섞이면 매체마다 줄바꿈이 달라진다.
 *   조립이 한 곳이라 세 매체가 함께 틀어질 수 있으므로 매체 사이 비교가 아니라 이 값 관측이 커버리지다
 * - **비트맵 캐시 결선**: [RenderStackAssembler.assemble] 에 넘긴 캐시가 파이프라인 안 이미지 렌더러의 캐시다 — 편집 화면은 이
 *   캐시를 화면 원본 비트맵 준비 · 보존과 함께 쓰므로 다른 인스턴스로 갈리면 준비 신호와 그리기가 어긋난다. 이미지 한 개 페이지를
 *   PDF 매체 문맥으로 그려 그 캐시 인스턴스에 조회가 닿는지 본다(PDF 매체는 원본을 그 자리에서 디코드하는 `get` 경로다)
 *
 * 실 [FontResolver](앱 내장 폰트 assets)와 실 렌더 그래프를 쓴다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderStackAssemblerTest : BaseTest() {

    private lateinit var fontResolver: FontResolver
    private lateinit var assembler: RenderStackAssembler

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fontResolver = spyk(FontResolver(context.assets))
        assembler = RenderStackAssembler(fontResolver = fontResolver, logger = NoOpLogger, formulaFonts = TestFormulaFonts, formulaRenderer = RecordingFormulaRenderer(), cropGeometry = DefaultImageCropGeometry())
    }

    @Test
    fun `격리 조립은 호출마다 렌더 · 레이아웃 인스턴스를 새로 만든다`() {
        val document = Document.createEmpty()

        val first = assembler.assembleIsolated(document)
        val second = assembler.assembleIsolated(document)

        assertThat(second.pipeline).isNotSameInstanceAs(first.pipeline)
        assertThat(second.layoutEngine).isNotSameInstanceAs(first.layoutEngine)
        assertThat(second.measurementPaintPool).isNotSameInstanceAs(first.measurementPaintPool)
        assertThat(second.shapeRenderer).isNotSameInstanceAs(first.shapeRenderer)
        assertThat(second.imageRenderer).isNotSameInstanceAs(first.imageRenderer)
    }

    @Test
    fun `같은 캐시를 넘겨도 스택은 호출마다 새것이다`() {
        val document = Document.createEmpty()
        val cache = ImageBitmapCache()

        val first = assembler.assemble(document, cache)
        val second = assembler.assemble(document, cache)

        assertThat(second.pipeline).isNotSameInstanceAs(first.pipeline)
        assertThat(second.layoutEngine).isNotSameInstanceAs(first.layoutEngine)
        assertThat(second.imageRenderer).isNotSameInstanceAs(first.imageRenderer)
    }

    @Test
    fun `측정 풀은 조립 함수에 넘긴 폰트 해석기로 Typeface 를 얻는다`() {
        val stack = assembler.assembleIsolated(Document.createEmpty())

        stack.measurementPaintPool.acquirePaint(TextFormat(fontFamily = FontFamily.SERIF, bold = true))

        verify(atLeast = 1) { fontResolver.resolve(FontFamily.SERIF, true) }
    }

    @Test
    fun `측정 풀은 측정 역할이고 dpi 는 정준 측정 DPI 다`() {
        val stack = assembler.assembleIsolated(Document.createEmpty())

        assertWithMessage("측정 풀의 역할").that(stack.measurementPaintPool.role).isEqualTo(PaintPoolRole.MEASUREMENT)
        assertWithMessage("측정 풀의 dpi").that(stack.measurementPaintPool.dpi).isEqualTo(CanonicalLayoutDpi.DPI)
    }

    @Test
    fun `조립 함수에 넘긴 비트맵 캐시가 파이프라인 이미지 렌더러의 캐시다`() {
        val media = testMedia("media/render-stack-assembler-cache.png")
        val image = testImage(
            id = ElementId("image-render-stack-assembler"),
            bounds = RectEMU(left = Emu(300_000), top = Emu(300_000), right = Emu(1_200_000), bottom = Emu(1_200_000)),
            zOrder = 0,
            media = media,
            mimeType = "image/png",
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(image),
            flow = TextFlow(paragraphs = emptyList()),
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val passedCache = spyk(ImageBitmapCache())
        val otherCache = spyk(ImageBitmapCache())
        val stack = assembler.assemble(document, passedCache)
        assembler.assemble(document, otherCache)

        val bitmap = Bitmap.createBitmap(600, 846, Bitmap.Config.ARGB_8888)
        stack.pipeline.renderPage(
            Canvas(bitmap),
            stack.document,
            stack.document.pages.first(),
            RenderMediaContext(target = RenderTarget.Pdf, dpi = 72f, bodies = TestBodies.store),
        )
        bitmap.recycle()

        verify(atLeast = 1) { passedCache.get(media.key, media.body) }
        // 대조 — 다른 호출에 넘긴 캐시는 이 스택의 그리기와 무관하다
        verify(exactly = 0) { otherCache.get(any(), any()) }
    }
}
