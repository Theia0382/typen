package com.starpiece.docunote.presentation.library.thumbnail

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.layout.FontResolver
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * [CanvasThumbnailGenerator] 단위 테스트
 *
 * # 검증 시나리오 (TG-1 ~ TG-6)
 *
 * - **TG-1**: 빈 Document → outputFile 생성 (file.exists() && length > 0)
 * - **TG-2**: 일반 Document → 생성 성공
 * - **TG-3**: 출력 디렉토리 자동 생성 (부모 폴더 부재 → mkdirs)
 * - **TG-4**: WEBP 형식 (헤더 매직 넘버 검증)
 * - **TG-5**: 잘못된 경로 (read-only 디렉토리) → false 반환
 * - **TG-6**: 의존성 검증 — width/height/quality 잘못된 값 → IllegalArgumentException
 *
 * # 검증 시나리오 — 계열 α (page-local 스냅샷, recording-canvas oracle)
 *
 * [renderToCanvas] internal seam 을 mockk `relaxed` [Canvas] 로 구동해 draw 호출 인자를
 * 스냅샷한다. mock Canvas 는 `translate`/`scale` 를 기록만 하고 이후 draw 인자를 변환하지
 * 않으므로(선례 `ImageRendererImplBorderTest`), 기록되는 좌표는 항상 page-local px 다 —
 * 아래는 A4(595.2756×841.8898px @72dpi) + 40mm margin contentArea
 * clipRect(113.3858,113.3858,481.8898,728.5039) 리터럴 기준이다.
 *
 * - **CTG-DPI-1**: 배경 `drawRect` 기록 [1](흰 용지) + `clipRect` 가 72dpi page-local 리터럴과 일치
 * - **CTG-MOD-1**: 텍스트·손글씨·도형·이미지 4 modality 를 담은 문서 → 각 서브렌더러의
 *   draw 호출이 발생하고 좌표가 contentArea clip 리터럴 안에 있음
 * - **CTG-CROP-1**: crop 적용 이미지 → `drawBitmap` 의 src Rect(crop 사상, 실 PNG 픽셀 치수
 *   기준 수기 산출 리터럴) + dst 좌표(72dpi 리터럴) 스냅샷
 *
 * # Robolectric 제약
 *
 * Robolectric 환경에서 Canvas/Bitmap 동작은 실 디바이스와 차이가 있을 수 있다.
 * TG 계열은 파일 생성 + 기본 헤더 검증에 초점을 맞추고, 픽셀 정확도는 검증하지 않는다.
 * CTG 계열은 recording-canvas 로 draw 호출 인자(간접 oracle)를 검증한다 — 실 픽셀 최종
 * 판정은 실기기 검증이 1차 근거다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CanvasThumbnailGeneratorTest : BaseTest() {

    private lateinit var stackFactory: ThumbnailRenderingStackFactory
    private lateinit var generator: CanvasThumbnailGenerator
    private lateinit var tempDir: File

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // Robolectric 환경에서 실제 FontResolver 사용
        // (isIncludeAndroidResources = true 로 main assets 공유)
        val fontResolver = FontResolver(context.assets)
        // byteSourceResolver 인자 명시 주입.
        //   테스트 영역 안 placeholder fallback 영역 안 EMPTY resolver 정합.
        stackFactory = ThumbnailRenderingStackFactory(
            context = context,
            logger = NoOpLogger,
            fontResolver = fontResolver,
            byteSourceResolver = ImageByteSourceResolver.EMPTY,
        )
        generator = CanvasThumbnailGenerator(
            stackFactory = stackFactory,
            width = 100,    // 테스트 속도 위해 작은 사이즈
            height = 140,
            webpQuality = 85,
            dispatcher = Dispatchers.Unconfined,
        )
        tempDir = File(context.cacheDir, "test-thumbnails").apply { mkdirs() }
    }

    @After
    fun teardown() {
        tempDir.deleteRecursively()
    }

    /** TG-1: 빈 Document → outputFile 생성 */
    @Test
    fun TG1_emptyDocumentGeneratesFile() = runTest {
        val outputFile = File(tempDir, "empty.webp")
        val doc = Document.createEmpty()

        val result = generator.generate(doc, outputFile)

        assertThat(result).isTrue()
        assertThat(outputFile.exists()).isTrue()
        assertThat(outputFile.length()).isGreaterThan(0L)
    }

    /** TG-3: 출력 디렉토리 자동 생성 — 부모 폴더 부재 시 mkdirs */
    @Test
    fun TG3_creatsParentDirectoryAutomatically() = runTest {
        val nestedDir = File(tempDir, "nested/sub/dir")
        // 부모 폴더 의도적으로 미생성
        assertThat(nestedDir.exists()).isFalse()

        val outputFile = File(nestedDir, "auto.webp")
        val result = generator.generate(Document.createEmpty(), outputFile)

        assertThat(result).isTrue()
        assertThat(nestedDir.exists()).isTrue()
        assertThat(outputFile.exists()).isTrue()
    }

    /** TG-5: 쓰기 불가능한 경로 → false (예외 흡수, P4) */
    @Test
    fun TG5_unwritablePathReturnsFalse() = runTest {
        // 부모가 일반 파일인 경로 → mkdirs 실패 → FileNotFoundException → false
        val blockingFile = File(tempDir, "blocking-file")
        blockingFile.writeText("not a directory")

        val outputFile = File(blockingFile, "child.webp")  // blockingFile/child.webp — 부모가 파일이라 불가
        val result = generator.generate(Document.createEmpty(), outputFile)

        assertThat(result).isFalse()
        assertThat(outputFile.exists()).isFalse()
    }

    /** TG-6: 잘못된 width → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_zeroWidthThrows() {
        CanvasThumbnailGenerator(stackFactory, width = 0)
    }

    /** TG-6: 잘못된 height → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_negativeHeightThrows() {
        CanvasThumbnailGenerator(stackFactory, height = -1)
    }

    /** TG-6: 잘못된 webpQuality (>100) → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_excessiveQualityThrows() {
        CanvasThumbnailGenerator(stackFactory, webpQuality = 101)
    }

    /** TG-6: 잘못된 webpQuality (<0) → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_negativeQualityThrows() {
        CanvasThumbnailGenerator(stackFactory, webpQuality = -1)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CTG-DPI-1 / CTG-MOD-1 / CTG-CROP-1 — 계열 α (page-local 스냅샷, recording-canvas)
    // ─────────────────────────────────────────────────────────────────────────

    /** 72dpi A4 + 40mm margin 의 page-local contentArea clip 리터럴 (부록 A). */
    private val contentAreaClip = RectF(113.3858f, 113.3858f, 481.8898f, 728.5039f)

    /**
     * CTG-DPI-1: 배경 `drawRect` 기록 [1](흰 용지, offset 없음) + `clipRect` 가 72dpi
     * page-local 리터럴과 일치한다.
     *
     * # pre-fix RED
     *
     * 재구성 이전 팩토리는 Robolectric density 1.0 → 160dpi 를 반환해 흰 용지가
     * (0,0,1322.8346,1870.8661), clipRect 가 (251.9685,251.9685,1070.8661,1618.8976) 로
     * 기록되어 본 72dpi 리터럴 단언이 실패했다.
     */
    @Test
    fun CTG_DPI_1_backgroundAndClipRect_match72dpiPageLocalLiterals() {
        val document = Document.createEmpty() // A4 Portrait + 40mm margin (PageSettings.DEFAULT)
        val stack = stackFactory.create(document)
        stack.layoutEngine.calculateLayout(document)

        val backgroundRects = mutableListOf<RectF>()
        val clipRects = mutableListOf<RectF>()
        val canvas = mockk<Canvas>(relaxed = true)
        every {
            canvas.drawRect(any<Float>(), any<Float>(), any<Float>(), any<Float>(), any<Paint>())
        } answers {
            backgroundRects += RectF(firstArg<Float>(), secondArg<Float>(), thirdArg<Float>(), arg<Float>(3))
        }
        every { canvas.clipRect(any<RectF>()) } answers {
            clipRects += RectF(firstArg<RectF>())
            true
        }

        generator.renderToCanvas(canvas, document, stack)

        // 배경 drawRect 는 그림자[0] / 흰 용지[1] / 테두리[2] 순 3회 — 기록 [1] 대조
        // (§2.14 배경 drawRect 호출 식별 규칙 — 첫 호출[0]은 SHADOW_OFFSET_PX 만큼 offset 되어 있다).
        assertThat(backgroundRects).hasSize(3)
        val whitePaper = backgroundRects[1]
        assertThat(whitePaper.left).isWithin(0.01f).of(0f)
        assertThat(whitePaper.top).isWithin(0.01f).of(0f)
        assertThat(whitePaper.right).isWithin(0.01f).of(595.2756f)
        assertThat(whitePaper.bottom).isWithin(0.01f).of(841.8898f)

        assertThat(clipRects).hasSize(1)
        val clip = clipRects[0]
        assertThat(clip.left).isWithin(0.01f).of(contentAreaClip.left)
        assertThat(clip.top).isWithin(0.01f).of(contentAreaClip.top)
        assertThat(clip.right).isWithin(0.01f).of(contentAreaClip.right)
        assertThat(clip.bottom).isWithin(0.01f).of(contentAreaClip.bottom)
    }

    /** id 로 텍스트·손글씨·도형·이미지 overlay 를 모두 담은 첫 페이지 문서를 만든다. */
    private fun fourModalityDocument(imageReferenceKey: String): Document {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Docunote", format = TextFormat()))
        )
        val stroke = StrokeElement(
            id = ElementId("stroke-ctg-mod-1"),
            bounds = RectEMU(left = 3_000_000, top = 3_000_000, right = 3_500_000, bottom = 3_500_000),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = 3_000_000, y = 3_000_000, pressure = 1f, timestamp = 0L),
                StrokePoint(x = 3_500_000, y = 3_500_000, pressure = 1f, timestamp = 1L)
            )
        )
        val shape = ShapeElement(
            id = ElementId("shape-ctg-mod-1"),
            bounds = RectEMU(left = 4_000_000, top = 4_000_000, right = 4_500_000, bottom = 4_500_000),
            zOrder = 1,
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(4_000_000, 4_000_000),
                    PointEMU(4_500_000, 4_500_000)
                )
            ),
            style = ShapeStyle.DEFAULT
        )
        val image = ImageElement(
            id = ElementId("image-ctg-mod-1"),
            bounds = RectEMU(left = 2_000_000, top = 6_000_000, right = 2_500_000, bottom = 6_500_000),
            zOrder = 2,
            referenceKey = imageReferenceKey,
            mimeType = "image/png"
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(stroke, shape, image),
            flow = TextFlow(paragraphs = listOf(paragraph))
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /** [width]×[height] 실 PNG 바이트 (Robolectric native graphics 모드 — 실 Skia 인코딩). */
    private fun realPngBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /** 모든 referenceKey 에 동일 고정 byte 를 반환하는 resolver fixture. */
    private fun fixedImageResolver(bytes: ByteArray): ImageByteSourceResolver =
        object : ImageByteSourceResolver {
            override fun resolveBytes(referenceKey: String): ByteArray? = bytes
        }

    /** [byteSourceResolver] 만 교체한 격리 [ThumbnailRenderingStackFactory]. */
    private fun stackFactoryWithResolver(byteSourceResolver: ImageByteSourceResolver): ThumbnailRenderingStackFactory {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return ThumbnailRenderingStackFactory(
            context = context,
            logger = NoOpLogger,
            fontResolver = FontResolver(context.assets),
            byteSourceResolver = byteSourceResolver,
        )
    }

    /**
     * CTG-MOD-1: 텍스트·손글씨·도형·이미지 4 modality — 각 서브렌더러의 실제 draw 호출이
     * 발생하고 그 좌표가 contentArea clip 리터럴 안임을 단언한다.
     *
     * # pre-fix RED
     *
     * 재구성 이전(160dpi) 에서는 본 fixture 의 EMU 좌표가 72dpi 대비 약 2.22배 큰 px 로
     * 기록되어 72dpi 전용 [contentAreaClip] 리터럴 밖으로 벗어나 실패한다.
     */
    @Test
    fun CTG_MOD_1_fourModalities_drawWithinContentAreaClip() {
        val referenceKey = "media/img-ctg-mod-1.png"
        val factory = stackFactoryWithResolver(fixedImageResolver(realPngBytes(width = 40, height = 40)))
        val document = fourModalityDocument(referenceKey)
        val stack = factory.create(document)
        stack.layoutEngine.calculateLayout(document)

        val textCalls = mutableListOf<RectF>() // (x, x, y, y) 형태로 point 를 RectF 에 재사용
        val pathBoundsList = mutableListOf<RectF>()
        val bitmapDstRects = mutableListOf<RectF>()
        val canvas = mockk<Canvas>(relaxed = true)
        every {
            canvas.drawText(any<String>(), any<Float>(), any<Float>(), any<Paint>())
        } answers {
            val x = secondArg<Float>()
            val y = thirdArg<Float>()
            textCalls += RectF(x, y, x, y)
        }
        every { canvas.drawPath(any<Path>(), any<Paint>()) } answers {
            val bounds = RectF()
            firstArg<Path>().computeBounds(bounds, true)
            pathBoundsList += bounds
        }
        every {
            canvas.drawBitmap(any<Bitmap>(), any(), any<RectF>(), any<Paint>())
        } answers {
            bitmapDstRects += RectF(thirdArg<RectF>())
        }

        val generatorUnderTest = CanvasThumbnailGenerator(stackFactory = factory, dispatcher = Dispatchers.Unconfined)
        generatorUnderTest.renderToCanvas(canvas, document, stack)

        fun assertWithinClip(rect: RectF, label: String) {
            assertThat(rect.left).isAtLeast(contentAreaClip.left)
            assertThat(rect.top).isAtLeast(contentAreaClip.top)
            assertThat(rect.right).isAtMost(contentAreaClip.right)
            assertThat(rect.bottom).isAtMost(contentAreaClip.bottom)
        }

        // 텍스트 — drawText 최소 1회, 좌표가 clip 안.
        assertThat(textCalls).isNotEmpty()
        textCalls.forEach { assertWithinClip(it, "text") }

        // 손글씨 + 도형 — drawPath 2회(stroke, shape), 각 Path bounds 가 clip 안.
        assertThat(pathBoundsList).hasSize(2)
        pathBoundsList.forEach { assertWithinClip(it, "path") }

        // 이미지 — drawBitmap 1회, dst 가 clip 안.
        assertThat(bitmapDstRects).hasSize(1)
        assertWithinClip(bitmapDstRects[0], "image")
    }

    /**
     * CTG-CROP-1: crop 적용 이미지 — `drawBitmap` 의 src Rect(crop 사상) + dst 좌표를
     * 독립 리터럴과 대조한다.
     *
     * # 리터럴 출처 (수기 산출 — production 산식 재유도 아님)
     *
     * fixture PNG 는 본 테스트가 직접 만든 200×100 픽셀 고정 치수([realPngBytes]). crop
     * 분율 (0.25, 0.25, 0.75, 0.75) 을 그 고정 치수에 곱하면 `src = Rect(50, 25, 150, 75)`
     * — 반올림이 개입하지 않는 정수 값이라 fixture 선택만으로 리터럴이 고정된다.
     * dst EMU 는 12,700 의 배수로 선택해 72dpi 환산 시 정수 px 리터럴이 되도록 했다.
     *
     * # pre-fix RED
     *
     * dst 는 DPI 민감(재구성 이전 160dpi 에서 약 2.22배 큰 px 로 기록되어 리터럴과 불일치).
     * src 는 crop 분율 × 픽셀 치수로만 정해져 DPI 와 무관하므로 pre-fix 에도 일치한다
     * (Planning worklog §2.14 CTG-CROP-1 의 "RED — dst 가 160dpi 좌표" 서술과 정합).
     */
    @Test
    fun CTG_CROP_1_croppedImage_srcAndDstMatchLiterals() {
        val referenceKey = "media/img-ctg-crop-1.png"
        val factory = stackFactoryWithResolver(fixedImageResolver(realPngBytes(width = 200, height = 100)))

        val imageElement = ImageElement(
            id = ElementId("image-ctg-crop-1"),
            // 12,700 의 배수 EMU — 72dpi 환산 시 정수 px (200,200)~(300,350).
            bounds = RectEMU(left = 2_540_000, top = 2_540_000, right = 3_810_000, bottom = 4_445_000),
            zOrder = 0,
            referenceKey = referenceKey,
            mimeType = "image/png",
            style = ImageStyle(crop = ImageCrop(left = 0.25f, top = 0.25f, right = 0.75f, bottom = 0.75f))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(imageElement),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val stack = factory.create(document)
        stack.layoutEngine.calculateLayout(document)

        val srcRects = mutableListOf<Rect?>()
        val dstRects = mutableListOf<RectF>()
        val canvas = mockk<Canvas>(relaxed = true)
        every {
            canvas.drawBitmap(any<Bitmap>(), any(), any<RectF>(), any<Paint>())
        } answers {
            srcRects += secondArg<Rect?>()?.let { Rect(it) }
            dstRects += RectF(thirdArg<RectF>())
        }

        val generatorUnderTest = CanvasThumbnailGenerator(stackFactory = factory, dispatcher = Dispatchers.Unconfined)
        generatorUnderTest.renderToCanvas(canvas, document, stack)

        assertThat(srcRects).hasSize(1)
        val src = srcRects[0]
        assertThat(src).isNotNull()
        assertThat(src!!.left).isEqualTo(50)
        assertThat(src.top).isEqualTo(25)
        assertThat(src.right).isEqualTo(150)
        assertThat(src.bottom).isEqualTo(75)

        assertThat(dstRects).hasSize(1)
        val dst = dstRects[0]
        assertThat(dst.left).isWithin(0.01f).of(200f)
        assertThat(dst.top).isWithin(0.01f).of(200f)
        assertThat(dst.right).isWithin(0.01f).of(300f)
        assertThat(dst.bottom).isWithin(0.01f).of(350f)
    }
}
