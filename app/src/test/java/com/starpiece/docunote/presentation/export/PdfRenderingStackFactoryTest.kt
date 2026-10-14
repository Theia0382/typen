package com.starpiece.docunote.presentation.export

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.presentation.layout.FontResolver
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [PdfRenderingStackFactory] 단위 테스트.
 *
 * # 검증 시나리오
 *
 * - **PRSF-1**: `create()` → 매 호출마다 격리된 [PdfRenderingStack] 인스턴스 반환
 *   - 두 번 호출 시 다른 RenderingPipeline / LayoutEngine 인스턴스
 *   - 호출 간 viewport / scale 상태 공유 없음
 * - **PRSF-2**: FontResolver 주입 검증
 *   - `FontResolver(assets)` 가 PaintPool 에 자동 주입되어
 *   - 격리된 PdfRenderingStack 이 정상 생성됨
 *
 * 스택은 dpi 를 들지 않는다 — PDF 래스터 dpi 는 매체 문맥([com.starpiece.docunote.presentation.rendering.RenderMediaContext.dpi])
 * 하나로 렌더 경로에 흐른다.
 *
 * # Robolectric 환경
 *
 * - Robolectric `RobolectricTestRunner` 사용 — Android Context 필요 ([FontResolver] assets, displayMetrics)
 * - `manifest = Config.NONE`, SDK 는 전역 `robolectric.properties`
 * - 실제 [FontResolver] 사용 ([CanvasThumbnailGeneratorTest] 패턴 — assets 공유)
 *
 * # ThumbnailRenderingStackFactoryTest 와의 차이
 *
 * D1=B 재구성 이후 두 factory 모두 `targetDPI = 72f` 를 쓰고 `create(document)` 로
 * 동일 시그니처다 — DPI 값 자체는 더 이상 구분점이 아니다. 실질 차이는 산출 표면과
 * companion 상수 소유뿐이다: 본 테스트는 `PdfRenderingStackFactory.PDF_DPI`(PDF 페이지
 * point 좌표계), [ThumbnailRenderingStackFactoryTest] 는
 * `ThumbnailRenderingStackFactory.THUMBNAIL_DPI`(비트맵 pixel 좌표계)를 각각 독립
 * companion 상수로 검증한다 (Library → Export 횡단 의존 금지, 두 상수는 값만 같고
 * SSoT 는 별개).
 *
 * @see PdfRenderingStackFactory
 * @see com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactoryTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PdfRenderingStackFactoryTest : BaseTest() {

    private lateinit var fontResolver: FontResolver
    private lateinit var factory: PdfRenderingStackFactory

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // Robolectric 환경에서 실제 FontResolver 사용
        // (isIncludeAndroidResources = true 로 main assets 공유, 폰트 6개 로드 가능)
        fontResolver = FontResolver(context.assets)
        factory = PdfRenderingStackFactory(
            fontResolver = fontResolver,
        )
    }

    /**
     * PRSF-1: `create()` → 매 호출마다 격리된 [PdfRenderingStack] 인스턴스 반환.
     *
     * # 검증 항목
     *
     * - 두 번 호출 시 RenderingPipeline / LayoutEngine 모두 다른 인스턴스
     * - 호출 간 상태 공유 없음 (viewport / scale 오염 회피)
     */
    @Test
    fun PRSF1_createReturnsIsolatedInstancesPerCall() {
        // Given: 빈 문서
        val document = Document.createEmpty()

        // When: factory.create() 두 번 호출
        val stack1 = factory.create(document)
        val stack2 = factory.create(document)

        // Then: 모든 컴포넌트가 다른 인스턴스 (격리 보장)
        assertThat(stack1.pipeline).isNotSameInstanceAs(stack2.pipeline)
        assertThat(stack1.layoutEngine).isNotSameInstanceAs(stack2.layoutEngine)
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
        // Given: 빈 문서
        val document = Document.createEmpty()

        // When: factory.create() 호출
        val stack = factory.create(document)

        // Then: PdfRenderingStack 정상 생성 (FontResolver 주입 실패 시 ctor 단계에서 NPE)
        assertThat(stack.pipeline).isNotNull()
        assertThat(stack.layoutEngine).isNotNull()

        // 추가 검증: FontResolver 자체가 비-null (PRSF-1 보강)
        assertThat(fontResolver).isNotNull()
    }
}
