package com.starpiece.typen.core.document


/**
 * 겹침 층 안에서 element 하나의 순서를 바꾸는 의미 연산.
 *
 * [TO_FRONT] / [FORWARD] 는 대상보다 위(합성 순서상 뒤)로, [BACKWARD] / [TO_BACK] 는
 * 대상보다 아래(합성 순서상 앞)로 옮긴다. 대상의 겹침 층([com.starpiece.typen.core.document.model.StackingTier])
 * 은 바뀌지 않는다 — 이동 범위는 대상과 같은 겹침 층을 공유하는 이웃으로 한정된다([com.starpiece.typen.core.document.model.PageElement.Companion.canReorder]
 * / [com.starpiece.typen.core.document.model.PageElement.Companion.reordered] 의 "이웃 부분열" 참조).
 */
enum class OverlayReorder {
    /** 대상과 같은 겹침 층 안에서 맨 뒤(합성 순서상 가장 위)로 옮긴다. */
    TO_FRONT,

    /** 대상과 같은 겹침 층 안에서 다음 이웃 바로 뒤로 한 칸 옮긴다. */
    FORWARD,

    /** 대상과 같은 겹침 층 안에서 이전 이웃 바로 앞으로 한 칸 옮긴다. */
    BACKWARD,

    /** 대상과 같은 겹침 층 안에서 맨 앞(합성 순서상 가장 아래)으로 옮긴다. */
    TO_BACK
}
