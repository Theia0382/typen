package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.DrawTab
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stage 33 pre-probe — Stage 34 의 전수 실측표(D67·D73) 착수 전에 계급 A wrap onset 실측
 * 자체가 이 Robolectric 환경에서 성립 가능한지 선확정한다. 세 축을 독립적으로 실증한다.
 *
 * # ① 어절(다어절) wrap 재현성 — 결과: **미재현**
 *
 * [ToolbarPanelFontScaleProbeTest] 의 P2 는 탭 라벨("INSERT"/"LAYOUT" 등 **공백 없는 단일
 * 영단어**)가 fontScale 2.0 까지도 Robolectric 에서 wrap 되지 않음을 실증했다 — 실기기(G5)와
 * 상이하다. 이 Stage 는 그 결과가 "단일 영단어(grapheme 절단 요구)에 국한된 미재현"인지,
 * 아니면 "Robolectric 은 width 기반 자동 wrap 자체를 계산하지 않는다"는 더 넓은 결론인지
 * 공백으로 구분된 다어절 한국어 텍스트(스위치 설명문)로 별도 확인한다.
 *
 * [automaticWrapNotReproducedAtNarrowWidth60dp]/[automaticWrapNotReproducedAtNarrowWidth20dp]
 * 는 subtitle 문자열("활성화 시 화면 터치로 손글씨 입력", 공백 5개·어절 6개)을 프로덕션
 * 서브타이틀 폭(148dp — `DesignPreviewChromeMockupGenerator.kt:1176`
 * `CONTENT_WIDTH_DP(208) - SWITCH_TRACK_WIDTH_DP(52) - SWITCH_TEXT_TRACK_GAP_DP(8)`)보다
 * 뚜렷이 좁은 60dp·20dp fixture 로 호스팅한다. **실측: 60dp·20dp 모두 `lineCount == 1`,
 * `TextLayoutResult.size`(박스 자체)는 매 폭에서 지정값과 정확히 일치하지만 높이는 35(px,
 * 단일 줄 높이)로 고정 — wrap 이 전혀 계산되지 않는다.** 20dp 는 19자 문자열 중 단 한 글자도
 * 들어갈 수 없는 극단폭이라 "충분히 좁지 않아서"라는 반론이 성립하지 않는다.
 *
 * [explicitNewlineProducesMultiLineLayout] 은 이 미재현이 `GetTextLayoutResult` 액션 자체의
 * 결함이 아님을 대조 확인하는 통제 실험이다 — 명시적 개행(`\n`)을 넣은 문자열은 (폭 제약 없이도)
 * `lineCount == 2` 와 줄 수만큼 커진 박스 높이를 정확히 보고한다. 즉 **측정 메커니즘은 건전하고,
 * 결여된 것은 오직 "폭 제약에 따른 자동 wrap 계산"**이다.
 *
 * **결론: 미재현이 RT-1(단일 영단어 grapheme 절단)에 국한되지 않고, 공백 어절 경계 wrap 을
 * 포함해 width 기반 자동 wrap 전반으로 일반화된다.** D67=A ③("미재현 시 해당 셀은 DEVICE
 * 원천으로 전환")에 따라 이 Stage 가 실증한 셀(스위치 설명문 부류)도 DEVICE 대상이다 —
 * Stage 34 가 전제하는 "계급 A 다어절 행은 ROBOLECTRIC 표로 성립"이라는 가정이 이 실측으로
 * 반증된다(아래 ③ 표). 이는 Stage 33 pre-probe 본연의 목적(Stage 34 착수 전 실측표 성립성
 * 선확정)이 정확히 의도한 유형의 발견이며, Stage 34 착수 전 사용자·Planning 재확인이
 * 필요하다(Stage Worklog "다음 단계 권고" 절 참고).
 *
 * # ② fs=1.0 기준선 lineCount pin
 *
 * 목업 생성기의 switchRow KDoc(`DesignPreviewChromeMockupGenerator.kt:1167-1170`)은
 * "타이틀/서브타이틀은 bodyMedium(lineHeight 20)/bodySmall(lineHeight 16) **2줄** 텍스트
 * 블록"(제목 1줄 + 설명 1줄)을 전제로 `rowHeight`(Section 0 = 52.0dp)를 산정한다. 이 전제는
 * 지금까지 코드 주석으로만 존재했고 오라클로 검증된 적이 없다. [pinFontScale100BaselineLineCounts]
 * 가 실 [DrawTab] Section 0(손글씨 입력 모드)을 프로덕션 폭(240dp, `@Config` 미지정 —
 * fontScale 기본값 1.0)으로 호스팅해 제목/설명 각 lineCount 를 처음으로 오라클화한다. ①의
 * 미재현 발견을 감안하면 이 pin 은 "이 폭에서 실제로 wrap 이 필요 없다"는 사실(fs=1.0 은
 * 설계상 1+1줄로 수렴 — 실기기와도 일치하는 base case)의 회귀 감지 값이지, fs 증가에 따른
 * 성장을 Robolectric 으로 검출할 수 있다는 근거는 아니다(그 근거는 ①에서 반증됨).
 *
 * # ③ DEVICE 전환 목록 (D67=A ③, 이 Stage 로 확정)
 *
 * | 셀 | 재현 여부 | provenance |
 * |---|---|---|
 * | switchRow subtitle 류(다어절, 어절 wrap) | **미재현**(① 실측 — 60dp·20dp 전부 lineCount 고정 1) | **DEVICE** — Stage 34 ROBOLECTRIC 표 편입 불가 |
 * | RT-1(탭 행, 공백 없는 단일 영단어, grapheme 절단) | 미재현(`ToolbarPanelFontScaleProbeTest` P2 — 9단계 전 구간) | **DEVICE**(Investigation·Planning §1.2.2 에서 이미 확정 — 이 Stage 는 별개 경로로 동일 결론 재확인) |
 *
 * 두 셀 그룹 모두 이 Stage 종료 시점에 DEVICE 원천이다 — 다어절 여부는 재현성을 가르지
 * 못했다(① 결론). Stage 34 가 계급 A 다어절 행(스위치·라벨 등)에 대해 ROBOLECTRIC lineCount(fs)
 * 표를 세우려면, 이 결과를 반영해 대상 범위를 재조정(사실상 계급 A 전반 DEVICE 편입)해야
 * 정직한 표가 된다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h1280dp-land")` — 폭·높이 확대 선례
 * (`ChromeControlDimensionParityTest`/`ToolbarPanelFontScaleProbeTest` 동형). ①은 독립
 * `Text` 컴포저블을 좁은 폭으로 단독 호스팅하는 최소 fixture — 프로덕션 컴포저블 결합 없이
 * wrap 재현성 자체만 격리 실증한다(spike 류 최소 fixture 관례와 동형, 프로덕션 `DrawTab`
 * 을 극단 좁은 폭으로 호스팅하면 `SingleChoiceSegmentedButtonRow` 측 측정이 병적으로
 * 장시간(2분 타임아웃 초과) 소요되어 fixture 로 부적합함을 사전 확인했다). ②는 실 [DrawTab] 을
 * `Modifier.width(240.dp)` 로 단독 호스팅한다(호스팅 선례
 * `ChromeControlDimensionParityTest.kt:139-154`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class SwitchRowWrapPreProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val subtitleText = "활성화 시 화면 터치로 손글씨 입력"
    private val titleText = "손글씨 입력 모드"

    private fun textLayoutResultOf(text: String): TextLayoutResult {
        val node = composeTestRule.onNodeWithText(text).fetchSemanticsNode()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("\"$text\" 텍스트 노드에 GetTextLayoutResult 액션이 없다")
        val results = mutableListOf<TextLayoutResult>()
        action.action?.invoke(results)
        return results.first()
    }

    private fun hostSubtitle(widthDp: Int) {
        composeTestRule.setContent {
            DocunoteTheme {
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.width(widthDp.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * ① 미재현 실측 — 60dp(프로덕션 148dp 대비 뚜렷이 좁음)에서도 subtitle 이 wrap 되지
     * 않는다. lineCount 가 1 로 고정되는 현재 상태 자체를 오라클로 pin 한다(회귀 감지 —
     * 향후 이 값이 실제로 커진다면 이 환경의 wrap 계산 능력이 개선된 신호다).
     */
    @Test
    fun automaticWrapNotReproducedAtNarrowWidth60dp() {
        hostSubtitle(widthDp = 60)
        val layout = textLayoutResultOf(subtitleText)

        assertWithMessage(
            "60dp 폭 subtitle lineCount 가 1 이 아니다 — 이 pin 은 현재 미재현 상태 자체를 " +
                "고정한다. 값이 바뀌면 아래 KDoc ①의 결론(width 기반 자동 wrap 전면 미재현)을 재검토하라"
        )
            .that(layout.lineCount)
            .isEqualTo(1)
    }

    /** ① 미재현 실측 — 19자 문자열 중 한 글자도 들어갈 수 없는 극단폭(20dp)에서도 동일하다. */
    @Test
    fun automaticWrapNotReproducedAtNarrowWidth20dp() {
        hostSubtitle(widthDp = 20)
        val layout = textLayoutResultOf(subtitleText)

        assertWithMessage(
            "20dp 극단폭 subtitle lineCount 가 1 이 아니다 — \"충분히 좁지 않아서\" 라는 " +
                "반론이 성립하지 않는 폭에서도 미재현이 pin 되어야 한다"
        )
            .that(layout.lineCount)
            .isEqualTo(1)
    }

    /**
     * ① 대조 통제 실험 — 명시적 개행은 (폭 제약 없이) `lineCount == 2` 를 정확히 보고한다.
     * `GetTextLayoutResult` 측정 메커니즘 자체는 건전하며, 결여된 것은 폭 기반 자동 wrap
     * 계산뿐임을 격리한다.
     */
    @Test
    fun explicitNewlineProducesMultiLineLayout() {
        val oneLineText = "단일 줄"
        val twoLineText = "첫째 줄\n둘째 줄"
        composeTestRule.setContent {
            DocunoteTheme {
                Text(
                    text = oneLineText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.width(300.dp)
                )
                Text(
                    text = twoLineText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.width(300.dp)
                )
            }
        }
        composeTestRule.waitForIdle()

        val oneLineLayout = textLayoutResultOf(oneLineText)
        val twoLineLayout = textLayoutResultOf(twoLineText)

        assertWithMessage(
            "명시적 개행 문자열의 lineCount 가 2 가 아니다 — GetTextLayoutResult 측정 " +
                "메커니즘 자체의 건전성 통제 실험이 실패했다"
        )
            .that(twoLineLayout.lineCount)
            .isEqualTo(2)

        assertWithMessage(
            "2줄 박스 높이(${twoLineLayout.size.height})가 1줄 높이(${oneLineLayout.size.height})보다 크지 않다 " +
                "— 실제 레이아웃 성장이 반영되지 않았다"
        )
            .that(twoLineLayout.size.height)
            .isGreaterThan(oneLineLayout.size.height)
    }

    /**
     * ② fs=1.0 기준선 pin — 실 [DrawTab] Section 0 을 240dp 프로덕션 폭으로 호스팅해
     * 제목/설명 각 lineCount 가 목업 KDoc 전제(각 1줄)와 일치하는지 처음으로 오라클화한다.
     */
    @Test
    fun pinFontScale100BaselineLineCounts() {
        composeTestRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.HandwritingInput,
                    currentPenConfig = PenConfig.default(),
                    fingerAsPenEnabled = true,
                    onInputModeChanged = {},
                    onPenConfigChanged = {},
                    onFingerAsPenEnabledChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()

        assertWithMessage("\"$titleText\" 제목 lineCount 가 목업 전제(1줄)와 다르다")
            .that(textLayoutResultOf(titleText).lineCount)
            .isEqualTo(1)

        assertWithMessage("\"$subtitleText\" 설명 lineCount 가 목업 전제(1줄)와 다르다")
            .that(textLayoutResultOf(subtitleText).lineCount)
            .isEqualTo(1)
    }
}
