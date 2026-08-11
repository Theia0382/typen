package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.runner.RunWith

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
     * 비병합 트리(`useUnmergedTree = true`)로 아이콘 노드를 직접 겨누는 방안은 채택하지
     * 않았다. 이 하니스에서는 **정상 코드(18dp)에서도** 아이콘 노드가 `size=0x0`,
     * `boundsInRoot=Rect(0,0,0,0)` 로 보고돼(실측 — 같은 트리의 스와치 `Box(36.dp)` 는
     * 36×36 로 정상 보고) 상시 RED 가 되기 때문이다. 즉 **아이콘의 실 렌더 여부는 이
     * 자동 층에 검출력이 없고 실기기 목시가 유일한 근거다.**
     *
     * 아이콘 실측 폭 불일치로 인한 유휴 미수렴(`AppNotIdleException`)은 이 단언이 아니라
     * `setContent`+`waitForIdle()` 이 먼저 잡는다 — `DrawTab.kt` `PenTypeSegmentedIcon`
     * KDoc 의 고정폭 래핑 근거 참고.
     */
    @Test
    fun `pen type segments keep their spoken names after label removal`() {
        setDrawTab()

        listOf("일반 펜", "압력 펜", "형광펜", "지우개").forEach { name ->
            composeRule.onNodeWithContentDescription(name)
                .assertExists("펜 타입 세그먼트의 contentDescription \"$name\" 이 실노드에 없다 — 라벨 삭제 후 낭독 신호 소실")
                .assertIsDisplayed()
        }
    }
}
