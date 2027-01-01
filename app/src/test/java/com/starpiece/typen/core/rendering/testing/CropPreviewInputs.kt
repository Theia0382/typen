package com.starpiece.typen.core.rendering.testing

import com.starpiece.typen.viewport.RectPx
import com.starpiece.typen.core.rendering.CropDim
import com.starpiece.typen.core.rendering.ResolvedHandleChrome
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px

/**
 * crop 미리보기 테스트 공용 입력 — 미리보기 본체 위치 · 변환을 재는 테스트가 회전 핸들 · dim 값과 무관할 때 넘긴다.
 *
 * 값은 화면 dp 규격의 기준 배율(1) · 160 dpi 해상과 같은 크기다(핸들 반지름 8 · 테두리 2 · 회전 오프셋 40 px = 228,600 EMU).
 * dim 바깥 사각형은 테스트 fixture 의 페이지를 넉넉히 덮는다.
 */
object CropPreviewInputs {

    /** 회전 핸들 규격 — 반지름 8 px · 테두리 2 px · 선택 테두리 1.5 px · 회전 오프셋 228,600 EMU(160 dpi 에서 40 px). */
    fun handleChrome(): ResolvedHandleChrome = ResolvedHandleChrome(
        handleRadiusPx = Px(8f),
        handleStrokeWidthPx = Px(2f),
        boundsBorderStrokeWidthPx = Px(1.5f),
        rotationHandleOffsetEmu = Emu(228_600L)
    )

    /** 2단계 dim 색 — 검정 alpha 0.5. */
    const val STRONG_ARGB: Int = 0x80000000.toInt()

    /** 1단계 dim 색 — 검정 alpha 0.2(0x33). */
    const val LIGHT_ARGB: Int = 0x33000000

    /** dim 입력 — 바깥 사각형 (−2000, −2000)-(4000, 4000) px. */
    fun dim(): CropDim = CropDim(RectPx(Px(-2000f), Px(-2000f), Px(4000f), Px(4000f)), STRONG_ARGB, LIGHT_ARGB)
}
