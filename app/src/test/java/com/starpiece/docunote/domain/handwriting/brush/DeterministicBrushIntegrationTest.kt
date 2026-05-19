package com.starpiece.docunote.domain.handwriting.brush

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * DeterministicBrush 통합 테스트 — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4).
 *
 * # v1 → v2 mapping
 *
 * v1 의 DeterministicBrush 통합 검증은 v1 [com.starpiece.docunote.domain.handwriting.model.Stroke]
 * 클래스 (단독) 에 직접 의존했습니다 — `stroke.getBounds()` / `stroke.getAveragePressure()` /
 * `stroke.addPoint(...)` 등의 v1 Stroke mutation API.
 *
 * v2 에서는 다음과 같이 변경되었습니다:
 *
 * - **Stroke 단독 클래스 폐기** (D4 결정 정합) — v2 [com.starpiece.docunote.domain.document.model.StrokeElement]
 *   (PageElement sealed 자식 1/3) 가 `points: List<StrokePoint>` inline 으로 흡수.
 * - **Stroke.getBounds 폐기** — v2 [com.starpiece.docunote.domain.document.model.StrokeElement.bounds]
 *   는 ctor 시점에 산출되어 immutable. `DeterministicBrush.calculateMaxWidth` 검증은 v2 StrokeElement
 *   builder (e.g. [com.starpiece.docunote.domain.handwriting.StrokeEngine.endStroke]) 의 bounds 산출
 *   영역으로 분리됩니다.
 *
 * v2 DeterministicBrush 단위 test (PenType x pressure 조합 / 결정론성 / 성능) 는 본 파일 안
 * Stroke 클래스 의존성 0 인 영역만 분리하여 별도 sub-issue 에서 재설계됩니다.
 *
 * 본 placeholder 는 v2 DeterministicBrush 통합 test 재설계 명세 가 확정될 때까지 @Ignore.
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("v2 DeterministicBrush 통합 test 재설계 — DOCUNOTE-178 Stage 4 (별도 sub-issue 재설계 예정)")
class DeterministicBrushIntegrationTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
