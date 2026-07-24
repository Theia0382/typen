package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarRenderingState
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F-12 fontScale probe — 실 [ToolbarPanel] 을 240dp fixture 로 호스팅(호스팅 선례
 * `InsertTabSliderCommitTest.kt:104-110`, 클래스·환경 셋업 선례
 * `ChromeControlDimensionParityTest.kt:109-114`)해 메서드 단위 `@Config(fontScale=…)`
 * 9단계에서 TabRow 탭 노드 bounds·라벨 wrap·fontScale 전파(P1) 를 실측한다. 이 클래스는
 * **게이트가 아니라 실측 기준선**이다 — 탭 밴드 기하 파급의 경로(α/β) 1차 분기 조건을
 * 제공하되, 경로 확정 권한은 아래 "경로 판정" 절의 규율을 따른다.
 *
 * # 실측표 (9단계, 240dp fixture, `w1280dp-h1280dp-land` / sdk 33)
 *
 * | fontScale | 탭 행 높이(px) | HOME/DRAW/INSERT/LAYOUT lineCount |
 * |---|---|---|
 * | 0.8 | 52.0 | 1/1/1/1 |
 * | 0.9 | 54.0 | 1/1/1/1 |
 * | 1.0 (기본) | 56.0 | 1/1/1/1 |
 * | 1.08 | 57.0 | 1/1/1/1 |
 * | 1.15 | 58.0 | 1/1/1/1 |
 * | 1.3 | 59.0 | 1/1/1/1 |
 * | 1.5 | 62.0 | 1/1/1/1 |
 * | 1.7 | 64.0 | 1/1/1/1 |
 * | 2.0 | 72.0 | 1/1/1/1 |
 *
 * 기본점(1.0) 행 높이 56.0dp 는 `TabKt.SmallTabHeight`(48dp) 보다 크다 — `CD6`/`CD8`
 * (드롭다운 68dp vs 토큰 56dp, 메뉴 52dp vs 토큰 48dp)와 동형의 Robolectric 텍스트 shadow
 * 메트릭 팽창이 원인으로 추정된다(실기기 증명이 아니라 현재 실 노드 기준선의 회귀 감지가
 * 이 pin 의 목적이다). "M3 Tab 은 text-only 시 고정 높이(48dp)" 가설(probe 이전 유력
 * 가설)은 이 실측으로 기각된다 — 행 높이는 고정이 아니라 fontScale 에 연동해 완만히
 * 성장한다.
 *
 * # P1 — fontScale 전파 판정: 성립
 *
 * 탭 행 높이가 fontScale 에 따라 단조 증가(52.0→72.0px)하고, 구간별 증분이 균일하지
 * 않다(비선형 — 최대 단일 증분 +8px 는 최상단 구간 1.7→2.0 에서 나타난다). 이 성장은
 * Compose 텍스트 측정에 fontScale 이 실제 전파됨을 실증한다. P1 은 탭 라벨 텍스트 노드가
 * 아니라 `Role.Tab` 행 높이(boundsInRoot)로 전파를 **대리 측정**한다 — 행 높이가
 * min-height(48dp)를 초과해 fontScale 연동 성장하는 것 자체가 텍스트 측정 전파의 직접
 * 증거다. [F12_p1_fontScale200RowHeightExceedsFontScale100Baseline] 이 P1 의
 * 판정 기준("2.0 에서 행 높이 > 1.0 기준")을 직접 명제로 남긴다. R10(P1 실패
 * 시 강등 경로)은 이 Stage 에서 발동하지 않는다.
 *
 * # P2 — 라벨 wrap 판정: 9단계 전 구간 wrap 미관측
 *
 * `SemanticsActions.GetTextLayoutResult` 액션을 직접 호출해 얻은 실 `TextLayoutResult`
 * 의 `lineCount` 가 HOME/DRAW/INSERT/LAYOUT 4개 라벨 모두, 9단계 전 구간(0.8~2.0)에서
 * 예외 없이 1 이다 — 탭 라벨 중 가장 긴 "INSERT"/"LAYOUT" 도 fontScale=2.0(60dp 슬롯
 * 대비 가장 큰 라벨 폭 요구) 에서 wrap 되지 않는다. 사용자 실기기 관측(G5 — fs=1.15 에서
 * INSERT/LAYOUT 2줄, Investigation §2.4-(i))과 상이한 결과다. 이는 새 결함이 아니라
 * 문서화된 한계의 재확인이다 — Robolectric 텍스트 wrap 메트릭은 실 디바이스와 다를 수
 * 있음이 이미 알려져 있다(선례 `ChromeControlDimensionParityTest.kt` KDoc "대상 축에서
 * 제외된 것" — "Segmented 내부 텍스트 줄바꿈").
 *
 * # 경로 판정 (Planning §2.4/§6.2 판정 권한 규율)
 *
 * 탭 행 높이의 성장(52→72px)은 P1 신호(전파 확인)이지 β 를 트리거하는 신호가 아니다 —
 * 경로 β 의 구제책은 "toolbar 계열 스테이지 내부 밴드 마크업의 **wrap-기하** 변형 emit"
 * (§2.4)으로 명시적으로 wrap 현상에 결부되어 있는데, 이 실측에서 wrap 은 전 구간(9단계)
 * 미관측이다(P2 negative) — β 를 에스컬레이션할 근거가 없다. 단, Robolectric 은 α 를
 * **종결**할 권한이 없다(wrap 부재가 Robolectric 고유의 텍스트 메트릭 한계일 가능성을
 * 이 실측만으로는 배제할 수 없다) — 이 Stage 의 판정은 **경로 α, 잠정(provisional)** 이다.
 * 최종 종결은 Verification 의 **M-b 실기기 대조**(fs=1.15 실기기 탭 2줄 vs 프리뷰 표시
 * 대조, blocking — 행 높이 성장 실증 시 NEEDS_WORK → 경로 β 이행)에 종속한다. 디바이스
 * 진실은 이 probe 가 아니라 C6 실기기 anchor 다 — 이 클래스의 관측은 회귀 기준선 지위까지만
 * 가지며 경로 브랜치를 최종 종결할 권한이 없다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + 클래스 레벨 `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h1280dp-land")`(폭·높이 확대 선례 — `ChromeControlDimensionParityTest`
 * 와 동형, 창 예산 부족으로 인한 잘못된 코어스 방지) + 메서드 레벨 `@Config(fontScale = …)`
 * 오버라이드(Robolectric 은 메서드 레벨 `@Config` 미지정 필드를 클래스 레벨 값으로 상속한다).
 * `ToolbarPanel` 은 `Modifier.width(240.dp)` 로 단독 호스팅해 240dp 폭 fixture 를 강제한다
 * (호스팅 선례 `InsertTabSliderCommitTest.kt:104-110`; `ChromeControlDimensionParityTest.kt`
 * 는 :109-114 가 클래스·`@Config` 환경 셋업 선례이고 각 탭의 `width(240.dp)` 호스팅 자체는
 * :132/:149/:165 다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class ToolbarPanelFontScaleProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun hostToolbarPanel() {
        composeTestRule.setContent {
            DocunoteTheme {
                ToolbarPanel(
                    formattingState = FormattingViewState(),
                    renderingState = ToolbarRenderingState(),
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = PenConfig.default(),
                    onFormatChanged = {},
                    onFontSizeChanged = {},
                    onAlignmentChanged = {},
                    onColorSelected = {},
                    onInputModeChanged = {},
                    onPenConfigChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private val tabRoleMatcher = SemanticsMatcher("Role is Tab") {
        it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }

    /** 탭 행 높이(px) — `Role.Tab` 노드 4개(HOME/DRAW/INSERT/LAYOUT) bounds 의 최댓값. */
    private fun measureTabRowHeightPx(): Float {
        val tabs = composeTestRule.onAllNodes(tabRoleMatcher).fetchSemanticsNodes()
        assertWithMessage("Role.Tab 노드 수(HOME/DRAW/INSERT/LAYOUT=4)가 예상과 다르다")
            .that(tabs.size)
            .isEqualTo(4)
        return tabs.maxOf { it.boundsInRoot.height }
    }

    /**
     * [text] 라벨 노드의 실제 렌더 줄 수 — `GetTextLayoutResult` 액션을 직접 호출한
     * 실 [TextLayoutResult] 에서 얻는다(P2 wrap 판정 오라클, bounds 폭/높이 간접 추론이
     * 아니라 실 텍스트 레이아웃 결과 직접 조회).
     */
    private fun measureLineCount(text: String): Int {
        val node = composeTestRule.onNodeWithText(text).fetchSemanticsNode()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("\"$text\" 라벨 노드에 GetTextLayoutResult 액션이 없다")
        val results = mutableListOf<TextLayoutResult>()
        action.action?.invoke(results)
        return results.first().lineCount
    }

    private fun probe(expectedRowHeightPx: Float) {
        hostToolbarPanel()

        assertWithMessage("탭 행 높이 실측이 pin 과 상이하다(P1 전파 회귀 감지)")
            .that(measureTabRowHeightPx())
            .isWithin(0.1f)
            .of(expectedRowHeightPx)

        listOf("HOME", "DRAW", "INSERT", "LAYOUT").forEach { label ->
            assertWithMessage("\"$label\" 라벨 lineCount 가 1 이 아니다(P2 wrap 관측 — 경로 재판정 필요)")
                .that(measureLineCount(label))
                .isEqualTo(1)
        }
    }

    @Config(fontScale = 0.8f)
    @Test
    fun F12_fontScale080_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 52.0f)

    @Config(fontScale = 0.9f)
    @Test
    fun F12_fontScale090_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 54.0f)

    @Config(fontScale = 1.0f)
    @Test
    fun F12_fontScale100_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 56.0f)

    @Config(fontScale = 1.08f)
    @Test
    fun F12_fontScale108_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 57.0f)

    @Config(fontScale = 1.15f)
    @Test
    fun F12_fontScale115_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 58.0f)

    @Config(fontScale = 1.3f)
    @Test
    fun F12_fontScale130_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 59.0f)

    @Config(fontScale = 1.5f)
    @Test
    fun F12_fontScale150_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 62.0f)

    @Config(fontScale = 1.7f)
    @Test
    fun F12_fontScale170_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 64.0f)

    @Config(fontScale = 2.0f)
    @Test
    fun F12_fontScale200_tabRowHeightAndLabelWrapBaseline() = probe(expectedRowHeightPx = 72.0f)

    /**
     * P1 명시 단언 — fontScale=2.0 탭 행 높이가 fontScale=1.0 기준(56.0px,
     * [F12_fontScale100_tabRowHeightAndLabelWrapBaseline] pin)보다 크다는 §2.4 의 P1
     * 정의("예: 2.0 에서 탭 라벨 텍스트 노드 높이 > 1.0 기준")를 직접 명제로 남긴다. 위
     * 9개 개별 pin 이 이미 단조 증가를 실증하지만, 이 테스트는 그 판정 기준 자체를
     * 독립적으로 재확인한다.
     */
    @Config(fontScale = 2.0f)
    @Test
    fun F12_p1_fontScale200RowHeightExceedsFontScale100Baseline() {
        hostToolbarPanel()

        assertWithMessage("fontScale=2.0 탭 행 높이가 1.0 기준(56.0px) 을 초과하지 않는다 — P1 전파 실패")
            .that(measureTabRowHeightPx())
            .isGreaterThan(56.0f)
    }
}
