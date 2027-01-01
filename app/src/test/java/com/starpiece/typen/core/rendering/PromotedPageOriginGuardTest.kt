package com.starpiece.typen.core.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.geometry.CoordinateSystem
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.PromotionFixtures
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 격상(promote) 산출 문서에서 [ViewportManagerImpl.pageOriginContentPx] 가 promoted 페이지의
 * 도메인 인덱스(`Document.pages` 순서)를 그대로 시각 밴드 위치로 사상하는지 검증하는 가드.
 *
 * # 순수 JUnit 근거
 *
 * [ViewportManagerImpl.pageOriginContentPx] 는 Compose geometry 값 타입과 순수 산술 위임으로만
 * 구성되며, 기존 소비자 `CropGestureRoutingTest` / `ElementCrossPageRelocateTest` /
 * `ElementDragAlignmentTest` 가 `@RunWith` 없이 순수 JUnit 으로 구동 중이다 (Robolectric 은
 * 실제 Android 프레임워크 반환값이나 Context/Compose 호스팅이 필요할 때만 사용한다).
 *
 * # 오라클 규율 — 누적 산식 재유도 금지
 *
 * 기대값은 프로덕션 코드를 한 줄도 재호출하지 않는 **리터럴 상수** 다 — [LayoutEngineV2Fixtures.overflowDocument]
 * 의 고정 파라미터(`smallPageSettings(heightEmu = 200_000L)`, 균일 pageSettings — 부모 사본)와
 * "promoted 앞에 놓인 page 가 정확히 1 개(parent)" 라는 슬롯 보존 사실로부터 손으로 계산한 값
 * (200,000 EMU ÷ 914,400 × 160 dpi = 34.995625 px + 이웃한 page 사이 간격 54,000 EMU ÷ 914,400 × 160 = 9.448819 px
 * = 44.444444 px)이다. 원점 X 는 균일 폭 fixture 라 문서 최대
 * 폭과 promoted page 폭이 같아 정확히 `0f` 다. 프로덕션이 쓰는 변환 primitive
 * ([CoordinateSystem.emuToPixel])도, [ViewportManagerImpl.pageOriginContentPx] 가 내부에서
 * 위임하는 private 누적 순회(`forEachPageOrigin`)도 테스트 안에서 재구현·재호출하지 않는다.
 */
class PromotedPageOriginGuardTest {

    private val dpi = CoordinateSystem.DEFAULT_DPI

    @Test
    fun `promoted page origin reflects its preserved visual slot — one page height and gap before it`() {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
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
        ).document

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val actual = viewportManager.pageOriginContentPx(promoted, firstChildId, dpi)

        // 리터럴 근거 — promoted(firstChildId) 는 원 시각 슬롯(인덱스 1)을 보존해야 하므로
        // 앞선 page 는 parent 하나뿐이다 (parent height 200,000 EMU, 균일 pageSettings).
        // 기대값은 프로덕션이 쓰는 변환 primitive 를 재호출하지 않고 리터럴로 고정한다 —
        // Y = 200,000 EMU ÷ 914,400 EMU/inch × 160 dpi = 34.995625 px (EMU↔px 변환 축까지 독립) + 페이지
        // 사이 간격 54,000 EMU ÷ 914,400 × 160 = 9.448819 px. X 는 균일 폭 fixture 라 정확히 0f.
        val expected = PointPx(0f, 34.995625f + 9.448819f)
        assertThat(actual).isNotNull()
        assertThat(actual!!).isEqualTo(expected)
    }
}
