package com.starpiece.docunote.presentation.compose.preview

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage

/**
 * `@Config(fontScale = ...)` 로 설정한 실 Robolectric `Configuration.fontScale` 이, 그 테스트
 * 메서드가 probe 함수에 별도 인자로 넘기는 [fsToken] 정수와 실제로 같은 지점을 가리키는지
 * 교차 확인한다.
 *
 * `@Config` 애노테이션 리터럴과 `fsToken` 함수 인자는 서로 독립적으로 손전사된 표기다 —
 * `ChromeFontScaleClassBHeightRegressionPinTest`/`ChromeFontScaleLineCountProbeTest`/
 * `ToolbarPanelFontScaleProbeTest` 의 9단계 fontScale 메서드마다 두 표기가 각각 따로 적혀
 * 있어, 복사-붙여넣기 오배선(예: `@Config(fontScale = 1.08f)` 메서드에 `fsToken=100` 을
 * 전달)이 나면 그 지점의 표·pin 대조는 엉뚱한 fontScale 에서 실행되고도 조용히 통과한다 —
 * 이 단언이 그 배선을 봉인한다.
 */
internal fun assertFsTokenMatchesActiveFontScale(fsToken: Int) {
    val activeFontScale = ApplicationProvider.getApplicationContext<android.content.Context>()
        .resources.configuration.fontScale.toDouble()
    val activeToken = activeFontScale.toFontScaleToken()
    assertWithMessage(
        "probe 인자 fsToken($fsToken) 이 실제 활성 Configuration.fontScale($activeFontScale, " +
            "token=$activeToken) 과 다르다 — @Config(fontScale=...) 와 fsToken 인자가 오배선됐다"
    ).that(fsToken).isEqualTo(activeToken)
}
