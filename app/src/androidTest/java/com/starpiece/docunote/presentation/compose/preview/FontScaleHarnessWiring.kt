package com.starpiece.docunote.presentation.compose.preview

import android.content.res.Configuration
import com.google.common.truth.Truth.assertWithMessage

/**
 * fontScale 토큰(×100 정수)을 [Double] 값에서 파생한다 — test 소스셋의
 * `DesignPreviewFormat.kt` 의 동형 함수(`Double.toFontScaleToken`)는 androidTest 소스셋에서
 * 참조할 수 없어(소스셋 경계 — 공유 배선 전무) 이 androidTest 소스셋 전용 사본을 둔다. 산식
 * 자체(×100 반올림)는 안정된 순수 변환이라 드리프트 게이트 대상이 아니다 — 게이트 대상은
 * [ChromeFontScaleLineCountHarnessTest] 의 `FIXTURE_WIDTH_DP`·`FS_TOKENS`/`FS_VALUES`·
 * `ROW_IDS` 세 값뿐이다(R11).
 */
internal fun Double.toHarnessFsToken(): Int = Math.round(this * 100).toInt()

/**
 * [ChromeFontScaleLineCountHarnessTest] 가 fontScale 주입에 직접 사용한 [Configuration]
 * 객체의 `fontScale` 필드가, 그 계측 지점의 [fsToken] 인자와 같은 지점을 가리키는지 대조한다.
 *
 * 유닛 판(`FontScaleProbeWiring.assertFsTokenMatchesActiveFontScale`)은 Robolectric 전역
 * `ApplicationProvider.getApplicationContext().resources.configuration` 을 읽어 대조하는데,
 * 이 하니스는 `LocalDensity` 를 `CompositionLocalProvider` 로 직접 override 해 fontScale 을
 * 주입하므로 전역 Configuration 은 주입 이전 값(기기 실제 설정)에 그대로 고정된다 — 유닛 판
 * 방식을 그대로 이식하면 전역 상태가 주입과 무관하게 남아 허위 RED(또는 무음 통과)를 낸다.
 * androidTest 판은 하니스가 `createConfigurationContext` 에 넘긴 [Configuration] 객체
 * 자체의 fontScale 필드를 대조해 전역 상태를 참조하지 않는다.
 */
internal fun assertInjectedConfigurationMatchesFsToken(injectedConfiguration: Configuration, fsToken: Int) {
    val activeToken = injectedConfiguration.fontScale.toDouble().toHarnessFsToken()
    assertWithMessage(
        "하니스 fsToken($fsToken) 이 주입 Configuration.fontScale(${injectedConfiguration.fontScale}, " +
            "token=$activeToken) 과 다르다 — 주입 Configuration 구성과 fsToken 인자가 오배선됐다"
    ).that(fsToken).isEqualTo(activeToken)
}
