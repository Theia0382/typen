package com.starpiece.docunote.presentation.layout

/**
 * [PaintPool] 의 역할 — 역할이 텍스트 플래그를 정한다 (Renderer Spec §9.1).
 */
enum class PaintPoolRole(val linearText: Boolean, val subpixelText: Boolean) {
    /**
     * 줄바꿈·fit·caret 측정 전용. DPI 는 [CanonicalLayoutDpi.DPI] 로 고정된다. SUBPIXEL 은
     * 측정에 무영향이라 켜지 않는다.
     */
    MEASUREMENT(linearText = true, subpixelText = false),

    /**
     * 매체 래스터 전용. LINEAR 로 글리프 advance 를 측정 풀과 같은 산식에 두고, SUBPIXEL 로
     * 글리프 위치의 정수 px 스냅을 막는다.
     */
    RASTER(linearText = true, subpixelText = true)
}
