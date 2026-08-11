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
 * **게이트가 아니라 실측 기준선**이다 — 이 환경의 탭 행 높이·wrap 거동을 회귀 감지 값으로
 * pin 할 뿐, 탭 밴드 높이의 확정 권한은 갖지 않는다(아래 "판정 지위" 절).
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
 * 판정 기준("2.0 에서 행 높이 > 1.0 기준")을 직접 명제로 남긴다. P1 실패 시의 강등
 * 경로는 발동하지 않았다(전파 성립).
 *
 * # P2 — 라벨 wrap 판정: 9단계 전 구간 wrap 미관측
 *
 * `SemanticsActions.GetTextLayoutResult` 액션을 직접 호출해 얻은 실 `TextLayoutResult`
 * 의 `lineCount` 가 HOME/DRAW/INSERT/LAYOUT 4개 라벨 모두, 9단계 전 구간(0.8~2.0)에서
 * 예외 없이 1 이다 — 탭 라벨 중 가장 긴 "INSERT"/"LAYOUT" 도 fontScale=2.0(60dp 슬롯
 * 대비 가장 큰 라벨 폭 요구) 에서 wrap 되지 않는다. 사용자 실기기 관측(G5 — fs=1.15 에서
 * INSERT/LAYOUT 2줄)과 상이한 결과다. 이는 새 결함이 아니라
 * 문서화된 한계의 재확인이다 — Robolectric 텍스트 wrap 메트릭은 실 디바이스와 다를 수
 * 있음이 이미 알려져 있다(선례 `ChromeControlDimensionParityTest.kt` KDoc "대상 축에서
 * 제외된 것" — "Segmented 내부 텍스트 줄바꿈").
 *
 * # 판정 지위 — 회귀 기준선, 높이 권한 없음
 *
 * 이 실측의 wrap 미관측(P2 negative)은 Robolectric 텍스트 메트릭의 구조적 한계와 정합하는
 * 관측이지 실기기 wrap 부재의 증명이 아니다 — 실기기 관측(fs>=1.15 에서 INSERT/LAYOUT 2줄)이
 * [ChromeFontScaleLineCounts] 의 `tabs.insert`/`tabs.layout` `DEVICE_OBSERVED` 셀에 이미
 * 반영되어 있다.
 * 탭 밴드 높이의 확정 권한은 그 실측표를 소비하는 결정론 기하 엔진
 * ([DesignPreviewGeometryEngineGenerator]) 단독이고, `.chrome-tab` 의 `overflow-wrap:anywhere`
 * (경로 α)는 시각 배치 전용이다. 이 클래스의 관측은 이 환경 기준선의 회귀 감지 지위만 갖고,
 * 디바이스 진실은 실기기 anchor(C6)가 쥔다 — 표의 DEVICE 셀은 screencap 직접 판독 또는
 * 계측 하니스 산출로 확정되며, 후속 정정이 생기면 표(단일 SSoT)만 patch 하면 되고 이 probe 는
 * 무관하게 유지된다.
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
                    onFocusClaimChanged = {},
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

    private fun probe(fsToken: Int, expectedRowHeightPx: Float) {
        assertFsTokenMatchesActiveFontScale(fsToken)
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
    fun F12_fontScale080_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 80, expectedRowHeightPx = 52.0f)

    @Config(fontScale = 0.9f)
    @Test
    fun F12_fontScale090_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 90, expectedRowHeightPx = 54.0f)

    @Config(fontScale = 1.0f)
    @Test
    fun F12_fontScale100_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 100, expectedRowHeightPx = 56.0f)

    @Config(fontScale = 1.08f)
    @Test
    fun F12_fontScale108_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 108, expectedRowHeightPx = 57.0f)

    @Config(fontScale = 1.15f)
    @Test
    fun F12_fontScale115_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 115, expectedRowHeightPx = 58.0f)

    @Config(fontScale = 1.3f)
    @Test
    fun F12_fontScale130_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 130, expectedRowHeightPx = 59.0f)

    @Config(fontScale = 1.5f)
    @Test
    fun F12_fontScale150_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 150, expectedRowHeightPx = 62.0f)

    @Config(fontScale = 1.7f)
    @Test
    fun F12_fontScale170_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 170, expectedRowHeightPx = 64.0f)

    @Config(fontScale = 2.0f)
    @Test
    fun F12_fontScale200_tabRowHeightAndLabelWrapBaseline() = probe(fsToken = 200, expectedRowHeightPx = 72.0f)

    /**
     * P1 명시 단언 — fontScale=2.0 탭 행 높이가 fontScale=1.0 기준(56.0px,
     * [F12_fontScale100_tabRowHeightAndLabelWrapBaseline] pin)보다 크다는 P1
     * 정의("예: 2.0 에서 탭 라벨 텍스트 노드 높이 > 1.0 기준")를 직접 명제로 남긴다. 위
     * 9개 개별 pin 이 이미 단조 증가를 실증하지만, 이 테스트는 그 판정 기준 자체를
     * 독립적으로 재확인한다.
     */
    @Config(fontScale = 2.0f)
    @Test
    fun F12_p1_fontScale200RowHeightExceedsFontScale100Baseline() {
        assertFsTokenMatchesActiveFontScale(fsToken = 200)
        hostToolbarPanel()

        assertWithMessage("fontScale=2.0 탭 행 높이가 1.0 기준(56.0px) 을 초과하지 않는다 — P1 전파 실패")
            .that(measureTabRowHeightPx())
            .isGreaterThan(56.0f)
    }
}
