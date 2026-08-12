package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * [DrawTab] 루트가 세로 스크롤 조상을 갖는지 + 펜 타입 4종의 낭독 명칭이 실노드에 살아
 * 있는지 검증하는 앱 구조 테스트 (D7 / D4=A).
 *
 * INSERT([InsertTab])·LAYOUT([LayoutTab]) 은 이미 `verticalScroll` 을 가져 좁은 패널 높이에서도
 * 콘텐츠 전량이 스크롤로 도달 가능하나, DRAW 만 없어 HIGHLIGHTER + 두께 조절 + Stylus 토글
 * 조합에서 콘텐츠가 잘리는 overflow 결함이 있다(1차 조사 470dp 관측 지점). `verticalScroll`
 * 조상이 있으면 그 조상 노드가 `VerticalScrollAxisRange` semantics 와 `ScrollBy` 액션을
 * 노출한다 — 이 두 semantics 의 존재만으로 "스크롤 가능한 조상이 있다"를 판정한다(스크롤
 * 자체의 동작은 Compose foundation 이 보증하므로 재검증 대상이 아니다).
 *
 * 채널(preview 테스트·게이트) 밖의 **앱 구조 테스트**다 — D150=B 순증 금지 규율과 무관하다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class DrawTabScrollStructureTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setDrawTab() {
        composeRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.HandwritingInput,
                    currentPenConfig = PenConfig.highlighter(),
                    fingerAsPenEnabled = true,
                    onInputModeChanged = {},
                    onPenConfigChanged = {},
                    onFingerAsPenEnabledChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `DrawTab root exposes vertical scroll ancestor semantics`() {
        setDrawTab()

        val scrollAxisNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        )
        scrollAxisNode.assertExists("DrawTab 트리에 VerticalScrollAxisRange semantics 를 가진 노드가 없다 — verticalScroll 조상 부재")

        val scrollByNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        )
        scrollByNode.assertExists("DrawTab 트리에 ScrollBy 액션을 가진 노드가 없다 — verticalScroll 조상 부재")
    }

    /**
     * 펜 타입 Segmented 는 D4=A 로 텍스트 라벨을 잃었다 — 이제 contentDescription 이 유일한
     * 낭독 신호이므로, 4종 명칭의 실노드 실재를 직접 단언한다(문자열이 누락·오기되어도
     * 기하 pin 은 전건 GREEN 이라 이 축이 없으면 무검출이다).
     *
     * # 두 단언의 검출력 등급 (변이 실측으로 구분)
     *
     * - `assertExists` — **실증됨**. CD 문자열이 소실·오기되면 즉시 RED.
     * - `assertIsDisplayed` — **부분 실증**. 병합 트리 매치라 이 단언이 보는 노드는 아이콘이
     *   아니라 세그먼트 버튼(병합 부모)이다. 세그먼트 행 전체가 붕괴·화면 밖으로 밀리는
     *   조합은 잡지만, **아이콘 슬롯만 붕괴하는 결함은 잡지 못한다** — 아이콘 슬롯을 0dp 로
     *   변이시킨 실험에서 이 테스트는 전건 GREEN 이었다(실측).
     *
     * 아이콘 슬롯만 붕괴하는 결함은 아래 `pen type icons fill the 18dp slot and sit at the
     * segment center` 테스트가 비병합 트리(`useUnmergedTree = true`)로 직접 잡는다. (이 KDoc 은
     * 한때 "정상 코드에서도 비병합 아이콘 노드가 `size=0x0` 으로 보고돼 상시 RED 라 채택 불가
     * — 아이콘의 실 렌더 여부는 실기기 목시가 유일한 근거" 라고 적고 있었다. 그 관측은
     * `label = {}` 시절의 것이며, 그 0x0 은 하니스 한계가 아니라 결함 자체의 증상이었다 —
     * 라벨 슬롯이 비면 `IntrinsicSize.Min` 이 0 으로 붕괴해 아이콘 높이 제약이 0 이 된다.)
     *
     * 아이콘 실측 폭 불일치로 인한 유휴 미수렴(`AppNotIdleException`)은 이 단언이 아니라
     * `setContent`+`waitForIdle()` 이 먼저 잡는다 — `DrawTab.kt` `PenTypeSegmentedIcon`
     * KDoc 의 고정폭 래핑 근거 참고.
     */
    @Test
    fun `pen type segments keep their spoken names after label removal`() {
        setDrawTab()

        PEN_TYPE_NAMES.forEach { name ->
            composeRule.onNodeWithContentDescription(name)
                .assertExists("펜 타입 세그먼트의 contentDescription \"$name\" 이 실노드에 없다 — 라벨 삭제 후 낭독 신호 소실")
                .assertIsDisplayed()
        }
    }

    /**
     * 펜 타입 아이콘의 **실노드 기하**를 비병합 트리로 직접 겨눈다 — 이 이슈에서 두 커밋과
     * 실기기 스크린샷을 소모한 "아이콘 미렌더" 계열의 유일한 자동 재발 방지선이다.
     *
     * # 두 축
     *
     * - **슬롯 수납** — 아이콘 노드가 [SEGMENTED_ICON_SIZE_DP] 를 폭·높이 모두 채우는지 본다.
     *   `label` 슬롯을 다시 비우면(`label = {}`) material3 의 `IntrinsicSize.Min` 이 0 으로
     *   붕괴해 아이콘 높이 제약이 0 이 되고, 이 단언이 높이 0 을 잡는다(정정 전 변이 실측 —
     *   `label = {}` 로 되돌리면 `Height = 0.0.dp` 로 RED).
     * - **중앙 정렬** — 아이콘 노드 중심 x 가 세그먼트(병합 부모) 중심 x 와 [CENTER_TOLERANCE_DP]
     *   안에서 일치하는지 본다. 좌측 치우침 보정값(`DrawTab.kt` `SegmentedIconVisualCenteringOffset`,
     *   4dp)은 material3 private 상수 `IconSpacing`(8dp)의 손전사 복제라, 라이브러리가 그 값을
     *   바꾸거나 보정을 지우면 이 단언이 기하로 잡는다(보정 제거 변이 실측 — 4dp 이탈로 RED).
     *
     * 기대값은 실코드 상수를 재참조하지 않고 실측 리터럴을 쓴다 — 산식을 되풀이하면 산식이
     * 틀렸을 때 함께 틀린다.
     */
    @Test
    fun `pen type icons fill the 18dp slot and sit at the segment center`() {
        setDrawTab()

        PEN_TYPE_NAMES.forEach { name ->
            val icon = composeRule.onNodeWithContentDescription(name, useUnmergedTree = true)
            icon.assertWidthIsAtLeast(SEGMENTED_ICON_SIZE_DP)
            icon.assertHeightIsAtLeast(SEGMENTED_ICON_SIZE_DP)

            val iconCenterX = icon.fetchSemanticsNode().boundsInRoot.center.x
            val segmentCenterX = composeRule.onNodeWithContentDescription(name)
                .fetchSemanticsNode().boundsInRoot.center.x
            val gapDp = with(composeRule.density) { abs(iconCenterX - segmentCenterX).toDp() }

            assertWithMessage(
                "\"$name\" 아이콘 중심이 세그먼트 중심에서 ${gapDp.value}dp 벗어났다 — " +
                    "IconSpacing 좌측 치우침 보정이 어긋났다"
            ).that(gapDp.value).isAtMost(CENTER_TOLERANCE_DP.value)
        }
    }

    private companion object {
        private val PEN_TYPE_NAMES = listOf("일반 펜", "압력 펜", "형광펜", "지우개")

        /** `SegmentedButtonDefaults.IconSize` 실측(18dp) — 아이콘 슬롯 한 변. */
        private val SEGMENTED_ICON_SIZE_DP = 18.dp

        /** 병합 부모/비병합 자식 경계 반올림 여유 — 실측 최대 이탈 0.5dp. */
        private val CENTER_TOLERANCE_DP = 1.dp
    }
}
