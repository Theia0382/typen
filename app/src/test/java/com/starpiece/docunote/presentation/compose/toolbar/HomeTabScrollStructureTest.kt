package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [HomeTab] 루트가 세로 스크롤 조상을 갖는지 + 유계 저높이 fixture 에서 말단(텍스트 색상
 * 팔레트 행)까지 스크롤로 실제 도달 가능한지 검증하는 앱 구조 테스트.
 * `DrawTabScrollStructureTest` 의 구조 존재 축을 미러하고, HOME 고유의 도달성 축을 더한다.
 *
 * `verticalScroll` 조상이 있으면 그 조상 노드가 `VerticalScrollAxisRange` semantics 와
 * `ScrollBy` 액션을 노출한다 — 이 두 semantics 의 존재만으로 "스크롤 가능한 조상이 있다"를
 * 판정한다(스크롤 자체의 동작은 Compose foundation 이 보증하므로 재검증 대상이 아니다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class HomeTabScrollStructureTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setHomeTab(modifier: Modifier = Modifier.width(240.dp)) {
        composeRule.setContent {
            DocunoteTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = SimpleTextFormat().fontSize,
                    currentColor = SimpleTextFormat().color,
                    customStartColor = SimpleTextFormat().color,
                    onFormatToggled = { _, _ -> },
                    onFontSizeChanged = {},
                    currentAlignment = TextAlignment.LEFT,
                    currentLineSpacing = 1.0f,
                    onAlignmentChanged = {},
                    onLineSpacingChanged = {},
                    onColorSelected = {},
                    onFocusClaimChanged = {},
                    modifier = modifier
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `HomeTab root exposes vertical scroll ancestor semantics`() {
        setHomeTab()

        val scrollAxisNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        )
        scrollAxisNode.assertExists("HomeTab 트리에 VerticalScrollAxisRange semantics 를 가진 노드가 없다 — verticalScroll 조상 부재")

        // 세로 스크롤 조상의 ScrollBy — 줄 간격 칸(상태 기반 한 줄 칸)도 자기 가로 스크롤의 ScrollBy 를 내므로
        // 세로 축 범위를 함께 가진 노드로 좁힌다
        val scrollByNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        )
        scrollByNode.assertExists("HomeTab 트리에 ScrollBy 액션을 가진 노드가 없다 — verticalScroll 조상 부재")
    }

    /**
     * 도달성 축 — 유계 저높이(`FIXTURE_HEIGHT_DP`) × fs2.0 에서 말단 노드
     * (`paletteTrigger-textColor`, `ColorPaletteSelector.kt:142` — HOME 콘텐츠의 실 말단이며
     * "텍스트 색상" 라벨이 아니다)까지 스크롤로 도달 가능한지를 3단으로 확인한다.
     *
     * `FIXTURE_HEIGHT_DP` 산정: fs2.0 HomeTab 단독(h1280dp, width=240dp) 콘텐츠 전고 실측은
     * 약 470dp([ColorPaletteSelector] 트리거 bottom 454dp + 하단 패딩 16dp) — 470dp 는 DRAW
     * 유래값(체인 ~544dp 압착 재현 창)으로 HOME 에 전용할 수 없으므로 이 실측을 근거로 그보다
     * 명확히 낮은 300dp 를 채택한다(초과분 ~170dp — 2dp 여유였던 DRAW 값의 항진 위험을 회피).
     *
     * ⓞ 활성 `fontScale` 단언 — 메서드 레벨 `@Config(fontScale = 2.0f)` 이 실제로 적용됐는지
     * 먼저 고정한다. 미적용(fs1.0)이어도 fs1.0 HOME 콘텐츠가 이 유계 뷰포트를 여전히 초과해
     * ①②③ 이 전건 통과하므로, 이 단언이 없으면 테스트 이름·fixture 산정 근거가 주장하는
     * fs2.0 이 봉인되지 않은 채 조용히 퇴화한다.
     * ① 스크롤 범위 pre-condition — `VerticalScrollAxisRange.maxValue > 0` 실단언. 스크롤
     * 조상 자체가 없으면 `fetchSemanticsNode()` 가 노드를 찾지 못해 여기서 먼저 실패한다.
     * ② pre-scroll 비표시 단언 — 스크롤 조작 전 말단 노드가 `assertIsNotDisplayed()` 여야
     * 한다(fixture 가 과대하면 여기서 loud RED — 도달성 단언이 항진화하는 것을 막는다).
     * ③ `performScrollTo()` 후 말단 노드가 표시되고 [ToolbarDimens.SwatchTouchSlot](48dp)
     * 이상의 높이를 유지해야 한다 — `assertIsDisplayed()` 단독은 슬롯 붕괴를 못 잡는
     * 부분 실증이라(`DrawTabScrollStructureTest.kt` 변이 실측 근거) 기하 단언을 더한다.
     */
    @Config(fontScale = 2.0f)
    @Test
    fun `HomeTab scroll reaches the trailing text color palette trigger at fs 2_0`() {
        setHomeTab(modifier = Modifier.width(240.dp).height(FIXTURE_HEIGHT_DP))

        assertWithMessage(
            "도달성 축의 활성 fontScale 이 ${EXPECTED_FONT_SCALE} 이 아니다 — " +
                "메서드 레벨 @Config(fontScale) 이 적용되지 않았다"
        ).that(composeRule.density.fontScale).isEqualTo(EXPECTED_FONT_SCALE)

        val scrollAxisNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        )
        val axisRange = scrollAxisNode.fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        assertWithMessage(
            "HOME 유계 fixture(${FIXTURE_HEIGHT_DP.value}dp, fs2.0) 의 스크롤 범위(maxValue)가 " +
                "0 초과가 아니다 — fixture 가 콘텐츠보다 과대해 스크롤이 불필요한 상태다"
        ).that(axisRange.maxValue()).isGreaterThan(0f)

        val trigger = composeRule.onNodeWithTag("paletteTrigger-textColor")
        trigger.assertIsNotDisplayed()

        trigger.performScrollTo()
        trigger.assertIsDisplayed()
        trigger.assertHeightIsAtLeast(TRIGGER_MIN_HEIGHT_DP)
    }

    private companion object {
        /** 도달성 fixture 높이 — Step 1.2 실측(fs2.0 전고 ≈470dp)보다 명확히 낮은 값. */
        private val FIXTURE_HEIGHT_DP = 300.dp

        /** 도달성 축의 메서드 레벨 `@Config(fontScale)` 과 같은 리터럴 — 활성값 봉인용. */
        private const val EXPECTED_FONT_SCALE = 2.0f

        /** `ToolbarDimens.SwatchTouchSlot` 실측 리터럴(48dp) — `ColorPaletteSelectorTest.kt`
         *  에 동일 값이 이미 pin 돼 있다(산식 재유도가 아니라 실측 리터럴 재사용). */
        private val TRIGGER_MIN_HEIGHT_DP = 48.dp
    }
}
