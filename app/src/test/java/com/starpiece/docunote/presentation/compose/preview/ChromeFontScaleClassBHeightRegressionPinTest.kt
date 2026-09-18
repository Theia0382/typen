package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.HomeTab
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * EN-2 (부분) — 계급 B(단일줄 lineHeight 성장, singleLine 클램프) 대표 행의 실 노드 h(fs)
 * 곡선 회귀 pin.
 *
 * 대표 행: HOME 폰트 크기 드롭다운(`FontSizeDropdown` 의 `OutlinedTextField`, RT-9 —
 * `ChromeControlDimensionParityTest.kt:332-354` CD6/F-3 이 fs=1.0 기준 68.0dp 를 이미
 * 실노드로 확정한 그 필드). 계급 B 는 해석 산식(`max(토큰, lineHeight(fs)+패딩)`)으로
 * 무실측 산출이 원칙이나, 그 해석 모델을 이 환경 실 노드로 봉인하려는 실측의 결과는 아래와
 * 같이 **모델 불성립**이다 — 그래서 이 클래스는 해석 모델 delta parity 가 아니라 실 노드
 * 곡선 자체를 pin 한다(클래스명이 그 실 지위다).
 *
 * # 실측 결과 — 단순 가산 델타 모델은 성립하지 않는다 (정직한 한계, 4번째 사례)
 *
 * bodyLarge lineHeight(24sp) 는 fs=0.8→2.0 구간에서 19.2dp→36.0dp 로 16.8dp 증가하지만,
 * 실 필드 높이는 68.0dp(0.8~1.15 구간 고정) → 67.0dp(1.3~1.5, **오히려 감소**) → 70.0dp
 * (1.7) → 74.0dp(2.0) 로 단 6.0dp 만 증가하며 구간 대부분 정체·비단조다. 즉 이 필드의
 * Robolectric box 높이는 값 텍스트의 명목 lineHeight 에 가산적으로 연동하지 않는다 —
 * `ChromeControlDimensionParityTest` 가 이미 문서화한 "Robolectric 절대값 편차"(F-2/F-3/F-4/
 * F-11, `:71-76`)의 네 번째 사례다.
 *
 * 따라서 이 표는 "해석 모델 예측치와의 델타 대조"가 아니라(그 모델이 이 필드의 실측 곡선을
 * 재현하지 못함이 이 실측으로 확인됨), **실 노드 h(fs) 곡선 자체를 9단계 전수 회귀 pin**
 * 으로 봉인한다 — `CD5`/`CD6` 와 동형의 지위("실기기 진실 증명이 아니라 현재 실 노드
 * 기준선의 회귀 감지", `ChromeControlDimensionParityTest.kt:336-339`). 이 곡선에서 이탈하면
 * (이 환경의 필드 높이 계산 방식이 바뀐 신호) 계급 B 해석 모델의 재검토가 필요하다는 뜻이다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + 클래스 레벨 `@Config(qualifiers = "w1280dp-h1280dp-land")` +
 * 메서드 레벨 `@Config(fontScale = …)` 9단계. [HomeTab] 단독 호스팅(호스팅 선례
 * `ChromeControlDimensionParityTest.kt:118-137`), 필드 매치는 CD6 와 동일한 `EditableText`
 * semantics 매처(readOnly 필드라 `hasSetTextAction()` 미매치, `:332-339`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class ChromeFontScaleClassBHeightRegressionPinTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun hostHomeTab() {
        composeTestRule.setContent {
            DocunoteTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = SimpleTextFormat().fontSize,
                    currentFormat = SimpleTextFormat(),
                    onFormatChanged = {},
                    onFontSizeChanged = {},
                    onAlignmentChanged = {},
                    onColorSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun measureDropdownHeightDp(): Float {
        val editableTextMatcher = SemanticsMatcher("EditableText 보유") {
            it.config.contains(SemanticsProperties.EditableText)
        }
        return composeTestRule.onNode(editableTextMatcher).getBoundsInRoot().height.value
    }

    private fun probe(fsToken: Int, expectedHeightDp: Float) {
        assertFsTokenMatchesActiveFontScale(fsToken)
        hostHomeTab()
        assertWithMessage(
            "HOME 폰트 크기 드롭다운 높이(fs=$fsToken)가 실측 회귀 기준선과 다르다 " +
                "— 계급 B 해석 모델 재봉인 필요 신호일 수 있다"
        )
            .that(measureDropdownHeightDp())
            .isWithin(0.02f)
            .of(expectedHeightDp)
    }

    @Config(fontScale = 0.8f)
    @Test
    fun fontSizeDropdown_fontScale080_heightMatchesRealNodeBaseline() = probe(80, 68.0f)

    @Config(fontScale = 0.9f)
    @Test
    fun fontSizeDropdown_fontScale090_heightMatchesRealNodeBaseline() = probe(90, 68.0f)

    @Config(fontScale = 1.0f)
    @Test
    fun fontSizeDropdown_fontScale100_heightMatchesRealNodeBaseline() = probe(100, 68.0f)

    @Config(fontScale = 1.08f)
    @Test
    fun fontSizeDropdown_fontScale108_heightMatchesRealNodeBaseline() = probe(108, 68.0f)

    @Config(fontScale = 1.15f)
    @Test
    fun fontSizeDropdown_fontScale115_heightMatchesRealNodeBaseline() = probe(115, 68.0f)

    @Config(fontScale = 1.3f)
    @Test
    fun fontSizeDropdown_fontScale130_heightMatchesRealNodeBaseline() = probe(130, 67.0f)

    @Config(fontScale = 1.5f)
    @Test
    fun fontSizeDropdown_fontScale150_heightMatchesRealNodeBaseline() = probe(150, 67.0f)

    @Config(fontScale = 1.7f)
    @Test
    fun fontSizeDropdown_fontScale170_heightMatchesRealNodeBaseline() = probe(170, 70.0f)

    @Config(fontScale = 2.0f)
    @Test
    fun fontSizeDropdown_fontScale200_heightMatchesRealNodeBaseline() = probe(200, 74.0f)
}
