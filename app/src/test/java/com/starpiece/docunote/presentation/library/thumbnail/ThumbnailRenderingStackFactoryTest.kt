package com.starpiece.docunote.presentation.library.thumbnail

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.layout.FontResolver
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ThumbnailRenderingStackFactory] 단위 테스트.
 *
 * # 검증 시나리오
 *
 * - **TRSF-1**: `create()` → 매 호출마다 격리된 [ThumbnailRenderingStack] 인스턴스 반환
 * - **TRSF-DPI-1**: SSoT 일관성 — `PositionCalculator.getDPI()` ==
 *   [ThumbnailRenderingStackFactory.THUMBNAIL_DPI] (72f)
 * - **TRSF-DPI-2**: `screenDensity` 가 `1f` 가 아닌 **독립 리터럴 `0.45f`** 와 일치하고
 *   `screenDensity × 160f == 72f` 등식을 만족한다 (기대값은 production 산식 재유도가
 *   아닌 리터럴 고정 — [PdfRenderingStackFactoryTest] PRSF-DPI-2 의 replica 형태와 구분)
 *
 * # Robolectric 환경
 *
 * - Robolectric `RobolectricTestRunner` 사용 — Android Context 필요 ([FontResolver] assets)
 * - `manifest = Config.NONE`, `sdk = 33` (DevContainer 환경 기준)
 * - 실제 [FontResolver] 사용 ([CanvasThumbnailGeneratorTest] 패턴 — assets 공유)
 *
 * @see ThumbnailRenderingStackFactory
 * @see com.starpiece.docunote.presentation.export.PdfRenderingStackFactoryTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ThumbnailRenderingStackFactoryTest : BaseTest() {

    private lateinit var fontResolver: FontResolver
    private lateinit var factory: ThumbnailRenderingStackFactory

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // Robolectric 환경에서 실제 FontResolver 사용
        // (isIncludeAndroidResources = true 로 main assets 공유, 폰트 6개 로드 가능)
        fontResolver = FontResolver(context.assets)
        factory = ThumbnailRenderingStackFactory(
            context = context,
            logger = NoOpLogger,
            fontResolver = fontResolver,
            // byteSourceResolver 인자 명시 주입.
            //   테스트 영역 안 placeholder fallback 영역 안 EMPTY resolver 정합.
            byteSourceResolver = ImageByteSourceResolver.EMPTY,
        )
    }

    /**
     * TRSF-1: `create()` → 매 호출마다 격리된 [ThumbnailRenderingStack] 인스턴스 반환.
     */
    @Test
    fun TRSF1_createReturnsIsolatedInstancesPerCall() {
        val document = Document.createEmpty()

        val stack1 = factory.create(document)
        val stack2 = factory.create(document)

        assertThat(stack1.pipeline).isNotSameInstanceAs(stack2.pipeline)
        assertThat(stack1.layoutEngine).isNotSameInstanceAs(stack2.layoutEngine)
        assertThat(stack1.positionCalculator).isNotSameInstanceAs(stack2.positionCalculator)
    }

    /**
     * TRSF-DPI-1 (D1=B — 썸네일 72f 전환):
     * SSoT 일관성 — `PositionCalculator.getDPI()` == [ThumbnailRenderingStackFactory.THUMBNAIL_DPI].
     *
     * # pre-fix RED
     *
     * 재구성 이전 팩토리는 `dpi = displayMetrics.densityDpi.toFloat()` 를 사용했다 — Robolectric
     * 기본 환경의 density 는 1.0 이라 `getDPI()` 가 160f 를 반환해 본 단언(72f)이 실패했다.
     */
    @Test
    fun TRSF_DPI_1_ssotConsistency_positionCalculatorDpiEqualsThumbnailDpi() {
        val document = Document.createEmpty()

        val stack = factory.create(document)

        val positionCalcImpl = stack.positionCalculator as? PositionCalculatorImpl
        assertThat(positionCalcImpl).isNotNull()
        val positionCalcDpi = positionCalcImpl!!.getDPI()

        // 독립 리터럴 고정 — 상수만 대조하면 THUMBNAIL_DPI 를 96f 로 바꿔도 GREEN 을 유지한다.
        assertThat(positionCalcDpi).isEqualTo(72f)
        // 보조: 상수와 스택 산출이 서로 어긋나지 않는지도 함께 고정.
        assertThat(ThumbnailRenderingStackFactory.THUMBNAIL_DPI).isEqualTo(positionCalcDpi)
    }

    /**
     * TRSF-DPI-2 (D1=B — 썸네일 72f 전환):
     * `screenDensity` derive 정확성 — **독립 리터럴** `0.45f` 와 직접 대조한다.
     *
     * # replica 금지 (P4)
     *
     * [PdfRenderingStackFactoryTest] 의 PRSF-DPI-2 는 기대값을
     * `PdfRenderingStackFactory.PDF_DPI / 160f` 로 production 산식 안에서 재유도한다(replica) —
     * 결선이 바뀌어도 기대값이 동반 이동해 회귀를 걸러내지 못한다. 본 가드는 대신 리터럴
     * `0.45f` 를 직접 하드코딩해 대조하고, `screenDensity × 160f == 72f` 등식은 보조로만 둔다.
     *
     * # pre-fix RED
     *
     * 재구성 이전 팩토리는 `density = displayMetrics.density` 를 사용했다 — Robolectric 기본
     * 환경의 density 는 1.0f 라 본 단언(0.45f)이 실패했다.
     */
    @Test
    fun TRSF_DPI_2_screenDensityDerive_matchesIndependentLiteral() {
        val document = Document.createEmpty()

        val stack = factory.create(document)
        val positionCalcImpl = stack.positionCalculator as? PositionCalculatorImpl
        assertThat(positionCalcImpl).isNotNull()
        val screenDensity = positionCalcImpl!!.screenDensity

        // Then (1): screenDensity 가 1f 가 아님 — 회귀 방지
        assertThat(screenDensity).isNotEqualTo(1f)

        // Then (2): screenDensity 가 독립 리터럴 0.45f 와 일치 (production 산식 재유도 아님)
        assertThat(screenDensity).isEqualTo(0.45f)

        // Then (3): 등식 `screenDensity × 160 = 72` 만족 (보조 검증)
        assertThat(screenDensity * 160f).isEqualTo(ThumbnailRenderingStackFactory.THUMBNAIL_DPI)
    }
}
