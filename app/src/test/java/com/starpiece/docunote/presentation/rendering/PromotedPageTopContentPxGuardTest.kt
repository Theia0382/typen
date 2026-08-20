package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.PromotionFixtures
import org.junit.Test

/**
 * 격상(promote) 산출 문서에서 [ViewportManagerImpl.pageTopContentPx] 가 promoted 페이지의
 * 도메인 인덱스(`Document.pages` 순서)를 그대로 시각 밴드 위치로 사상하는지 검증하는 가드
 * (AC-2-1 밴드 축, D2=B 의 도메인 인덱스→시각 밴드 사상 축).
 *
 * # 순수 JUnit 근거
 *
 * [ViewportManagerImpl.pageTopContentPx] 는 Compose geometry 값 타입과 순수 산술 위임으로만
 * 구성되며, 기존 소비자 `CropGestureRoutingTest` / `ElementCrossPageRelocateTest` /
 * `ElementDragAlignmentTest` 가 `@RunWith` 없이 순수 JUnit 으로 구동 중이다 (Robolectric 은
 * 실제 Android 프레임워크 반환값이나 Context/Compose 호스팅이 필요할 때만 사용한다).
 *
 * # 오라클 규율 — 누적 산식 재유도 금지
 *
 * 기대값은 [LayoutEngineV2Fixtures.overflowDocument] 의 고정 파라미터
 * (`smallPageSettings(heightEmu = 200_000L)`, 균일 pageSettings — I-EP2 부모 사본)로부터
 * "promoted 앞에 놓인 page 수 × page height" 를 [CoordinateSystem.emuToPixel] 단일 primitive
 * 호출로 산출한 상수다. [ViewportManagerImpl.pageTopContentPx] 가 내부에서 위임하는 private
 * 누적 loop(`cumulativeTopPxBefore`)는 파생 소비자이므로 테스트 안에서 그 loop 를 재구현하지
 * 않는다 — 여기서는 promoted 페이지 앞에 놓인 page 가 정확히 1 개(parent)라는 리터럴
 * 사실만으로 단일 곱셈을 구성한다.
 */
class PromotedPageTopContentPxGuardTest {

    private val dpi = CoordinateSystem.DEFAULT_DPI

    @Test
    fun `promoted page top content px reflects its preserved visual slot — one page height before it`() {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default()
        )
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = engine.layoutDocument(doc)
        val parentBefore = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentBefore.ephemeralPageIds).hasSize(2)
        val firstChildId = parentBefore.ephemeralPageIds[0]

        val promoted = engine.promote(
            document = overflowed,
            ephemeralPageId = firstChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )

        val viewportManager = ViewportManagerImpl()
        val actual = viewportManager.pageTopContentPx(promoted, firstChildId, dpi)

        // 리터럴 근거 — promoted(firstChildId) 는 원 시각 슬롯(인덱스 1)을 보존해야 하므로
        // 앞선 page 는 parent 하나뿐이다 (parent height 200,000 EMU, I-EP2 균일 pageSettings).
        val expected = CoordinateSystem.emuToPixel(200_000L, dpi)
        assertThat(actual).isNotNull()
        assertThat(actual!!).isEqualTo(expected)
    }
}
