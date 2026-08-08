package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 매체별 렌더링 파라미터. 동일 RenderingPipeline.renderPage 가 매체에 따라 다르게 동작하는 유일한 입력.
 *
 * 매체 차이는 본 데이터 클래스로만 표현 — 캔버스 좌표 변환 트릭 사용 안 함.
 *
 * Renderer spec v0.1 §3.2 / §11.4 정합.
 *
 * @property target 매체 종류 (Screen / Pdf / Thumbnail)
 * @property dpi 매체의 dot-per-inch. EMU → 매체 단위 변환의 유일한 스칼라.
 * @property clipBounds Page-local viewport (EMU). 현재 어떤 `PageRenderer` 표준 구현도 이 필드를
 *   소비하지 않는다 — 매체별 클립은 `contentArea` 단독으로 산출된다.
 * @property dirtyRect 변경된 Page-local 영역 (EMU). null 이면 전체 재렌더. 부분 재렌더 시 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림.
 * @property reservedColor PDF / Thumbnail 등 색공간 hint (sRGB 가정 시 default).
 */
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val clipBounds: RectEMU? = null,
    val dirtyRect: RectEMU? = null,
    val reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
) {
    init {
        require(dpi > 0f) { "dpi must be positive, got $dpi" }
    }
}
