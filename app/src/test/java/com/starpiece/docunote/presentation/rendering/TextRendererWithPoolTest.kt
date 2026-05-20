package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * TextRendererWithPool Unit Test — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4).
 *
 * # v1 → v2 mapping
 *
 * v1 [TextRenderer] 는 class 였고 `renderRun(canvas, run, baselineY, ...)` API 가 Run 단위로
 * 텍스트를 렌더했습니다. v2 에서는 다음과 같이 변경되었습니다:
 *
 * - **TextRenderer interface 화** — v2 [TextRenderer] 는 interface, 구현은 [TextRendererImpl].
 * - **renderRun → renderParagraph** — Run 단위가 아니라 Paragraph 단위로 렌더 (ParagraphLineLayout
 *   의 segments 가 Run 단위 dispatch 를 내부 처리).
 * - **Document() 빈 ctor 폐기** — v2 [Document] 는 named arg (id / pages / metadata) 강제.
 *
 * PaintPool 통합 (LRU 캐시) 동작은 v2 [TextRendererImpl] 내부 구현으로 흡수되었으며, 외부 단위
 * test 의 검증 영역은 별도 sub-issue 영역 (PaintPool 단독 단위 test) 으로 분리되었습니다.
 *
 * 본 placeholder 는 v2 TextRenderer / PaintPool 재설계 명세 가 확정될 때까지 @Ignore.
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("v2 TextRenderer + PaintPool 재설계 — DOCUNOTE-178 Stage 4 (별도 sub-issue 재설계 예정)")
class TextRendererWithPoolTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
