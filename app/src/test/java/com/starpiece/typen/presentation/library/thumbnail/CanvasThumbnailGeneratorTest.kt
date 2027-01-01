package com.starpiece.typen.presentation.library.thumbnail

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.core.rendering.assembly.RenderStack
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.platform.logging.api.NoOpLogger
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.generate
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [CanvasThumbnailGenerator] 단위 테스트
 *
 * # 검증 시나리오 (TG-1, TG-3, TG-5, TG-6 — 파일 생성 스모크)
 *
 * - **TG-1**: 빈 Document → outputFile 생성 (file.exists() && length > 0)
 * - **TG-3**: 출력 디렉토리 자동 생성 (부모 폴더 부재 → mkdirs)
 * - **TG-5**: 잘못된 경로 (read-only 디렉토리) → false 반환
 * - **TG-6**: 의존성 검증 — width/height/quality 잘못된 값 → IllegalArgumentException
 *
 * TG-2 "일반 Document → 생성 성공" 에 해당하는 관측은 recording-canvas 계열 α/β 가 대체한다.
 * WEBP 헤더(매직 넘버) 자체를 단언하는 가드는 **현재 없다** — TG-1 은 `exists() && length > 0`
 * 스모크까지만 본다. (`LocalLibraryRepositoryTest` 의 RIFF 바이트는 fake generator 가 기록하는
 * fixture 이지 본 생성기 산출물이 아니다.)
 *
 * # 검증 시나리오 — 계열 α (page-local 스냅샷, recording-canvas oracle)
 *
 * [renderToCanvas] internal seam 을 mockk `relaxed` [Canvas] 로 구동해 draw 호출 인자를
 * 스냅샷한다. mock Canvas 는 `translate`/`scale` 를 기록만 하고 이후 draw 인자를 변환하지
 * 않으므로(선례 `ImageRendererImplBorderTest`), 기록되는 좌표는 항상 page-local px 다 —
 * 아래는 A4(595.2756×841.8898px @72dpi) **2블록 clip 모델** 기준이다: 텍스트 블록·element
 * 블록(손글씨·도형·이미지) 모두 page bounds `clipRect(0,0,595.2756,841.8898)` 로 clip 한다 —
 * 두 블록의 clip extent 는 동일하며, 이 파일의 판별자는 `hasSize(2)` + [텍스트, element]
 * 기록 순서뿐이다 — 순서 4성질(배경이 첫 clip 보다 앞 / 텍스트가 첫 블록 안 / element 가
 * 둘째 블록 안 / 두 clip 사이 restore 1회) 단언은 `DefaultPageRendererTest` 가 보유한다.
 * `clipRect` 가 [텍스트, element] 순서로 정확히 2회 기록된다.
 *
 * - **CTG-DPI-1**: 배경 `drawRect` 기록 [1](흰 용지) + `clipRect` 2회가 [텍스트=page bounds,
 *   element=page bounds] 72dpi page-local 리터럴과 순서대로 일치(두 값이 같으므로 판별은
 *   순서·개수가 진다)
 * - **CTG-MOD-1**: 텍스트·손글씨·도형·이미지 4 modality 를 담은 문서(element 는 여백 존
 *   fixture) → 각 서브렌더러의 draw 호출이 발생하고, 텍스트 좌표는 contentArea 리터럴 안 /
 *   손글씨·도형·이미지 좌표는 page bounds 리터럴 안(dispatch 층위 가드 — clip 자체의 강제는
 *   CTG-DPI-1·CTG-VIS-1 담당)
 * - **CTG-CROP-1**: crop 적용 이미지 → `drawBitmap` 의 src Rect(crop 사상, 실 PNG 픽셀 치수
 *   기준 수기 산출 리터럴) + dst 좌표(72dpi 리터럴) 스냅샷
 * - **CTG-ORDER-1**: 표면-정합 변환이 `translate` → `scale` 순서로 정확히 1세트만 적용
 *
 * # 검증 시나리오 — real Bitmap 픽셀 oracle
 *
 * - **CTG-VIS-1**: 여백 존 element 가 real `Canvas(Bitmap)` 산출 픽셀에서 실제로 보인다
 *   (채움 표본 = 채움 색 / 빈 contentArea 대조 표본 = 흰 용지). 유일하게 실 Skia 클리핑
 *   결과를 직접 판정하는 가드이며, 클래스 단위 `@GraphicsMode(NATIVE)` 가 그 전제다
 * - **CTG-VIS-2**: page 경계를 넘는 element 의 초과분이 contain-fit 좌우 여백 밴드에서
 *   실제로 잘려 보이지 않는다(AC1 — page 경계 상한 방향의 픽셀 증거, CTG-VIS-1 과 대칭)
 *
 * # 검증 시나리오 — 계열 β (표면 정합, fit 민감, recording-canvas oracle)
 *
 * mock Canvas 는 `scale`/`translate` 호출을 기록만 하고 이후 draw 인자를 변환하지 않으므로
 * (계열 α 와 동일 전제), 계열 β 는 **기록된 `scale`/`translate` 인자 자체**만을 독립 리터럴과
 * 대조한다 (부록 A 재계산 확정값, 400×560 구동 치수 고정).
 *
 * - **CTG-FIT-1**: A4 세로 → `scale(0.665170f, 0.665170f)` + `translate(2.0202f, 0f)`
 * - **CTG-FIT-2**: A5 → `scale(0.940741f, 0.940741f)` + `translate(2.6667f, 0f)` (상한 1.0 인접,
 *   무-clamp 확인)
 * - **CTG-FIT-3**: wide A4(실효 치수 841.8898×595.2756px) → `scale(0.475122f, 0.475122f)` +
 *   `translate(0f, 138.5859f)`. 배경·텍스트 clip·element clip 이 모두 같은 `pageSize` 원값을
 *   소비하므로 세 extent 가 wide 리터럴 `(0,0,841.8898,595.2756)` 로 전부 정합한다(텍스트
 *   clip 도 page bounds — contentArea 는 더 이상 clip extent 가 아니다)
 * - **CTG-FIT-4**: 정사각(7,200,000×7,200,000 EMU) → `scale(0.705556f, 0.705556f)` +
 *   `translate(0f, 80.0f)` + 배경 `(0,0,566.9291,566.9291)` (isWide 파생과 무관하게 실효
 *   치수 그대로 소비됨을 확인)
 * - **CTG-EQ**: P1 등식 — 기록된 `scale` 인자 × 독립 리터럴 페이지 높이 == 비트맵 높이 리터럴
 *   (리터럴×리터럴 금지, production 함수 재호출 금지)
 *
 * # Robolectric 제약과 oracle 층위
 *
 * Robolectric 환경에서 Canvas/Bitmap 동작은 실 디바이스와 차이가 있을 수 있다.
 * TG 계열은 파일 생성 스모크에 초점을 맞추고, 인코딩 헤더는 검증하지 않는다.
 * 계열 α/β 는 recording-canvas 로 draw 호출 인자(간접 oracle)를 검증하고, CTG-VIS-1 은
 * `@GraphicsMode(NATIVE)` 아래 real Bitmap 픽셀 표본을 직접 판정한다 — 다만 픽셀 표본은
 * 점 관측이라 화면 전체의 시각 정합 최종 판정은 여전히 실기기 검증이 1차 근거다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasThumbnailGeneratorTest : BaseTest() {

    private lateinit var stackAssembler: RenderStackAssembler
    private lateinit var generator: CanvasThumbnailGenerator
    private lateinit var fitGenerator: CanvasThumbnailGenerator
    private lateinit var tempDir: File

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // Robolectric 환경에서 실제 FontResolver 사용
        // (isIncludeAndroidResources = true 로 main assets 공유)
        val fontResolver = FontResolver(context.assets)
        stackAssembler = RenderStackAssembler(fontResolver = fontResolver, logger = NoOpLogger, formulaFonts = TestFormulaFonts, formulaRenderer = RecordingFormulaRenderer(), cropGeometry = DefaultImageCropGeometry())
        generator = CanvasThumbnailGenerator(
            renderStackAssembler = stackAssembler,
            width = 100,    // 테스트 속도 위해 작은 사이즈
            height = 140,
            webpQuality = 85,
            dispatcher = Dispatchers.Unconfined,
        )
        // 계열 β (CTG-FIT/CTG-EQ) 는 실 결선 구동 치수 400×560 고정(§2.14 4항) — 부록 A 리터럴 전제.
        fitGenerator = CanvasThumbnailGenerator(renderStackAssembler = stackAssembler, dispatcher = Dispatchers.Unconfined)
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
        CanvasThumbnailGenerator(stackAssembler, width = 0)
    }

    /** TG-6: 잘못된 height → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_negativeHeightThrows() {
        CanvasThumbnailGenerator(stackAssembler, height = -1)
    }

    /** TG-6: 잘못된 webpQuality (>100) → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_excessiveQualityThrows() {
        CanvasThumbnailGenerator(stackAssembler, webpQuality = 101)
    }

    /** TG-6: 잘못된 webpQuality (<0) → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_negativeQualityThrows() {
        CanvasThumbnailGenerator(stackAssembler, webpQuality = -1)
    }

    /**
     * XP-4: 걸침 chain 문서(저장 chain = EphemeralPage 0건, 자기 격자 재-layout 으로 overflow
     * 하는 다량 문단) → `generate()` 성공 + 산출 파일 생성 — [CanvasThumbnailGenerator.generate]
     * 가 `stack.document`(laid-out 산출)를 렌더 대상으로 소비 전환한 뒤에도 정상 회귀임을
     * 확인한다. 오라클은 일부러 약하다(파일 생성 스모크) — 시각 판정은 실기기 N2 가 1차 근거다.
     */
    @Test
    fun XP4_straddlingChainDocumentGeneratesFileAfterRelayoutAdoption() = runTest {
        val paragraphs = (0 until 150).map { i ->
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(
                    Run(
                        id = RunId.generate(),
                        text = "문단 $i 오버플로우 검증용 고정 길이 텍스트 내용입니다",
                        format = TextFormat()
                    )
                )
            )
        }
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs)
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val outputFile = File(tempDir, "straddling.webp")

        val result = fitGenerator.generate(document, outputFile)

        assertThat(result).isTrue()
        assertThat(outputFile.exists()).isTrue()
        assertThat(outputFile.length()).isGreaterThan(0L)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CTG-DPI-1 / CTG-MOD-1 / CTG-CROP-1 — 계열 α (page-local 스냅샷, recording-canvas)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 72dpi A4 + 40mm margin 의 page-local contentArea 리터럴 (부록 A) — clip extent 가 아니라
     * **텍스트 draw 좌표 단언용**(텍스트는 여전히 contentArea 안에 배치된다, D17=A 는 clip 만
     * page bounds 로 넓힌다). clip 단언은 두 블록 모두 [pageBoundsClip] 을 쓴다.
     */
    private val contentAreaRect = RectF(113.3858f, 113.3858f, 481.8898f, 728.5039f)

    /** page-bounds 리터럴 (A4 세로 실효 치수, 72dpi) — [0] 텍스트·[1] element 두 clip 블록 모두. */
    private val pageBoundsClip = RectF(0f, 0f, 595.2756f, 841.8898f)

    /**
     * CTG-DPI-1: 배경 흰 용지 `drawRect` 기록 [0] 과 2블록 clip 을 72dpi page-local 리터럴로
     * 봉인한다 — `clipRect` 는 [0] 텍스트 블록 다음 [1] element 블록 순으로 정확히 2회
     * 기록되며, 두 블록 모두 page bounds 로 clip extent 가 같다(D17=A) — extent 만으로는
     * 2블록 구조가 관측되지 않으므로 `hasSize(2)` 가 유일 판별자다.
     *
     * 배경 `drawRect` 는 흰 용지 1회다(페이지 테두리는 화면 전용이라 렌더 파이프라인이 그리지
     * 않는다). 그 4성분이 A4 세로 595.2756×841.8898px 리터럴과 일치함을 함께 봉인해, page-local px 좌표계(72dpi) 자체가
     * 흔들리면 clip 리터럴과 배경 리터럴이 동시에 깨지도록 한다.
     *
     * # pre-fix RED
     *
     * Stage 35 이전에는 첫 clip 이 contentArea(113.3858,113.3858,481.8898,728.5039) 였고,
     * 그 상태에서 이 단언(page bounds 리터럴)은 RED 였다.
     */
    @Test
    fun CTG_DPI_1_backgroundAndClipRect_match72dpiPageLocalLiterals() {
        val document = Document.createEmpty() // A4 Portrait + 40mm margin (PageSettings.DEFAULT)
        val stack = stackAssembler.assembleIsolated(document)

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

        // 구동 치수는 실 결선 400×560 로 고정한다 (§2.14 4항) — 100×140 은 인코딩 스모크 전용.
        fitGenerator.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        // 배경 drawRect 는 흰 용지 1회 — 페이지 테두리(화면 전용)는 썸네일에 그려지지 않는다.
        assertThat(backgroundRects).hasSize(1)
        val whitePaper = backgroundRects[0]
        assertThat(whitePaper.left).isWithin(0.01f).of(0f)
        assertThat(whitePaper.top).isWithin(0.01f).of(0f)
        assertThat(whitePaper.right).isWithin(0.01f).of(595.2756f)
        assertThat(whitePaper.bottom).isWithin(0.01f).of(841.8898f)

        // 2블록 clip — [0] 텍스트 / [1] element, 둘 다 page bounds(= pageSize 실효 치수 원값,
        // D17=A) — extent 는 같고 `hasSize(2)` + 순서만이 2블록을 구분한다.
        assertThat(clipRects).hasSize(2)
        val textClip = clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(pageBoundsClip.left)
        assertThat(textClip.top).isWithin(0.01f).of(pageBoundsClip.top)
        assertThat(textClip.right).isWithin(0.01f).of(pageBoundsClip.right)
        assertThat(textClip.bottom).isWithin(0.01f).of(pageBoundsClip.bottom)
        val elementClip = clipRects[1]
        assertThat(elementClip.left).isWithin(0.01f).of(pageBoundsClip.left)
        assertThat(elementClip.top).isWithin(0.01f).of(pageBoundsClip.top)
        assertThat(elementClip.right).isWithin(0.01f).of(pageBoundsClip.right)
        assertThat(elementClip.bottom).isWithin(0.01f).of(pageBoundsClip.bottom)
    }

    /**
     * id 로 텍스트·손글씨·도형·이미지 overlay 를 모두 담은 첫 페이지 문서를 만든다.
     *
     * 손글씨·도형·이미지 bounds 는 contentArea 밖(여백 존, `x,y ∈ 200_000..1_200_000` EMU)
     * 에 배치한다 — 여백 element 가 page bounds 블록에서 dispatch·draw 되는 계약을 fixture 로
     * 명문화한다. 2블록 clip 모델 전에도 dispatch 자체는 발생했고(mock Canvas 는 클리핑을
     * 수행하지 않는다) 실 캔버스의 contentArea clip 에 잘려 보이지 않았을 뿐이다 — 그래서 본
     * fixture 를 쓰는 CTG-MOD-1 은 dispatch 층위 가드다.
     * 텍스트는 layoutEngine 이 contentArea 안에 자동 배치하므로 별도 좌표 지정이 없다.
     *
     * 각 element 의 72dpi page-local px 봉투(개별 귀속 단언의 기대값):
     * 손글씨 `16..32px` (203_200..406_400 EMU) / 도형 `40..56px` (508_000..711_200 EMU) /
     * 이미지 `64..80px` (812_800..1_016_000 EMU) — 전부 contentArea 좌변(113.3858px) 왼쪽.
     */
    private fun fourModalityDocument(
        imageReferenceKey: String,
        imageBytes: ByteArray = byteArrayOf(1, 2, 3, 4),
    ): Document {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Typen", format = TextFormat()))
        )
        val stroke = testStroke(
            id = ElementId("stroke-ctg-mod-1"),
            bounds = RectEMU(left = Emu(203_200), top = Emu(203_200), right = Emu(406_400), bottom = Emu(406_400)),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = Emu(203_200), y = Emu(203_200), pressure = 1f, timestamp = 0L),
                StrokePoint(x = Emu(406_400), y = Emu(406_400), pressure = 1f, timestamp = 1L)
            )
        )
        val shape = ShapeElement(
            id = ElementId("shape-ctg-mod-1"),
            bounds = RectEMU(left = Emu(508_000), top = Emu(508_000), right = Emu(711_200), bottom = Emu(711_200)),
            zOrder = 1,
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(Emu(508_000), Emu(508_000)),
                    PointEMU(Emu(711_200), Emu(711_200))
                )
            ),
            style = ShapeStyle.DEFAULT
        )
        val image = testImage(
            id = ElementId("image-ctg-mod-1"),
            bounds = RectEMU(left = Emu(812_800), top = Emu(812_800), right = Emu(1_016_000), bottom = Emu(1_016_000)),
            zOrder = 2,
            media = testMedia(imageReferenceKey, imageBytes),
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

    /** [width]×[height] [color] 단색 실 PNG 바이트 (Robolectric native graphics 모드 — 실 Skia 인코딩). */
    private fun realPngBytes(width: Int, height: Int, color: Int = Color.BLUE): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /**
     * CTG-MOD-1: 텍스트·손글씨·도형·이미지 4 modality — 각 서브렌더러의 실제 draw 호출이
     * 발생함을 단언하는 dispatch 층위 가드다. 텍스트 좌표는 contentArea 리터럴 안, 손글씨·
     * 도형·이미지(여백 존 fixture) 좌표는 **자기 fixture 기하 봉투**(각각 16..32 / 40..56 /
     * 64..80px) 에 귀속되면서 page bounds 리터럴 안이고 contentArea 밖임을 확인한다 — clip 이
     * 실제로 적용되는지(extent·순서)는 관측하지 않으며, 그 강제는
     * `CTG_DPI_1_backgroundAndClipRect_match72dpiPageLocalLiterals`(clipRect 순서·extent)와
     * `CTG_VIS_1_marginElement_visibleInRealPixels`(픽셀)가 담당한다.
     */
    @Test
    fun CTG_MOD_1_fourModalities_dispatchWithinExpectedClips() {
        val referenceKey = "media/img-ctg-mod-1.png"
        val document = fourModalityDocument(referenceKey, realPngBytes(width = 40, height = 40))
        val stack = stackAssembler.assembleIsolated(document)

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

        val generatorUnderTest = CanvasThumbnailGenerator(renderStackAssembler = stackAssembler, dispatcher = Dispatchers.Unconfined)
        generatorUnderTest.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        fun assertWithinClip(rect: RectF, label: String, clip: RectF) {
            // label 을 실패 메시지에 실어 어느 modality 가 clip 을 벗어났는지 구분한다.
            assertWithMessage("%s left", label).that(rect.left).isAtLeast(clip.left)
            assertWithMessage("%s top", label).that(rect.top).isAtLeast(clip.top)
            assertWithMessage("%s right", label).that(rect.right).isAtMost(clip.right)
            assertWithMessage("%s bottom", label).that(rect.bottom).isAtMost(clip.bottom)
        }

        /**
         * 자기 fixture 기하에 귀속시킨다 — 정사각 봉투 [minPx]..[maxPx] (72dpi page-local px)
         * 의 네 변을 [tolerance] 안에서 맞춘다. 이 단언이 있어야 stroke/shape 인덱스 역전이나
         * 좌표 사상 붕괴가 RED 가 된다 (page bounds 포함만으로는 draw 발생 여부 이상을 보지
         * 못한다 — mock Canvas 는 실제로 클리핑하지 않는다).
         */
        fun assertGeometryEnvelope(rect: RectF, label: String, minPx: Float, maxPx: Float, tolerance: Float) {
            assertWithMessage("%s left", label).that(rect.left).isWithin(tolerance).of(minPx)
            assertWithMessage("%s top", label).that(rect.top).isWithin(tolerance).of(minPx)
            assertWithMessage("%s right", label).that(rect.right).isWithin(tolerance).of(maxPx)
            assertWithMessage("%s bottom", label).that(rect.bottom).isWithin(tolerance).of(maxPx)
        }

        /** 여백 존 fixture 전제 봉인 — element 가 contentArea 왼쪽 여백에 있다. */
        fun assertOutsideContentArea(rect: RectF, label: String) {
            assertWithMessage("%s 는 contentArea 밖(여백 존) fixture 여야 한다", label)
                .that(rect.right).isLessThan(contentAreaRect.left)
        }

        // 텍스트 — drawText 최소 1회, 좌표가 contentArea 리터럴 안(배치 불변 계약, AC2 보조).
        assertThat(textCalls).isNotEmpty()
        textCalls.forEach { assertWithinClip(it, "text", contentAreaRect) }

        // 손글씨·도형 — drawPath 2회(zOrder ascending: stroke 먼저, shape 다음). 두 fixture 는
        // 기하가 다르므로(fourModalityDocument 의 여백 존 봉투) 합산 "path" label 로 묶지 않고
        // 각각 자신의 기하 리터럴에 귀속되는 개별 단언으로 분리한다. 손글씨는 outline path 라
        // baseWidth(1f) 만큼 봉투가 번지므로 ±2px 허용, 도형 LINE 은 기하 그대로다.
        assertThat(pathBoundsList).hasSize(2)
        assertGeometryEnvelope(pathBoundsList[0], "stroke", minPx = 16f, maxPx = 32f, tolerance = 2f)
        assertGeometryEnvelope(pathBoundsList[1], "shape", minPx = 40f, maxPx = 56f, tolerance = 0.01f)
        assertWithinClip(pathBoundsList[0], "stroke", pageBoundsClip)
        assertWithinClip(pathBoundsList[1], "shape", pageBoundsClip)
        assertOutsideContentArea(pathBoundsList[0], "stroke")
        assertOutsideContentArea(pathBoundsList[1], "shape")

        // 이미지 — drawBitmap 1회, dst 가 자기 기하(64..80px)이면서 page bounds 안(여백 존).
        assertThat(bitmapDstRects).hasSize(1)
        assertGeometryEnvelope(bitmapDstRects[0], "image", minPx = 64f, maxPx = 80f, tolerance = 0.01f)
        assertWithinClip(bitmapDstRects[0], "image", pageBoundsClip)
        assertOutsideContentArea(bitmapDstRects[0], "image")
    }

    /**
     * CTG-CROP-1: crop 적용 이미지 — committed crop 그리기(crop rect clip → source 배치 행렬 → 부분 비트맵)를 그 그리기가
     * 받은 `clipRect` · `concat` · `drawBitmap` 값으로 독립 리터럴과 대조한다.
     *
     * # 리터럴 출처 (수기 산출 — production 산식 재유도 아님)
     *
     * fixture PNG 는 본 테스트가 직접 만든 200×100 픽셀 고정 치수([realPngBytes]). bounds(= crop rect) EMU 는 12,700 의
     * 배수라 72 dpi 환산 시 정수 px (200, 200)~(300, 350)이다.
     *
     * - **clip** = crop rect px `(200, 200, 300, 350)`.
     * - **행렬**(비트맵 픽셀 → element 로컬 px): crop (0.25, 0.25, 0.75, 0.75) 이므로 crop rect 폭 100 px 가 source 폭의 0.5,
     *   높이 150 px 가 source 높이의 0.5 — source 는 200 × 300 px, 원점 (200 − 0.25·200, 200 − 0.25·300) = (150, 125). 비트맵
     *   픽셀 (50, 25) = 분율 (0.25, 0.25) → (200, 200), (150, 75) = 분율 (0.75, 0.75) → (300, 350).
     * - **src** = crop 분율 × 비트맵 치수 `Rect(50, 25, 150, 75)`, **dst** = 행렬이 crop rect 로 보내므로 비트맵 픽셀 좌표 그대로
     *   `RectF(50, 25, 150, 75)`.
     *
     * # DPI 이빨
     *
     * 썸네일은 72 dpi 매체다. 160 dpi 로 그렸다면 clip 이 (444.4, 444.4, 666.7, 777.8) 이고 행렬도 같은 배율로 커져 clip ·
     * 행렬 리터럴이 어긋난다. src · dst 는 비트맵 픽셀 좌표라 DPI 와 무관하다.
     */
    @Test
    fun CTG_CROP_1_croppedImage_clipMatrixSrcAndDstMatchLiterals() {
        val referenceKey = "media/img-ctg-crop-1.png"

        val imageElement = testImage(
            id = ElementId("image-ctg-crop-1"),
            // 12,700 의 배수 EMU — 72dpi 환산 시 정수 px (200,200)~(300,350).
            bounds = RectEMU(left = Emu(2_540_000), top = Emu(2_540_000), right = Emu(3_810_000), bottom = Emu(4_445_000)),
            zOrder = 0,
            media = testMedia(referenceKey, realPngBytes(width = 200, height = 100)),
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
        val stack = stackAssembler.assembleIsolated(document)

        // drawBitmap 직전에 마지막으로 건 clip · 행렬을 그 그리기에 묶어 기록한다(페이지 · fit 의 다른 clip 과 섞이지 않게).
        // mock Canvas 의 `any<Matrix>()` 매처는 네이티브 포인터 없는 Matrix 를 만들어 이 클래스의 NATIVE 그래픽 모드에서 JVM
        // 을 죽이므로, 실제 Canvas 를 상속해 호출을 기록한다.
        val clips = mutableListOf<RectF?>()
        val matrices = mutableListOf<Matrix?>()
        val srcRects = mutableListOf<Rect?>()
        val dstRects = mutableListOf<RectF>()
        val canvas = object : Canvas(Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)) {
            var lastClip: RectF? = null
            var lastMatrix: Matrix? = null

            override fun clipRect(rect: RectF): Boolean {
                lastClip = RectF(rect)
                return super.clipRect(rect)
            }

            override fun concat(matrix: Matrix?) {
                lastMatrix = matrix?.let { Matrix(it) }
                super.concat(matrix)
            }

            override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
                clips += lastClip
                matrices += lastMatrix
                srcRects += src?.let { Rect(it) }
                dstRects += RectF(dst)
                super.drawBitmap(bitmap, src, dst, paint)
            }
        }

        val generatorUnderTest = CanvasThumbnailGenerator(renderStackAssembler = stackAssembler, dispatcher = Dispatchers.Unconfined)
        generatorUnderTest.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        assertThat(clips).hasSize(1)
        val clip = clips[0]!!
        assertThat(clip.left).isWithin(0.01f).of(200f)
        assertThat(clip.top).isWithin(0.01f).of(200f)
        assertThat(clip.right).isWithin(0.01f).of(300f)
        assertThat(clip.bottom).isWithin(0.01f).of(350f)

        val mapped = floatArrayOf(50f, 25f, 150f, 75f)
        matrices[0]!!.mapPoints(mapped)
        assertThat(mapped[0]).isWithin(0.01f).of(200f)
        assertThat(mapped[1]).isWithin(0.01f).of(200f)
        assertThat(mapped[2]).isWithin(0.01f).of(300f)
        assertThat(mapped[3]).isWithin(0.01f).of(350f)

        val src = srcRects[0]
        assertThat(src).isNotNull()
        assertThat(src!!.left).isEqualTo(50)
        assertThat(src.top).isEqualTo(25)
        assertThat(src.right).isEqualTo(150)
        assertThat(src.bottom).isEqualTo(75)

        val dst = dstRects[0]
        assertThat(dst.left).isWithin(0.01f).of(50f)
        assertThat(dst.top).isWithin(0.01f).of(25f)
        assertThat(dst.right).isWithin(0.01f).of(150f)
        assertThat(dst.bottom).isWithin(0.01f).of(75f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CTG-FIT-1~3 / CTG-EQ — 계열 β (표면 정합, fit 민감, recording-canvas)
    // ─────────────────────────────────────────────────────────────────────────

    /** overlay/paragraph 없이 [pageSettings] 만 다른 최소 문서 — fit 계산 관측 전용. */
    private fun minimalDocument(pageSettings: PageSettings): Document {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = emptyList())
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /** overlay/paragraph 없이 [pageSettingsList] 순서대로 여러 page 를 갖는 최소 문서 — 이종 폭 leg 전용. */
    private fun minimalMultiPageDocument(vararg pageSettingsList: PageSettings): Document {
        val pages = pageSettingsList.map { settings ->
            PermanentPage(
                id = PageId.generate(),
                pageSettings = settings,
                overlays = emptyList(),
                flow = TextFlow(paragraphs = emptyList())
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    /**
     * [renderToCanvas] 가 기록한 `scale`/`translate` 호출.
     *
     * [scaleX]/[scaleY]/[dx]/[dy] 는 **첫** 호출 인자이며 미호출이면 null (pre-fix RED 관측용).
     * [callSequence]/[scaleCalls]/[translateCalls] 는 전량 기록으로, 합성 순서와 호출 횟수를
     * 단언하기 위한 것이다 — mock Canvas 는 변환을 합성하지 않으므로 인자 대조만으로는
     * 순서 역전·중복 적용이 드러나지 않는다.
     */
    private data class RecordedTransform(
        val scaleX: Float?,
        val scaleY: Float?,
        val dx: Float?,
        val dy: Float?,
        val callSequence: List<String>,
        val scaleCalls: List<Pair<Float, Float>>,
        val translateCalls: List<Pair<Float, Float>>
    )

    /**
     * [document]/[stack] 을 [fitGenerator] 로 구동해 기록된 `scale`/`translate` 인자를
     * 반환한다.
     *
     * # 첫 호출만 기록
     *
     * `renderViewport`(파이프라인) 은 page advance 목적으로 자신의 `canvas.translate(origin.x,
     * origin.y)` 를 한 번 더 호출한다(썸네일은 원점이 `PointPx.ORIGIN` 이라 항등).
     * 표면-정합 변환은 그 이전, 즉 **첫 `translate`/`scale` 호출**이므로 이후 호출은 무시한다.
     */
    private fun recordTransform(document: Document, stack: RenderStack): RecordedTransform {
        val callSequence = mutableListOf<String>()
        val scaleCalls = mutableListOf<Pair<Float, Float>>()
        val translateCalls = mutableListOf<Pair<Float, Float>>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.scale(any<Float>(), any<Float>()) } answers {
            callSequence += "scale"
            scaleCalls += firstArg<Float>() to secondArg<Float>()
        }
        every { canvas.translate(any<Float>(), any<Float>()) } answers {
            callSequence += "translate"
            translateCalls += firstArg<Float>() to secondArg<Float>()
        }
        fitGenerator.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)
        return RecordedTransform(
            scaleX = scaleCalls.firstOrNull()?.first,
            scaleY = scaleCalls.firstOrNull()?.second,
            dx = translateCalls.firstOrNull()?.first,
            dy = translateCalls.firstOrNull()?.second,
            callSequence = callSequence,
            scaleCalls = scaleCalls,
            translateCalls = translateCalls
        )
    }

    /**
     * CTG-ORDER-1 (계열 β 보강): 표면-정합 변환은 `translate` → `scale` **순서**로 정확히
     * 1세트만 적용된다.
     *
     * mock Canvas 는 변환을 합성하지 않고 인자만 기록하므로, 구현이 `scale` 을 먼저 호출해도
     * CTG-FIT-1~3 이 기록하는 인자값은 동일해 전부 GREEN 을 유지한다 — 실제 사상은 offset 이
     * scale 배 되어 어긋나는데도 그렇다. 그 false-green 창을 순서·횟수로 봉인한다.
     */
    @Test
    fun CTG_ORDER_1_surfaceTransformIsTranslateThenScaleExactlyOnce() {
        val document = Document.createEmpty()
        val stack = stackAssembler.assembleIsolated(document)

        val recorded = recordTransform(document, stack)

        assertThat(recorded.callSequence.take(2)).containsExactly("translate", "scale").inOrder()

        // 파이프라인 자신은 scale 을 호출하지 않으므로 정확히 1회 — 중복 적용을 잡는다.
        assertThat(recorded.scaleCalls).hasSize(1)

        // 첫 translate 외의 나머지는 파이프라인의 page-advance 항등 translate 뿐이다.
        recorded.translateCalls.drop(1).forEach { (tx, ty) ->
            assertThat(tx).isWithin(0.01f).of(0f)
            assertThat(ty).isWithin(0.01f).of(0f)
        }
    }

    /**
     * 문서가 이종 폭 page 를 담아도 썸네일 표면은 그 최대 폭에 무관하다. 첫 page(A4
     * 세로, 실효 치수 7,560,000×10,692,000)가 둘째 page(A4 가로, 10,692,000×7,560,000)보다
     * 좁은 [A4 세로, A4 가로] 2쪽 fixture 에서, 파이프라인 자신의 page-advance translate
     * ([recordTransform.translateCalls] 의 두 번째 항목 — 표면-정합 translate 다음)가 정확히
     * `(0f, 0f)` 이어야 한다. 썸네일 생성기가 첫 page 를
     * [com.starpiece.typen.viewport.PointPx.ORIGIN] 원점으로 `renderViewport` 에 넘기고,
     * [com.starpiece.typen.core.rendering.RenderingPipelineImpl.renderViewport] 는 넘겨받은
     * 원점만 소비하기 때문이다 — `renderViewport` 가 문서에서 원점을 스스로 산출하는 회귀(다른 page
     * 의 폭이 썸네일 표면 위치에 새어 들어오는 회귀)가 있었다면 x 가 274.01575 가 된다.
     */
    @Test
    fun heterogeneousWidthDocument_firstPageOriginStaysZero() {
        val document = minimalMultiPageDocument(
            PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM), // A4 세로(첫 page)
            PageSettings(
                pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)), // A4 가로
                margins = PageMargins.DEFAULT_40MM
            )
        )
        val stack = stackAssembler.assembleIsolated(document)

        val recorded = recordTransform(document, stack)

        val pipelinePageAdvance = recorded.translateCalls.getOrNull(1)
        assertThat(pipelinePageAdvance).isNotNull()
        assertThat(pipelinePageAdvance!!.first).isEqualTo(0f)
        assertThat(pipelinePageAdvance.second).isEqualTo(0f)
    }

    /**
     * CTG-FIT-1: A4 세로 → `scale(0.665170f, 0.665170f)` + `translate(2.0202f, 0f)`
     * (부록 A — 세로 binding, 400×560 표면 기준).
     *
     * # pre-fix RED
     *
     * fit 적용 이전 `renderToCanvas` 는 `canvas.scale`/`canvas.translate` 를 전혀 호출하지
     * 않는다 — 호출 자체의 부재로 결정적 RED 가 성립한다(계열 β 는 계열 α 와 달리 DPI 값과
     * 무관하게 RED). 계열 α 의 page-local 좌표 스냅샷([CTG_DPI_1_backgroundAndClipRect_match72dpiPageLocalLiterals]
     * 등)은 fit 도입 후에도 여전히 page-local px 를 관측하므로 GREEN 을 유지한다 — 회귀 가드로
     * 계속 동작한다.
     */
    @Test
    fun CTG_FIT_1_a4Portrait_scaleAndTranslateMatchLiterals() {
        val document = Document.createEmpty() // A4 Portrait + 40mm margin
        val stack = stackAssembler.assembleIsolated(document)

        val recorded = recordTransform(document, stack)

        assertThat(recorded.scaleX).isNotNull()
        assertThat(recorded.scaleY).isNotNull()
        assertThat(recorded.scaleX!!).isWithin(1e-5f).of(0.665170f)
        assertThat(recorded.scaleY!!).isWithin(1e-5f).of(0.665170f)
        assertThat(recorded.dx).isNotNull()
        assertThat(recorded.dy).isNotNull()
        assertThat(recorded.dx!!).isWithin(0.01f).of(2.0202f)
        assertThat(recorded.dy!!).isWithin(0.01f).of(0f)
    }

    /**
     * CTG-FIT-2: A5 → `scale(0.940741f, 0.940741f)` + `translate(2.6667f, 0f)` (부록 A —
     * 상한 1.0 인접 케이스, 무-clamp 확인 — clamp 가 있었다면 결과가 다르지 않겠지만 clamp
     * 상수 자체가 인자로 노출되지 않는다는 사실을 A4/A5 두 케이스로 교차 확인한다).
     *
     * # pre-fix RED
     *
     * CTG-FIT-1 과 동일 — `scale`/`translate` 호출 자체 부재.
     */
    @Test
    fun CTG_FIT_2_a5Portrait_scaleAndTranslateMatchLiterals() {
        val document = minimalDocument(
            PageSettings(pageSize = PageSize.A5, margins = PageMargins.DEFAULT_40MM)
        )
        val stack = stackAssembler.assembleIsolated(document)

        val recorded = recordTransform(document, stack)

        assertThat(recorded.scaleX).isNotNull()
        assertThat(recorded.scaleY).isNotNull()
        assertThat(recorded.scaleX!!).isWithin(1e-5f).of(0.940741f)
        assertThat(recorded.scaleY!!).isWithin(1e-5f).of(0.940741f)
        assertThat(recorded.dx).isNotNull()
        assertThat(recorded.dy).isNotNull()
        assertThat(recorded.dx!!).isWithin(0.01f).of(2.6667f)
        assertThat(recorded.dy!!).isWithin(0.01f).of(0f)
    }

    /**
     * CTG-FIT-3: wide A4(실효 치수 10,692,000×7,560,000) → extent(841.8898×595.2756px) 기준
     * `scale(0.475122f, 0.475122f)` + `translate(0f, 138.5859f)` + 배경 `drawRect` 기록 [1]
     * == `(0,0,841.8898,595.2756)`.
     *
     * 실효 치수 모델에서는 배경·텍스트 clip·element clip([PageSize.toRectEMU]) 이 모두 같은
     * `pageSize` 원값을 소비하므로, 세 extent 가 전부 `(0,0,841.8898,595.2756)` 로 정합한다
     * (D17=A — 텍스트 clip 도 page bounds, contentArea 는 더 이상 clip extent 가 아니다).
     * **공유 필드 오염 금지** — 클래스 필드 [contentAreaRect]/[pageBoundsClip] 은 세로 기준
     * 리터럴이고 CTG-DPI-1·CTG-MOD-1 이 함께 쓰므로 수정하지 않는다. wide 기대값은 이 함수
     * 안의 지역 리터럴로 새로 기입한다.
     *
     * # pre-fix RED
     *
     * `scale`/`translate` 호출 자체 부재(β 항)에 더해, Stage 35 이전에는 첫 clip 이
     * contentArea(wide 실효 치수 기준 40mm 여백을 뺀 값) 였고, 그 상태에서 이 단언(page
     * bounds 리터럴)은 RED 였다.
     */
    @Test
    fun CTG_FIT_3_wideA4_effectiveExtentScaleAndTranslateMatchLiterals() {
        val document = minimalDocument(
            PageSettings(pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)), margins = PageMargins.DEFAULT_40MM)
        )
        val stack = stackAssembler.assembleIsolated(document)

        val backgroundRects = mutableListOf<RectF>()
        val clipRects = mutableListOf<RectF>()
        var scaleX: Float? = null
        var scaleY: Float? = null
        var dx: Float? = null
        var dy: Float? = null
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
        // 첫 호출만 기록 — 파이프라인 자신의 page advance translate(0f, 0f) 는 무시(recordTransform KDoc 참조).
        every { canvas.scale(any<Float>(), any<Float>()) } answers {
            if (scaleX == null) {
                scaleX = firstArg()
                scaleY = secondArg()
            }
        }
        every { canvas.translate(any<Float>(), any<Float>()) } answers {
            if (dx == null) {
                dx = firstArg()
                dy = secondArg()
            }
        }

        fitGenerator.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        assertThat(scaleX).isNotNull()
        assertThat(scaleY).isNotNull()
        assertThat(scaleX!!).isWithin(1e-5f).of(0.475122f)
        assertThat(scaleY!!).isWithin(1e-5f).of(0.475122f)
        assertThat(dx).isNotNull()
        assertThat(dy).isNotNull()
        assertThat(dx!!).isWithin(0.01f).of(0f)
        assertThat(dy!!).isWithin(0.01f).of(138.5859f)

        assertThat(backgroundRects).hasSize(1)
        val whitePaper = backgroundRects[0]
        assertThat(whitePaper.left).isWithin(0.01f).of(0f)
        assertThat(whitePaper.top).isWithin(0.01f).of(0f)
        assertThat(whitePaper.right).isWithin(0.01f).of(841.8898f)
        assertThat(whitePaper.bottom).isWithin(0.01f).of(595.2756f)

        // 2블록 clip — [0] 텍스트 / [1] element, 둘 다 page bounds(wide 실효 치수, 배경과
        // 같은 값 — 실효 치수 모델에서는 세 extent 가 전부 정합한다). 공유 필드
        // ([contentAreaRect]/[pageBoundsClip])는 세로 기준이라 재사용하지 않고 지역 리터럴을 쓴다.
        val widePageBoundsClip = RectF(0f, 0f, 841.8898f, 595.2756f)
        assertThat(clipRects).hasSize(2)
        val textClip = clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(widePageBoundsClip.left)
        assertThat(textClip.top).isWithin(0.01f).of(widePageBoundsClip.top)
        assertThat(textClip.right).isWithin(0.01f).of(widePageBoundsClip.right)
        assertThat(textClip.bottom).isWithin(0.01f).of(widePageBoundsClip.bottom)
        val elementClip = clipRects[1]
        assertThat(elementClip.left).isWithin(0.01f).of(widePageBoundsClip.left)
        assertThat(elementClip.top).isWithin(0.01f).of(widePageBoundsClip.top)
        assertThat(elementClip.right).isWithin(0.01f).of(widePageBoundsClip.right)
        assertThat(elementClip.bottom).isWithin(0.01f).of(widePageBoundsClip.bottom)

        // 배경(whitePaper)과 element clip 이 같은 실효 치수임을 같은 테스트 안에서 교차 단언.
        assertThat(elementClip.right).isWithin(0.01f).of(whitePaper.right)
        assertThat(elementClip.bottom).isWithin(0.01f).of(whitePaper.bottom)
    }

    /**
     * CTG-FIT-4: 정사각 페이지(7,200,000×7,200,000 EMU) → `scale(0.705556f, 0.705556f)` +
     * `translate(0f, 80.0f)` + 배경 `(0,0,566.9291,566.9291)`. T13(CTG-FIT-3)과 같은 지역
     * 리터럴 규율 — 공유 필드([contentAreaRect]/[pageBoundsClip])는 수정하지 않는다.
     */
    @Test
    fun CTG_FIT_4_squarePage_scaleAndTranslateMatchLiterals() {
        val document = minimalDocument(
            PageSettings(pageSize = PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(7_200_000L)), margins = PageMargins.DEFAULT_40MM)
        )
        val stack = stackAssembler.assembleIsolated(document)

        val backgroundRects = mutableListOf<RectF>()
        var scaleX: Float? = null
        var scaleY: Float? = null
        var dx: Float? = null
        var dy: Float? = null
        val canvas = mockk<Canvas>(relaxed = true)
        every {
            canvas.drawRect(any<Float>(), any<Float>(), any<Float>(), any<Float>(), any<Paint>())
        } answers {
            backgroundRects += RectF(firstArg<Float>(), secondArg<Float>(), thirdArg<Float>(), arg<Float>(3))
        }
        every { canvas.scale(any<Float>(), any<Float>()) } answers {
            if (scaleX == null) {
                scaleX = firstArg()
                scaleY = secondArg()
            }
        }
        every { canvas.translate(any<Float>(), any<Float>()) } answers {
            if (dx == null) {
                dx = firstArg()
                dy = secondArg()
            }
        }

        fitGenerator.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        assertThat(scaleX).isNotNull()
        assertThat(scaleY).isNotNull()
        assertThat(scaleX!!).isWithin(1e-5f).of(0.705556f)
        assertThat(scaleY!!).isWithin(1e-5f).of(0.705556f)
        assertThat(dx).isNotNull()
        assertThat(dy).isNotNull()
        assertThat(dx!!).isWithin(0.01f).of(0f)
        assertThat(dy!!).isWithin(0.01f).of(80.0f)

        assertThat(backgroundRects).hasSize(1)
        val whitePaper = backgroundRects[0]
        assertThat(whitePaper.left).isWithin(0.01f).of(0f)
        assertThat(whitePaper.top).isWithin(0.01f).of(0f)
        assertThat(whitePaper.right).isWithin(0.01f).of(566.9291f)
        assertThat(whitePaper.bottom).isWithin(0.01f).of(566.9291f)
    }

    /**
     * CTG-EQ: P1 등식 가드 — **기록된 `scale` 인자**(production 산출) × 독립 리터럴 페이지
     * 높이 `841.8898f` == 비트맵 높이 독립 리터럴 `560.0f` (±0.01). 리터럴×리터럴 항등식이
     * 아니라 좌변이 실제로 recording-canvas 가 관측한 production 값이라는 점이 핵심이다.
     * 썸네일 래스터 dpi 72 자체는 CTG-DPI-1 의 72dpi page-local 리터럴이 봉인한다 — 본 가드는 세로 binding
     * 등식만 확인한다.
     *
     * # pre-fix RED
     *
     * `scale` 이 기록되지 않아(null) 등식 비교 자체가 성립하지 않는다.
     */
    @Test
    fun CTG_EQ_recordedScale_timesLiteralPageHeight_matchesBitmapHeightLiteral() {
        val document = Document.createEmpty() // A4 Portrait — 세로 binding 케이스
        val stack = stackAssembler.assembleIsolated(document)

        val recorded = recordTransform(document, stack)

        assertThat(recorded.scaleY).isNotNull()
        val bitmapHeightPx = recorded.scaleY!! * 841.8898f
        assertThat(bitmapHeightPx).isWithin(0.01f).of(560.0f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CTG-VIS-1 — real Bitmap 픽셀 oracle (AC1 픽셀 가시성)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * CTG-VIS-1: 여백 존을 관통하는 element 가 real Bitmap 픽셀 상 실제로 보인다
     * (AC1 픽셀 가시성 — P9/P14, real `Canvas(bitmap)` 주입).
     *
     * fixture: contentArea 밖(여백) `(300_000, 300_000)`~`(1_200_000, 1_200_000)` EMU 를
     * 덮는 채워진 RECTANGLE(SOLID fill, [Color.RED]).
     *
     * # 표본 좌표 산출 (독립 리터럴 — production 산식 미호출)
     *
     * 채움 사각형 중심 `750_000 EMU` 의 72dpi page-local px 는 `750000 × 72 / 914400 =
     * 59.0551px` 로, 본 테스트가 직접 기입한 리터럴이다(EMU→px 변환 함수를 호출하면 생산
     * 경로와 같은 산식을 재유도하는 replica 가 된다). 여기에 CTG-FIT-1 이 봉인한 400×560
     * 표면 리터럴(`scale = 0.665170f`, `translate = (2.0202f, 0f)`) 을 적용해 표면 px 를 얻는다.
     *
     * # 두 표본의 역할
     *
     * - **element 표본**: 채움 사각형 중심 → [Color.RED] 순색. "흰색이 아님" 이 아니라 채움
     *   색과의 동등성을 요구해, 다른 비-흰색 산출에 걸리는 통과를 배제한다.
     * - **대조 표본**: 같은 페이지의 빈 contentArea 지점(page-local `(150, 300)px`) → 흰 용지.
     *   전면 도색류 회귀(clip 소멸로 페이지 전체가 채워지는 구현)를 배제한다.
     *
     * # pre-fix RED
     *
     * 216 Stage 1(page-bounds 블록 도입) 이전에는 contentArea 단독 clip 이 여백 사각형을
     * 실제로 잘라 표본 픽셀이 흰 용지 색으로 남았고, 그 상태에서 이 단언은 RED 였다. 블록
     * 도입 후 채움 색이 관측된다(GREEN).
     */
    @Test
    fun CTG_VIS_1_marginElement_visibleInRealPixels() {
        val marginRect = ShapeElement(
            id = ElementId("shape-ctg-vis-1"),
            bounds = RectEMU(left = Emu(300_000), top = Emu(300_000), right = Emu(1_200_000), bottom = Emu(1_200_000)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(300_000), Emu(300_000)), PointEMU(Emu(1_200_000), Emu(1_200_000)))
            ),
            style = ShapeStyle.DEFAULT.withFillColor(Color.RED)
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(marginRect),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val stack = stackAssembler.assembleIsolated(document)

        val bitmap = Bitmap.createBitmap(400, 560, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // 채워진 사각형의 중심(EMU 750_000) 의 72dpi page-local px 독립 리터럴
        // (750000 × 72 / 914400 = 59.0551) → CTG-FIT-1 표면 리터럴로 표면 px 환산.
        val fillCenterPageLocalPx = 59.0551f
        val sampleSurfaceX = (fillCenterPageLocalPx * 0.665170f + 2.0202f).toInt()
        val sampleSurfaceY = (fillCenterPageLocalPx * 0.665170f).toInt()
        // 대조 표본 — 여백 사각형 밖(빈 contentArea) page-local (150, 300)px.
        val blankSurfaceX = (150f * 0.665170f + 2.0202f).toInt()
        val blankSurfaceY = (300f * 0.665170f).toInt()

        fitGenerator.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        val samplePixel = bitmap.getPixel(sampleSurfaceX, sampleSurfaceY)
        val blankPixel = bitmap.getPixel(blankSurfaceX, blankSurfaceY)
        bitmap.recycle()

        assertWithMessage("여백 element 채움 표본").that(samplePixel).isEqualTo(Color.RED)
        assertWithMessage("빈 contentArea 대조 표본").that(blankPixel).isEqualTo(Color.WHITE)
    }

    /**
     * G5 (저장 뒤 썸네일): 이미지 원본이 문서와 한 쌍인 원본 조회에 있는 문서를 썸네일 스택으로 렌더하면 그 이미지가
     * 실제 픽셀로 그려진다 — 대체 표시가 아니다.
     *
     * 저장 직후의 썸네일 생성은 편집 화면을 떠난 뒤 앱 수명 스코프에서 그 문서 값과 원본 조회로 렌더한다. 이 가드는
     * 썸네일 렌더가 넘겨받은 원본 조회(`bodies`)에서 이미지 원본 바이트를 찾아 그린다는 것을 픽셀로 본다(LOD 는
     * `Undecodable` 이라 원본이 아니면 빨강이 나오지 않는다).
     *
     * fixture: CTG-VIS-1 과 같은 여백 사각형 자리(page-local EMU 300_000~1_200_000)에 40×40 빨강 단색 PNG 이미지.
     * 표본 좌표는 CTG-VIS-1 의 표면 환산 리터럴을 그대로 쓴다.
     */
    @Test
    fun CTG_G5_imageBytesInPairedBodies_renderAsRealPixels() {
        val image = testImage(
            id = ElementId("image-ctg-g5"),
            bounds = RectEMU(left = Emu(300_000), top = Emu(300_000), right = Emu(1_200_000), bottom = Emu(1_200_000)),
            zOrder = 0,
            media = testMedia("media/img-ctg-g5.png", realPngBytes(width = 40, height = 40, color = Color.RED)),
            mimeType = "image/png"
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(image),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val stack = stackAssembler.assembleIsolated(document)

        val bitmap = Bitmap.createBitmap(400, 560, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val imageCenterPageLocalPx = 59.0551f
        val sampleSurfaceX = (imageCenterPageLocalPx * 0.665170f + 2.0202f).toInt()
        val sampleSurfaceY = (imageCenterPageLocalPx * 0.665170f).toInt()
        val blankSurfaceX = (150f * 0.665170f + 2.0202f).toInt()
        val blankSurfaceY = (300f * 0.665170f).toInt()

        fitGenerator.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        val samplePixel = bitmap.getPixel(sampleSurfaceX, sampleSurfaceY)
        val blankPixel = bitmap.getPixel(blankSurfaceX, blankSurfaceY)
        bitmap.recycle()

        // 대조 표본을 먼저 단언한다 — 이미지 표본이 실패하는 실행에서도 대조 표본의 통과가 함께 기록된다.
        assertWithMessage("이미지 밖 대조 표본").that(blankPixel).isEqualTo(Color.WHITE)
        assertWithMessage("원본 조회의 이미지 바이트가 그려진 표본").that(samplePixel).isEqualTo(Color.RED)
    }

    /**
     * CTG-VIS-2: page 경계를 넘는 element 의 초과분이 real Bitmap 픽셀에서 실제로 잘려
     * 보이지 않는다 (AC1 — page 경계 **상한** 방향의 픽셀 증거, CTG-VIS-1 의 대칭 케이스).
     *
     * fixture: page-local `(-78.74, 472.44)`~`(511.81, 669.29)`px 채움 RECTANGLE — page
     * **좌측** 경계(`x = 0`)를 넘어 page 밖(음수 page-local x)까지 뻗어 있다.
     *
     * # 표본 좌표 산출 (독립 리터럴 — production 산식 미호출)
     *
     * page 원점을 막 벗어난 page-local `x = -3f`(< 0, element 범위 안) 를 CTG-FIT-1 표면 리터럴(`scale = 0.665170f`, `translate = (2.0202f,
     * 0f)`)로 환산하면 표면 `x ≈ 0px` — 400px 폭 안에 남는 극히 좁은 contain-fit **좌측
     * 여백 밴드**(약 2.02px, [CanvasThumbnailGenerator.renderToCanvas] 의
     * `ContainPlacement.of` 산출) 안이다. `y = 550f` 는 element 세로 범위 안에서
     * 임의로 고른 값이다.
     *
     * 표면은 투명으로 시작하고 페이지 영역만 흰 용지가 칠하므로, 잘린 초과분 자리의 여백 밴드 표본은 투명이다.
     *
     * # 검출력 (본 가드는 216 수정 이후 추가된 보강 가드라 pre-fix RED 대상이 아니다)
     *
     * element 블록 clip 하한(`page bounds` 좌측 경계)이 소멸하는 변이 — [DefaultPageRenderer]
     * 의 element 블록 clip 을 page bounds 대신 무제한(예: 캔버스 전체)으로 여는 변이 —
     * 에서 표본 픽셀이 [Color.RED] 로 RED 전환됨을 관측해 검출력을 확인했다(변이 미커밋,
     * 관측 기록은 Implementation Worklog).
     */
    @Test
    fun CTG_VIS_2_elementExceedingPageBounds_clippedInRealPixels() {
        val edgeCrossingRect = ShapeElement(
            id = ElementId("shape-ctg-vis-2"),
            bounds = RectEMU(left = Emu(-1_000_000), top = Emu(6_000_000), right = Emu(6_500_000), bottom = Emu(8_500_000)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(-1_000_000), Emu(6_000_000)), PointEMU(Emu(6_500_000), Emu(8_500_000)))
            ),
            style = ShapeStyle.DEFAULT.withFillColor(Color.RED)
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(edgeCrossingRect),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val stack = stackAssembler.assembleIsolated(document)

        val bitmap = Bitmap.createBitmap(400, 560, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // page 좌측 경계(x=0)를 막 벗어난 page-local 표본 → CTG-FIT-1 표면 리터럴로 환산한
        // 표면 px 는 여전히 400px 폭 안(contain-fit 좌측 여백 밴드)이다.
        val marginBandPageLocalX = -3f
        val marginBandPageLocalY = 550f
        val bandSurfaceX = (marginBandPageLocalX * 0.665170f + 2.0202f).toInt()
        val bandSurfaceY = (marginBandPageLocalY * 0.665170f).toInt()

        fitGenerator.renderToCanvas(canvas, stack.document, stack, bodies = TestBodies.store)

        val bandPixel = bitmap.getPixel(bandSurfaceX, bandSurfaceY)
        bitmap.recycle()

        assertWithMessage("page 경계 밖 contain-fit 여백 밴드 표본").that(bandPixel).isEqualTo(Color.TRANSPARENT)
    }

    /**
     * CTG-SURF-1: 썸네일 표면은 페이지 밖이 투명이고 페이지 영역만 흰 용지다 — 페이지를 표면과 구분하는
     * 테두리가 없으므로, Library 카드의 바탕이 페이지 모양을 드러낸다.
     *
     * 가로 A4(10,692,000 × 7,560,000 EMU = 72 dpi 841.8898 × 595.2756 px)를 400 × 560 표면에 contain-fit 하면
     * CTG-FIT-3 리터럴대로 scale 0.475122 · translate (0, 138.5859) — 페이지는 표면 행 138.59 ~ 421.41 이다.
     * - 위 여백 표본 (200, 20) · 아래 여백 표본 (200, 540): 투명 `0x00000000`
     * - 페이지 안 표본 (200, 280): 흰 용지 `0xFFFFFFFF`
     */
    @Test
    fun CTG_SURF_1_wideA4_marginsTransparentAndPageWhite() {
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(
                PermanentPage(
                    id = PageId.generate(),
                    pageSettings = PageSettings(
                        pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)),
                        margins = PageMargins.DEFAULT_40MM
                    ),
                    overlays = emptyList(),
                    flow = TextFlow(paragraphs = emptyList())
                )
            ),
            metadata = null
        )
        val stack = stackAssembler.assembleIsolated(document)
        val bitmap = Bitmap.createBitmap(400, 560, Bitmap.Config.ARGB_8888)

        fitGenerator.renderToCanvas(Canvas(bitmap), stack.document, stack, bodies = TestBodies.store)

        val top = bitmap.getPixel(200, 20)
        val bottom = bitmap.getPixel(200, 540)
        val page = bitmap.getPixel(200, 280)
        bitmap.recycle()
        assertWithMessage("페이지 안 (200,280)").that(page).isEqualTo(0xFFFFFFFF.toInt())
        assertWithMessage("위 여백 (200,20)").that(top).isEqualTo(0x00000000)
        assertWithMessage("아래 여백 (200,540)").that(bottom).isEqualTo(0x00000000)
    }

    /**
     * CTG-SURF-2: 투명 여백은 WEBP 손실 부호화 뒤에도 투명이다 — 생성 파일을 다시 디코드해 CTG-SURF-1 의 표본을 읽는다.
     *
     * 손실 부호화라 페이지 안 색은 정확히 흰색이 아닐 수 있어 불투명(알파 `0xFF`)과 RGB 각 채널 `0xF0` 이상으로
     * 본다. 여백은 알파 0 이어야 한다 — 알파가 버려지면 카드 바탕이 페이지 모양을 드러내지 못한다.
     */
    @Test
    fun CTG_SURF_2_encodedThumbnail_keepsTransparentMargins() = runTest {
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(
                PermanentPage(
                    id = PageId.generate(),
                    pageSettings = PageSettings(
                        pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)),
                        margins = PageMargins.DEFAULT_40MM
                    ),
                    overlays = emptyList(),
                    flow = TextFlow(paragraphs = emptyList())
                )
            ),
            metadata = null
        )
        val outputFile = File(tempDir, "wide-surface.webp")

        assertThat(fitGenerator.generate(document, TestBodies.store, outputFile)).isTrue()

        val decoded = android.graphics.BitmapFactory.decodeFile(outputFile.absolutePath)
        assertWithMessage("생성 파일이 디코드돼야 한다").that(decoded).isNotNull()
        val top = decoded.getPixel(200, 20)
        val page = decoded.getPixel(200, 280)
        decoded.recycle()
        assertWithMessage("페이지 안 (200,280) 알파").that(Color.alpha(page)).isEqualTo(0xFF)
        assertWithMessage("페이지 안 (200,280) 빨강").that(Color.red(page)).isAtLeast(0xF0)
        assertWithMessage("페이지 안 (200,280) 초록").that(Color.green(page)).isAtLeast(0xF0)
        assertWithMessage("페이지 안 (200,280) 파랑").that(Color.blue(page)).isAtLeast(0xF0)
        assertWithMessage("위 여백 (200,20) 알파").that(Color.alpha(top)).isEqualTo(0)
    }
}
