package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 매체별 렌더링 파라미터 — 매체 차이와 그 렌더가 읽는 원본 출처. 동일 RenderingPipeline.renderPage 가 매체에 따라
 * 다르게 동작하는 유일한 입력.
 *
 * 매체 차이는 본 데이터 클래스로만 표현 — 캔버스 좌표 변환 트릭 사용 안 함. 획 · 이미지의 원본은 [bodies] 에서
 * 읽는다 — 렌더러는 원본 출처를 주입받지 않는다(편집 화면은 문서 값 보유자의 위임 조회를 넣어, 화면 쪽 의존 묶음이
 * 다시 만들어져도 지금 문서의 원본을 본다).
 *
 * Renderer spec §3.2 / §11.4 정합.
 *
 * @property target 매체 종류 (Screen / Pdf / Thumbnail)
 * @property dpi 매체의 dot-per-inch. EMU → 매체 단위 **래스터** 변환의 유일한 스칼라 — 텍스트
 *                줄바꿈 측정 격자는 이 값과 무관하게 [com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi]
 *                로 고정된다.
 * @property bodies 렌더하는 문서의 원본 본문 조회 — 그 문서와 한 쌍인 저장소. 기본값이 없다.
 * @property dirtyRect 변경된 Page-local 영역 (EMU). null 이면 전체 재렌더. 부분 재렌더 시 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림.
 * @property reservedColor PDF / Thumbnail 등 색공간 hint (sRGB 가정 시 default).
 */
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val bodies: BodyLookup,
    val dirtyRect: RectEMU? = null,
    val reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
) {
    init {
        require(dpi > 0f) { "dpi must be positive, got $dpi" }
    }
}
