package com.starpiece.typen.presentation.rendering

import com.starpiece.typen.core.document.geometry.CoordinateSystem

/**
 * 편집 화면에서 이웃한 두 페이지 사이 주축 간격과, 그 간격을 나누는 소속 띠 규칙의 단일 출처.
 *
 * 간격은 이웃한 page 사이에만 있다 — 첫 page 앞 · 마지막 page 뒤에는 없다. 길이는 문서 길이([EMU])라 page 치수와
 * 같은 dpi 로 content px 로 환산되고([contentPx]), 기기 밀도와 무관하게 용지 대비 같은 비율이다. 편집 캔버스 변환이
 * 배율을 곱하므로 화면에서는 배율을 따라 커지고 작아진다. 페이지 원점 순회와 주축 누적 길이([ViewportManagerImpl])가
 * [contentPx] 를 더하고, 간격 안의 포인터는 간격 중간점으로 나눠 가까운 page 에 속한다 — 그 경계가 [bandStartMainPx]
 * 다. 소속 판정([ViewportManagerImpl.screenPixelToPageLocalEMU])과 현재 페이지 파생(편집 캔버스)이 이 함수 하나로
 * 같은 경계를 쓴다.
 *
 * 화면 배치 전용이다 — PDF · 썸네일은 page 마다 표면이 따로라 간격이 없다.
 */
internal object PageGap {

    /** 간격 (EMU) — 1.5 mm (`1.5 × 36,000`). */
    const val EMU: Long = 54_000L

    /**
     * 간격을 [dpi] 의 content px 로 환산한다 — page 치수 환산과 같은 [CoordinateSystem.emuToPixel] 이다. 같은 dpi 면
     * 언제나 같은 float 를 내므로, 원점 누적 · 주축 누적 길이 · 소속 띠가 각자 불러도 비트 단위로 같은 간격을 쓴다.
     *
     * @param dpi 매체 dpi (편집 화면 dpi).
     * @return 간격 (content px).
     */
    fun contentPx(dpi: Float): Float = CoordinateSystem.emuToPixel(EMU, dpi)

    /**
     * 첫 page 가 아닌 page 의 소속 띠 주축 시작 (content px) — 원점 주축 성분에서 간격 절반 앞, 즉 앞 page 와의
     * 간격 중간점이다. 중간점 자신은 뒤 page 소속이다.
     *
     * @param originMainPx 그 page 원점의 주축 성분 (content px, [dpi] 기준).
     * @param dpi 매체 dpi — 원점을 낸 순회와 같은 값.
     * @return 소속 띠 주축 시작 (content px).
     */
    fun bandStartMainPx(originMainPx: Float, dpi: Float): Float = originMainPx - contentPx(dpi) / 2f
}
