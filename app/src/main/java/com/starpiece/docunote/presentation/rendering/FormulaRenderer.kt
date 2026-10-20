package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.formula.FormulaLayout

/**
 * 수식 sub-renderer interface — 조판 결과 하나를 Canvas 에 그린다.
 *
 * 화면 · PDF · 썸네일이 같은 구현으로 그린다 — 매체 차이는 [RenderMediaContext.dpi] 하나다. 렌더러는 상태가 없고 조판하지
 * 않는다(조판 결과만 그린다). 문서 안 수식 자리 계산 · 렌더 스택 결선은 이 interface 의 책임이 아니다 — 호출자가 원점을 정한다.
 *
 * 표준 구현은 [com.starpiece.docunote.presentation.formula.rendering.FormulaRendererImpl] 이다.
 */
interface FormulaRenderer {

    /**
     * [layout] 을 [canvas] 에 그린다.
     *
     * @param originX 수식 왼쪽 baseline 점의 x — [canvas] 좌표(매체 px)
     * @param baselineY 수식 baseline 의 y — [canvas] 좌표(매체 px)
     * @param runColor 소스가 색을 정하지 않은 글리프 · 선 · 채움의 색(ARGB) — 수식이 실린 글자의 색
     * @param mediaContext 매체 문맥 — 수식 안 EMU 를 px 로 바꾸는 dpi
     */
    fun render(
        canvas: Canvas,
        layout: FormulaLayout,
        originX: Float,
        baselineY: Float,
        runColor: Int,
        mediaContext: RenderMediaContext,
    )
}
