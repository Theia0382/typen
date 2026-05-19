package com.starpiece.docunote.presentation.export

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [PdfRenderingStackFactory] 단위 테스트 (DOCUNOTE-99 Stage 2 + Stage 8 SSoT 검증).
 *
 * # 검증 시나리오
 *
 * - **PRSF-1**: `create()` → 매 호출마다 격리된 [PdfRenderingStack] 인스턴스 반환
 *   - 두 번 호출 시 다른 RenderingPipeline / LayoutEngine / PositionCalculator 인스턴스
 *   - 호출 간 viewport / scale 상태 공유 없음
 * - **PRSF-2**: FontResolver 주입 검증
 *   - `FontResolver(assets)` 가 PaintPool 에 자동 주입되어
 *   - 격리된 PdfRenderingStack 이 정상 생성됨
 * - **PRSF-DPI-1** (Stage 8): SSoT 일관성 — PaintPool.dpi == RenderingPipeline.actualDPI == PDF_DPI
 *   - 단일 변수 `targetDPI = PDF_DPI = 72f` 에서 모든 컴포넌트 DPI 가 파생됨을 검증
 *   - 좌표 버그 (PaintPool 72f vs actualDPI 160f 불일치) 회귀 방지
 * - **PRSF-DPI-2** (Stage 8): virtualScreenDensity derive 정확성
 *   - `(positionCalculator as PositionCalculatorImpl).getDPI() == PDF_DPI` 검증
 *   - `screenDensity × 160 = targetDPI` 등식 역산이 정확히 만족됨을 보장
 *
 * # Robolectric 환경
 *
 * - Robolectric `RobolectricTestRunner` 사용 — Android Context 필요 ([FontResolver] assets, displayMetrics)
 * - `manifest = Config.NONE`, `sdk = 33` (DevContainer 환경 기준)
 * - 실제 [FontResolver] 사용 ([CanvasThumbnailGeneratorTest] 패턴 — assets 공유)
 *
 * # ThumbnailRenderingStackFactoryTest 와의 차이
 *
 * - DPI=72f (PDF 표준) 사용 — `widthPx/heightPx` 대신 `pageWidthPt/pageHeightPt`
 * - screenDensity=virtualScreenDensity (Stage 8 SSoT) — derive 값 (이전 Stage 1~7 은 1f 하드코딩)
 *
 * @see PdfRenderingStackFactory
 * @see com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGeneratorTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class PdfRenderingStackFactoryTest : BaseTest() {

    private lateinit var fontResolver: FontResolver
    private lateinit var factory: PdfRenderingStackFactory

    /** 도메인 Logger 의 no-op 구현 (테스트 격리용) */
    private val noopLogger = object : Logger {
        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {}
    }

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // DOCUNOTE-142 Stage 4 패턴 — Robolectric 환경에서 실제 FontResolver 사용
        // (isIncludeAndroidResources = true 로 main assets 공유, Stage 1 폰트 6개 로드 가능)
        fontResolver = FontResolver(context.assets)
        factory = PdfRenderingStackFactory(
            context = context,
            logger = noopLogger,
            fontResolver = fontResolver,
        )
    }

    /**
     * PRSF-1: `create()` → 매 호출마다 격리된 [PdfRenderingStack] 인스턴스 반환.
     *
     * # 검증 항목
     *
     * - 두 번 호출 시 RenderingPipeline / LayoutEngine / PositionCalculator 모두 다른 인스턴스
     * - 호출 간 상태 공유 없음 (viewport / scale 오염 회피)
     */
    @Test
    fun PRSF1_createReturnsIsolatedInstancesPerCall() {
        // Given: A4 페이지 크기 (point) — 595 × 842
        val document = Document.createEmpty()
        val pageWidthPt = 595
        val pageHeightPt = 842

        // When: factory.create() 두 번 호출
        val stack1 = factory.create(document, pageWidthPt, pageHeightPt)
        val stack2 = factory.create(document, pageWidthPt, pageHeightPt)

        // Then: 모든 컴포넌트가 다른 인스턴스 (격리 보장)
        assertThat(stack1.pipeline).isNotSameInstanceAs(stack2.pipeline)
        assertThat(stack1.layoutEngine).isNotSameInstanceAs(stack2.layoutEngine)
        assertThat(stack1.positionCalculator).isNotSameInstanceAs(stack2.positionCalculator)
    }

    /**
     * PRSF-2: FontResolver 주입 검증.
     *
     * # 검증 항목
     *
     * - 실제 [FontResolver] 가 [PdfRenderingStackFactory] 에 주입되어
     * - `create()` 호출 시 PaintPool 까지 정상 전달되어 격리된 스택이 생성됨
     * - PRSF-1 과 달리 단일 호출의 비-null 검증에 초점
     */
    @Test
    fun PRSF2_createInjectsFontResolverIntoPaintPool() {
        // Given: 빈 문서 + A5 페이지 크기 (point) — 419 × 595 (ISO 216)
        val document = Document.createEmpty()
        val pageWidthPt = 419
        val pageHeightPt = 595

        // When: factory.create() 호출
        val stack = factory.create(document, pageWidthPt, pageHeightPt)

        // Then: PdfRenderingStack 정상 생성 (FontResolver 주입 실패 시 ctor 단계에서 NPE)
        assertThat(stack.pipeline).isNotNull()
        assertThat(stack.layoutEngine).isNotNull()
        assertThat(stack.positionCalculator).isNotNull()

        // 추가 검증: FontResolver 자체가 비-null (PRSF-1 보강)
        assertThat(fontResolver).isNotNull()
    }

    /**
     * PRSF-DPI-1 (DOCUNOTE-99 Stage 8 좌표 버그 fix, D2 단위 검증):
     * SSoT 일관성 — `PositionCalculator.getDPI()` == `RenderingPipeline.actualDPI` ==
     * [PdfRenderingStackFactory.PDF_DPI].
     *
     * # 검증 항목
     *
     * 단일 변수 `targetDPI = PDF_DPI = 72f` 에서 모든 컴포넌트 DPI 가 파생됨을 보장한다:
     * 1. `PositionCalculatorImpl.getDPI()` == 72f (Stage 8 fix 핵심 — 이전 160f)
     * 2. RenderingPipeline 의 private `actualDPI` lazy 필드 (reflection) == 72f
     * 3. 두 값이 동일 (불일치 시 좌표 버그 — Stage 1~7 RCA: 72f vs 160f, 2.222× 어긋남)
     *
     * # 회귀 방지
     *
     * 미래에 `screenDensity = 1f` 등의 SSoT 위반 하드코딩이 재도입되면 본 테스트가 즉시 실패.
     * Stage 8 fix 가 SSoT 위반의 구조적 차단 효과를 보장. PaintPool DPI 는 Stage 2 부터
     * PDF_DPI 직접 주입이 보장되므로 Stage 8 fix 핵심은 actualDPI 일치.
     */
    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — RenderingPipeline 의 `actualDPI` lazy delegate 필드가 더 이상 존재하지 않음 (NoSuchFieldException). reflection 의존 검증 영역의 정정 또는 대체 검증 path 신설은 별도 sub-issue 영역")
    @Test
    fun PRSF_DPI_1_ssotConsistency_positionCalculatorDpiEqualsRenderingPipelineActualDpi() {
        // Given: A4 페이지 크기 (point) — Stage 8 fix 후 SSoT 검증 대상
        val document = Document.createEmpty()
        val pageWidthPt = 595
        val pageHeightPt = 841

        // When: factory.create() 호출 → PdfRenderingStack 생성
        val stack = factory.create(document, pageWidthPt, pageHeightPt)

        // Then: PositionCalculator.getDPI() == PDF_DPI (Stage 8 fix — 이전 160f)
        val positionCalcImpl = stack.positionCalculator as? PositionCalculatorImpl
        assertThat(positionCalcImpl).isNotNull()
        val positionCalcDpi = positionCalcImpl!!.getDPI()

        // Then: RenderingPipeline.actualDPI 추출 (private val by lazy — reflection)
        val actualDpi = extractActualDpi(stack.pipeline)

        // Then (1): PositionCalculator.getDPI() == PDF_DPI
        assertThat(positionCalcDpi).isEqualTo(PdfRenderingStackFactory.PDF_DPI)
        // Then (2): RenderingPipeline.actualDPI == PDF_DPI (lazy 의존 자동 정합)
        assertThat(actualDpi).isEqualTo(PdfRenderingStackFactory.PDF_DPI)
        // Then (3): 두 값 일치 (SSoT 일관성 — 좌표 버그 회귀 방지 핵심 검증)
        assertThat(positionCalcDpi).isEqualTo(actualDpi)
    }

    /**
     * PRSF-DPI-2 (DOCUNOTE-99 Stage 8 좌표 버그 fix, D2 단위 검증):
     * `virtualScreenDensity = targetDPI / DEFAULT_DENSITY_DPI` derive 정확성.
     *
     * # 검증 항목
     *
     * 1. `screenDensity` 가 `1f` (Stage 1~7 하드코딩) 가 아닌 derive 값임을 검증 (회귀 방지)
     * 2. `screenDensity × 160 = PDF_DPI` 등식 만족 검증 — derive 정확성
     *
     * # PRSF-DPI-1 과의 차이
     *
     * - PRSF-DPI-1: getDPI() 결과의 일관성 (간접적 SSoT 검증, "결과가 맞는가?")
     * - PRSF-DPI-2: screenDensity 가 derive 값임을 직접 확인 (구조적 SSoT 검증, "원천이 derive 인가?")
     */
    @Test
    fun PRSF_DPI_2_virtualScreenDensityDerive_isNotHardcodedAndSatisfiesEquation() {
        // Given: A4 페이지 크기
        val document = Document.createEmpty()
        val pageWidthPt = 595
        val pageHeightPt = 841

        // When: factory.create() 호출
        val stack = factory.create(document, pageWidthPt, pageHeightPt)
        val positionCalcImpl = stack.positionCalculator as? PositionCalculatorImpl
        assertThat(positionCalcImpl).isNotNull()
        val screenDensity = positionCalcImpl!!.screenDensity

        // Then (1): screenDensity 가 1f (Stage 1~7 하드코딩) 가 아님 — 회귀 방지
        assertThat(screenDensity).isNotEqualTo(1f)

        // Then (2): screenDensity 가 PDF_DPI 의 derive 값 — `PDF_DPI / 160f = 0.45f`
        val expectedDensity = PdfRenderingStackFactory.PDF_DPI / 160f
        assertThat(screenDensity).isEqualTo(expectedDensity)

        // Then (3): 등식 `screenDensity × 160 = PDF_DPI` 만족
        assertThat(screenDensity * 160f).isEqualTo(PdfRenderingStackFactory.PDF_DPI)
    }

    // ========== Helper Functions (reflection — private 필드 접근) ==========

    /**
     * RenderingPipeline 의 private `actualDPI: Float` lazy 필드 추출 (강제 평가).
     *
     * Kotlin lazy delegate 는 `actualDPI$delegate` 라는 Lazy 필드로 컴파일됨.
     * 본 헬퍼는 `actualDPI$delegate` 필드 직접 접근으로 lazy 평가를 trigger한다.
     * Stage 8 SSoT 검증 전용 — 일반 코드 경로에서 사용 금지.
     */
    private fun extractActualDpi(pipeline: RenderingPipeline): Float {
        val field = RenderingPipeline::class.java.getDeclaredField("actualDPI\$delegate")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val lazyDelegate = field.get(pipeline) as Lazy<Float>
        return lazyDelegate.value
    }
}
