package com.starpiece.docunote.presentation.library.thumbnail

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
 * [ThumbnailRenderingStackFactory] 단위 테스트.
 *
 * # 검증 시나리오
 *
 * - **TRSF-1**: `create()` → 매 호출마다 격리된 [ThumbnailRenderingStack] 인스턴스 반환
 *
 * 스택은 dpi 를 들지 않는다 — 썸네일 래스터 dpi([ThumbnailRenderingStackFactory.THUMBNAIL_DPI])는
 * 생성기가 매체 문맥 하나로 렌더 경로에 넘긴다.
 *
 * # Robolectric 환경
 *
 * - Robolectric `RobolectricTestRunner` 사용 — Android Context 필요 ([FontResolver] assets)
 * - `manifest = Config.NONE`, SDK 는 전역 `robolectric.properties`
 * - 실제 [FontResolver] 사용 ([CanvasThumbnailGeneratorTest] 패턴 — assets 공유)
 *
 * @see ThumbnailRenderingStackFactory
 * @see com.starpiece.docunote.presentation.export.PdfRenderingStackFactoryTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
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
            fontResolver = fontResolver,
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
    }
}
