package com.starpiece.typen.document.layout.domain.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * Auto-Creation (실 [LayoutEngineImpl] 구동) 산출물에 promote 를 적용한 결과 × [DocumentValidator]
 * 교차 검증 (AC3-c 파급 가드).
 *
 * `AutoCreationValidatorCrossCheckTest` (경로 a/b/c) 가 자식 EphemeralPage chain 생산 직후의
 * 상태를 검증한다면, 본 클래스는 그 산출물에 **후속 구조 변경 (promote)** 을 적용한 결과가
 * 여전히 [DocumentValidator.validate] 를 통과함을 검증한다 — ADR-0023 D1 합집합 모델이 fit 경계
 * 시작 자식을 재료로 하는 구조 변경 경로에서 성립함을 실증한다.
 *
 * # 오라클 규율
 *
 * 입력은 [MockTextMeasurement] + [MockSingleLineBreaker] 로 구동한 실 [LayoutEngineImpl]
 * 산출물만 사용한다 — `AutoCreationValidatorCrossCheckTest` 와 동일 규율. 손조립 strict cover
 * 전제 stub 을 보유한 기존 promote 시나리오 fixture 는 재사용하지 않는다.
 */
class PromoteValidatorCrossCheckTest {

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L)
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /** [LayoutEngineV2Fixtures.overflowDocument] 위임. */
    private fun overflowDocument(): Pair<Document, PageId> = LayoutEngineV2Fixtures.overflowDocument()

    // ============================================================
    // promote — Auto-Creation 자식을 격상한 산출물의 validator 통과
    // ============================================================

    @Test
    fun `promote of an Auto-Creation child preserves DocumentValidator pass`() {
        val engine = newEngine()
        val (doc, pageId) = overflowDocument()
        val overflowed = engine.layoutDocument(doc)
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        // 실물 오버플로 산출 사전 확인 — 격상 대상 자식이 없으면 본 가드가 공허해진다.
        assertThat(parent.ephemeralPageIds).isNotEmpty()
        val firstChildId = parent.ephemeralPageIds.first()

        val result = engine.promote(
            document = overflowed,
            ephemeralPageId = firstChildId,
            newOverlay = testStroke(
                id = ElementId.generate(), bounds = RectEMU(Emu(100), Emu(100), Emu(200), Emu(200)), zOrder = 0,
                penType = PenType.PEN, color = 0xFF000000.toInt(), baseWidth = 2.0f,
                points = listOf(StrokePoint(Emu(100), Emu(100), 0.5f, 0L), StrokePoint(Emu(200), Emu(200), 0.5f, 1L))
            )
        ).document

        // 격상 산출물이 I-FP3 (PageId 승계) 을 만족하는 새 PermanentPage 를 포함함을 사전 확인.
        assertThat(result.pages.any { it.id == firstChildId && it is PermanentPage }).isTrue()

        DocumentValidator.create().validate(result)
    }
}
