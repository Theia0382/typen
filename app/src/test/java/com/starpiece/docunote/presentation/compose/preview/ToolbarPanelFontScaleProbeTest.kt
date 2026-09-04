package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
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
 * 9단계에서 TabRow 탭 노드 bounds(행 높이) 를 실측한다.
 *
 * 탭이 텍스트 라벨(`Tab(text = …)`)에서 아이콘 전용(`Tab(icon = …)`, D5=A1)으로 전환된
 * 이후의 실측표다 — 아이콘 탭은 텍스트 wrap 대상이 없으므로 이 클래스는 더 이상 라벨
 * wrap 을 판정하지 않는다(구 판정 축 P2 는 대상 소멸로 제거). 남은 판정 축은 탭 행 높이
 * 회귀 감지(P1 계열) 하나다.
 *
 * # 실측표 (9단계, 240dp fixture, `w1280dp-h1280dp-land` / sdk 33)
 *
 * | fontScale | 탭 행 높이(px) |
 * |---|---|
 * | 0.8 | 48.0 |
 * | 0.9 | 48.0 |
 * | 1.0 (기본) | 48.0 |
 * | 1.08 | 48.0 |
 * | 1.15 | 48.0 |
 * | 1.3 | 48.0 |
 * | 1.5 | 50.0 |
 * | 1.7 | 53.0 |
 * | 2.0 | 58.0 |
 *
 * 기본점(1.0) 행 높이 48.0px 는 `TabKt.SmallTabHeight`(48dp) 와 정확히 일치한다 — 아이콘
 * 전용 탭은 텍스트 shadow 메트릭 팽창(구 텍스트 탭의 56.0dp 기준, `CD6`/`CD8` 과 동형이던
 * 원인)을 더 이상 겪지 않는다.
 *
 * 다만 행 높이가 fontScale 전 구간에서 완전히 고정은 아니다 — fontScale 1.3 까지는 48.0
 * 균일이지만 1.5 이상에서 완만히 성장한다(50.0→53.0→58.0). 아이콘 자체는 dp 고정 크기라
 * fontScale 에 연동하지 않으므로, 이 잔여 성장은 M3 `Tab` 내부의 접근성 관련 측정(터치
 * 타깃 확장 등)이 fontScale 을 참조하는 것으로 추정된다(실기기 증명이 아니라 이 환경 실
 * 노드 기준선의 회귀 감지가 이 pin 의 목적이다).
 *
 * # 판정 지위 — 회귀 기준선, 높이 권한 없음
 *
 * 탭 밴드 높이의 확정 권한은 결정론 기하 엔진([DesignPreviewGeometryEngineGenerator])
 * 단독이다. 이 클래스의 관측은 이 환경 기준선의 회귀 감지 지위만 갖는다 — 아이콘 탭이
 * 다시 텍스트 탭으로 되돌아가거나 밴드 패딩이 바뀌면 9 pin 전건이 RED 가 되는 것이 잔여
 * 감지력의 전부다(이전의 라벨 wrap 판별 축은 판별 대상 자체가 소멸해 커버리지가 줄었다).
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
                    onTabSelected = {},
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
     * 아이콘 전용 탭(D5=A1)은 텍스트 라벨을 갖지 않으므로 contentDescription 이 유일한 낭독
     * 신호다 — 4종 명칭을 `Role.Tab` 실노드 순서대로 단언한다. 밴드 높이 9 pin 은 문자열
     * 누락·오기를 전혀 감지하지 못하므로 이 축이 없으면 접근성 계약이 무가드로 남는다.
     */
    @Test
    fun F13_iconTabsExposeSpokenNamesInOrder() {
        hostToolbarPanel()

        val descriptions = composeTestRule.onAllNodes(tabRoleMatcher)
            .fetchSemanticsNodes()
            .map { it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() }

        assertWithMessage("아이콘 탭의 contentDescription 이 4종 명칭과 순서대로 일치하지 않는다")
            .that(descriptions)
            .containsExactly("홈", "그리기", "삽입", "레이아웃")
            .inOrder()
    }

    private fun probe(fsToken: Int, expectedRowHeightPx: Float) {
        assertFsTokenMatchesActiveFontScale(fsToken)
        hostToolbarPanel()

        assertWithMessage("탭 밴드 행 높이 실측이 pin 과 상이하다(아이콘 탭 밴드 성장 회귀 감지)")
            .that(measureTabRowHeightPx())
            .isWithin(0.1f)
            .of(expectedRowHeightPx)
    }

    @Config(fontScale = 0.8f)
    @Test
    fun F12_fontScale080_tabBandRowHeightBaseline() = probe(fsToken = 80, expectedRowHeightPx = 48.0f)

    @Config(fontScale = 0.9f)
    @Test
    fun F12_fontScale090_tabBandRowHeightBaseline() = probe(fsToken = 90, expectedRowHeightPx = 48.0f)

    @Config(fontScale = 1.0f)
    @Test
    fun F12_fontScale100_tabBandRowHeightBaseline() = probe(fsToken = 100, expectedRowHeightPx = 48.0f)

    @Config(fontScale = 1.08f)
    @Test
    fun F12_fontScale108_tabBandRowHeightBaseline() = probe(fsToken = 108, expectedRowHeightPx = 48.0f)

    @Config(fontScale = 1.15f)
    @Test
    fun F12_fontScale115_tabBandRowHeightBaseline() = probe(fsToken = 115, expectedRowHeightPx = 48.0f)

    @Config(fontScale = 1.3f)
    @Test
    fun F12_fontScale130_tabBandRowHeightBaseline() = probe(fsToken = 130, expectedRowHeightPx = 48.0f)

    @Config(fontScale = 1.5f)
    @Test
    fun F12_fontScale150_tabBandRowHeightBaseline() = probe(fsToken = 150, expectedRowHeightPx = 50.0f)

    @Config(fontScale = 1.7f)
    @Test
    fun F12_fontScale170_tabBandRowHeightBaseline() = probe(fsToken = 170, expectedRowHeightPx = 53.0f)

    @Config(fontScale = 2.0f)
    @Test
    fun F12_fontScale200_tabBandRowHeightBaseline() = probe(fsToken = 200, expectedRowHeightPx = 58.0f)
}
