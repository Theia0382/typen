package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import kotlin.math.floor

/**
 * 밀도 1점의 표시 프로파일 — 물리 px 기저(`wm size` 실측, 밀도 불변)에서 Android 충실 정수 dp
 * 절삭으로 파생한다.
 *
 * 논리 dp 는 `floor(물리 px / scalePxPerDp)` 로 파생하고, 프레임 px 는 이 절삭된 논리 dp 에
 * 배율을 다시 곱해 얻는다 — 절삭 유래 서브픽셀 오차(예: 280dpi 점의 가로 0.75px 차이)는 이
 * 파생 규칙의 자연스러운 귀결이다. 물리 px 기저 자체가 SSoT 가 아니라, 절삭된 논리 dp 가 프레임
 * px 의 단일 진실 공급원이다.
 *
 * 특정 밀도 레벨의 실기기 실측(`wm size`)이 이 floor 파생치와 어긋나는 것으로 확인되면,
 * 전역 파생 규칙을 고치지 않고 **그 레벨에만** 명시 override 필드를 도입해 점 단위로 정정한다
 * — 파생 규칙은 기본 경로로 유지하고, 실측이 우선하는 레벨만 예외를 명시하는 방식이다.
 * 현재 등재된 레벨 중 override 가 필요한 레벨은 없다.
 */
data class DesignPreviewDisplayProfile(val densityDpi: Int) {

    /** dp → px 배율 (`s = densityDpi / 160`). */
    val scalePxPerDp: Double = densityDpi / 160.0

    /** 논리 가로 크기 (dp) — 물리 기저를 이 프로파일 배율로 나눈 뒤 정수 절삭. */
    val logicalWidthDp: Double = floor(DesignPreviewProfile.PHYSICAL_WIDTH_PX / scalePxPerDp)

    /** 논리 세로 크기 (dp) — 물리 기저를 이 프로파일 배율로 나눈 뒤 정수 절삭. */
    val logicalHeightDp: Double = floor(DesignPreviewProfile.PHYSICAL_HEIGHT_PX / scalePxPerDp)

    /** 고정 프레임 물리 가로 (px) = 절삭된 논리 가로 × 배율. */
    val frameWidthPx: Double = logicalWidthDp * scalePxPerDp

    /** 고정 프레임 물리 세로 (px) = 절삭된 논리 세로 × 배율. */
    val frameHeightPx: Double = logicalHeightDp * scalePxPerDp

    /** dp 수치를 이 프로파일 배율로 px 로 변환한다 — fontScale 과 무관한 사상(Preview 규약 C2). */
    fun dpToPx(dp: Double): Double = dp * scalePxPerDp
}

/**
 * 프리뷰가 지원하는 밀도 × 폰트 스케일 지원 매트릭스의 값 SSoT.
 *
 * 값은 `docs/design-preview/preview-contract.md` 의 "지원 매트릭스" 표와 정확히 일치한다
 * (실기기 `wm size`/`wm density`/`settings get system font_scale` 실측으로 확정된 값 —
 * Contract 문서가 이 상수의 SSoT). Contract 표(마크다운)와 이 객체 사이에는 자동 대조 게이트가
 * 없다 — 값을 변경할 때는 Contract 표·Contract C2 문면·이 객체 KDoc 셋을 함께 갱신한다(수기
 * 동기화 필수).
 *
 * 축 값 집합은 대상 실기기에서 실측으로 확정된 값만 등재한다 — 미실측 후보값은 등재하지 않는다.
 */
object DesignPreviewProfile {

    /** 물리 가로 px 기저 — `wm size` 실측, 밀도 불변. */
    const val PHYSICAL_WIDTH_PX: Double = 2960.0

    /** 물리 세로 px 기저 — `wm size` 실측, 밀도 불변. */
    const val PHYSICAL_HEIGHT_PX: Double = 1848.0

    /** 지원 매트릭스 밀도 축 — 실기기 화면 크게/작게 5단계 유효 밀도(실측 확정). */
    val DISPLAY_PROFILES: List<DesignPreviewDisplayProfile> =
        listOf(240, 280, 320, 360, 420).map { DesignPreviewDisplayProfile(it) }

    /** 지원 매트릭스 기본점 — 280dpi(실측 override 없음, 대상 실기기 물리 밀도). */
    val BASE: DesignPreviewDisplayProfile = DISPLAY_PROFILES.single { it.densityDpi == 280 }

    /** 지원 매트릭스 폰트 스케일 축 — 실기기 글꼴 크기 9단계 유효 `font_scale`(실측 확정). */
    val FONT_SCALES: List<Double> = listOf(0.8, 0.9, 1.0, 1.08, 1.15, 1.3, 1.5, 1.7, 2.0)

    /** 지원 매트릭스 기본 폰트 스케일. */
    const val BASE_FONT_SCALE: Double = 1.0

    /**
     * 배율이 정확히 1.0 인 가상 프로파일(밀도 160) — sp 를 밀도 배율 없이 순수 dp 로만 변환할
     * 때 쓰는 도구다. "sp→dp 순수 변환"이라는 단일 개념이 여러 곳에 각자 선언되면 배율 정의가
     * 바뀔 때 일부만 따라가므로 여기 한 곳에서만 보유한다(SSoT).
     */
    val DP_ONLY: DesignPreviewDisplayProfile = DesignPreviewDisplayProfile(160)

    /** [sp] 를 [fontScale] 시점의 순수 dp 로 변환한다 — [DP_ONLY] 경유(밀도 배율 제외). */
    fun spToDp(sp: Double, fontScale: Double): Double = spToPx(sp, fontScale, DP_ONLY)

    /**
     * sp 수치를 Compose 실 렌더 경로와 동일한 산식으로 [profile] 기준 px 로 변환한다.
     *
     * 앱이 실제로 의존하는 compose-ui 아티팩트의 `Density(Context)` 가 내부적으로 사용하는
     * 것과 동일한 [FontScaleConverterFactory] 를 빌드 타임에 직접 호출한다 — 비선형 활성
     * 여부(`isNonLinearFontScalingActive`)도 이 API 판정에 위임해 경계값을 손전사하지 않는다.
     * 비선형 비활성 구간은 `sp × fontScale` 로 사상되고(`LinearFontScaleConverter` 와 동일
     * 산식), 활성 구간은 [FontScaleConverterFactory.forScale] 이 반환하는 변환기의
     * `convertSpToDp` 로 사상된 뒤 [DesignPreviewDisplayProfile.dpToPx] 로 밀도 배율이 곱해진다.
     */
    fun spToPx(sp: Double, fontScale: Double, profile: DesignPreviewDisplayProfile): Double {
        val f = fontScale.toFloat()
        val dp = if (FontScaleConverterFactory.isNonLinearFontScalingActive(f)) {
            val converter = FontScaleConverterFactory.forScale(f)
                ?: error(
                    "FontScaleConverterFactory.forScale($fontScale) 가 null 을 반환했다 — " +
                        "isNonLinearFontScalingActive 판정과 forScale 결과가 불일치한다"
                )
            converter.convertSpToDp(sp.toFloat()).toDouble()
        } else {
            sp * fontScale
        }
        return profile.dpToPx(dp)
    }
}
