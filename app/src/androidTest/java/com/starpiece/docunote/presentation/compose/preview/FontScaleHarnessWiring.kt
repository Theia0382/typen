package com.starpiece.docunote.presentation.compose.preview

import android.content.Context
import com.google.common.truth.Truth.assertWithMessage

/**
 * fontScale 토큰(×100 정수)을 [Double] 값에서 파생한다 — test 소스셋의
 * `DesignPreviewFormat.kt` 의 동형 함수(`Double.toFontScaleToken`)는 androidTest 소스셋에서
 * 참조할 수 없어(소스셋 경계 — 공유 배선 전무) 이 androidTest 소스셋 전용 사본을 둔다. 산식
 * 자체(×100 반올림)는 안정된 순수 변환이라 드리프트 게이트 대상이 아니다 — 게이트 대상은
 * [ChromeFontScaleLineCountHarnessTest] 의 `FIXTURE_WIDTH_DP`·`FS_TOKENS`/`FS_VALUES`·
 * `ANDROID_TEST_ROW_IDS`/`MANUAL_CAPTURE_ROW_IDS`/`CONFIRMED_ROW_IDS` 뿐이다(R11).
 */
internal fun Double.toHarnessFsToken(): Int = Math.round(this * 100).toInt()

/**
 * D88=B — [context] 의 `Resources.Configuration.fontScale`(셸 `settings put system
 * font_scale` 전역 변이가 반영된 실측값)이 그 계측 지점의 [fsToken]/[fsValue] 인자와 같은
 * 지점을 가리키는지 대조한다.
 *
 * D88=A(`LocalDensity` 를 `CompositionLocalProvider` 로 직접 override)는 이 프로세스 전역
 * `Configuration` 을 건드리지 않아, 유닛 판(`FontScaleProbeWiring`)이 쓰는 전역 Configuration
 * 참조 방식을 그대로 이식할 수 없었다(당시는 하니스가 구성한 별도 `Configuration` 객체를
 * 직접 대조했다). D88=B 는 반대로 셸로 전역 설정 자체를 변이하므로, 이 androidTest 판은
 * [context] 의 실측 `Configuration.fontScale`(전역 상태, [FontScaleShellMutationRule] 이 변이
 * 하고 폴링 대기로 반영을 확인한 그 값)을 직접 읽어 대조한다 — 테스트 메서드명 접미에서
 * `FontScaleShellMutationRule` 이 유도한 fsToken 과, 각 측정 함수(`rt1`/`group1`/`group2`/
 * `group3`)에 명시 전달된 fsToken/fsValue 리터럴 인자가 실제 전역 변이 결과와 어긋나지
 * 않는지 검증하는 배선 교차 단언이다.
 *
 * 이 대조는 프로세스 전역 Resources 기준이라, 이미 살아있는 특정 `Activity` 인스턴스 자신의
 * Configuration 이 같은 시점에 최신인지는 별도로 보증하지 않는다 — 그 확인은
 * `FontScaleShellMutationRule` 의 `scenario.recreate()` + Activity 레벨 폴링, 그리고 fixture
 * 컴포지션 내부의 `LocalDensity` 재시도 확인이 각각 담당한다(`ChromeFontScaleLineCountHarnessTest`
 * 클래스 KDoc "Activity/composition 반영 확인" 절 참고).
 */
internal fun assertGlobalFontScaleMutationApplied(context: Context, fsToken: Int, fsValue: Double) {
    val observedFontScale = context.resources.configuration.fontScale.toDouble()
    val observedToken = observedFontScale.toHarnessFsToken()
    assertWithMessage(
        "하니스 fsToken($fsToken, fsValue=$fsValue) 이 전역 셸 변이 반영 후 관측된 " +
            "Configuration.fontScale($observedFontScale, token=$observedToken) 과 다르다 — " +
            "settings put system font_scale 변이가 이 프로세스에 반영되지 않았거나 " +
            "FontScaleShellMutationRule 이 유도한 토큰과 측정 함수에 전달된 리터럴 인자가 어긋난다"
    ).that(fsToken).isEqualTo(observedToken)
}
