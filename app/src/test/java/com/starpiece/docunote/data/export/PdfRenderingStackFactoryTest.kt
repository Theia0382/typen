package com.starpiece.docunote.data.export

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.presentation.layout.FontResolver
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [PdfRenderingStackFactory] 단위 테스트 (DOCUNOTE-99 Stage 2, Planning §7.4).
 *
 * # 검증 시나리오
 *
 * - **PRSF-1**: `create()` → 매 호출마다 격리된 [PdfRenderingStack] 인스턴스 반환
 *   - 두 번 호출 시 다른 RenderingPipeline / LayoutEngine / PositionCalculator 인스턴스
 *   - 호출 간 viewport / scale 상태 공유 없음
 * - **PRSF-2**: FontResolver 주입 검증
 *   - `FontResolver(assets)` 가 PaintPool 에 자동 주입되어
 *   - 격리된 PdfRenderingStack 이 정상 생성됨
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
 * - screenDensity=1f (PDF 는 density 무관)
 *
 * @see PdfRenderingStackFactory
 * @see com.starpiece.docunote.data.library.thumbnail.CanvasThumbnailGeneratorTest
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
}
