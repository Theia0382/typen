package com.starpiece.typen.viewport

import com.starpiece.typen.document.model.domain.geometry.CoordinateSystem

/**
 * 화면 밀도 — Android `DisplayMetrics` 의 density factor 와 그 화면 래스터 DPI(`density × 160 = densityDpi`).
 *
 * `density × 160` 등식을 [dpi] 한 곳에 둔다 — 등식이 바뀌면 이곳만 고치고, density 와 dpi 를 섞어 쓰는 실수를 타입이
 * 막는다.
 *
 * # CoordinateSystem.DEFAULT_DPI 와의 관계
 *
 * - [CoordinateSystem.DEFAULT_DPI] (160f) — Android mdpi 기준 DPI 값의 정의
 * - [DEFAULT_DENSITY_DPI] (160f) — density 변환 등식의 분모
 *
 * 두 값은 같지만 뜻이 다르다. [DEFAULT_DENSITY_DPI] 는 [CoordinateSystem.DEFAULT_DPI] 를 그대로 다시 부른다(한쪽을 바꾸면
 * 함께 바뀐다).
 *
 * # 쓰는 곳
 *
 * 화면 래스터 DPI(매체 문맥의 dpi — 렌더 경로의 유일한 화면 dpi 출처)를 정하는 `EditorCanvas` 와 수식 편집 패널의 미리보기
 * dpi. 텍스트 줄바꿈 측정은 이 값을 거치지 않는다 — 측정 풀은 정준 DPI 상수(`CanonicalLayoutDpi.DPI`, 72f 고정)로 만든다.
 *
 * # 정책
 *
 * `density * 160f` 를 직접 쓰지 않는다 — 언제나 [dpi] 로 바꾼다. 등식을 바꾸면 화면 렌더링(편집 화면 · Library 썸네일)과
 * PDF 내보내기의 시각 결과가 모두 바뀐다.
 *
 * @property density Android density factor (dimensionless, 1.0 = mdpi)
 * @see CoordinateSystem.DEFAULT_DPI
 */
@JvmInline
value class ScreenDensity(val density: Float) {

    /** 이 밀도의 화면 래스터 DPI (dots per inch) — `density × 160`. */
    val dpi: Float get() = density * DEFAULT_DENSITY_DPI

    companion object {
        /**
         * Android default density bucket (mdpi) DPI 값 — density 등식의 분모.
         *
         * [CoordinateSystem.DEFAULT_DPI] 를 그대로 다시 부른다(같은 값, mdpi 기준 DPI 정의).
         */
        const val DEFAULT_DENSITY_DPI: Float = CoordinateSystem.DEFAULT_DPI
    }
}
