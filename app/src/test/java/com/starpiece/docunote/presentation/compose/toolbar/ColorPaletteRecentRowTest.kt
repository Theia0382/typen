package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 팔레트 팝업의 최근 사용 색 행([RecentColorRow], [ColorPalettePopup] 안 배치) 계약 —
 * [ColorPaletteSelector] 를 통해 실제 열리는 팝업 위에서 표시(0개면 행 없음·순서·표면 제외·
 * 선택 판정·팝업 폭 불변)와 탭 커밋을 검증한다. [visibleRecentSwatches] 자체의 필터 산식은
 * [RecentColorSwatchesTest] 가 담당한다.
 *
 * # 테스트 환경
 *
 * `w1280dp-h800dp-land` qualifiers 로 호스팅한다 — 기본 Robolectric 창 폭은 팝업을 실측보다
 * 좁게 절삭해 폭 오라클(`palettePopup-content`)이 거짓 실패를 낼 수 있다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class ColorPaletteRecentRowTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setSelectorAndOpenPopup(
        palette: List<Int> = PenColors.ALL,
        currentColor: Int = PenColors.BLACK,
        surfaceTag: String = "penColor",
        recentColors: List<Int> = emptyList(),
        customAlpha: Int = 0xFF,
        onColorSelected: (Int) -> Unit = {},
        onRecentColorUsed: (Int) -> Unit = {},
    ) {
        composeRule.setContent {
            DocunoteTheme {
                ColorPaletteSelector(
                    palette = palette,
                    currentColor = currentColor,
                    onColorSelected = onColorSelected,
                    surfaceTag = surfaceTag,
                    recentColors = recentColors,
                    customAlpha = customAlpha,
                    onRecentColorUsed = onRecentColorUsed,
                    modifier = Modifier.width(208.dp)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paletteTrigger-$surfaceTag").performClick()
        composeRule.waitForIdle()
    }

    private fun DpRect.widthDp(): Float = (right - left).value
    private fun DpRect.heightDp(): Float = (bottom - top).value

    private fun recentRowNodesMatcher(): SemanticsMatcher =
        SemanticsMatcher("testTag starts with recentColor-") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("recentColor-") == true
        }

    private fun paletteGridNodesMatcher(): SemanticsMatcher =
        SemanticsMatcher("testTag starts with paletteColor-") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("paletteColor-") == true
        }

    // 사용자 색 6개 — 텍스트·펜·형광펜·선·채우기·이미지 테두리 6표면 팔레트 어느 집합에도 없는
    // RGB 라, 어느 표면 alpha 로 합성해도 표면 팔레트 중복 제외에 걸리지 않는다.
    private val sixArbitraryRecent = listOf(0x1A5E9C, 0x2A9D8F, 0x264653, 0xE9C46A, 0xF4A261, 0xE76F51)

    @Test
    fun `최근 색이 없으면 행도 라벨도 없다`() {
        setSelectorAndOpenPopup(recentColors = emptyList())

        composeRule.onAllNodes(recentRowNodesMatcher()).assertCountEquals(0)
        composeRule.onNodeWithText("최근 사용 색").assertDoesNotExist()
    }

    @Test
    fun `펜 표면 6색은 입력 순서대로 6노드를 낸다`() {
        setSelectorAndOpenPopup(recentColors = sixArbitraryRecent)

        val hexes = sixArbitraryRecent.map { (0xFF000000.toInt() or it).toColorHexTag() }
        hexes.forEach { hex -> composeRule.onNodeWithTag("recentColor-penColor-$hex").assertExists() }
        composeRule.onAllNodes(recentRowNodesMatcher()).assertCountEquals(6)

        val lefts = hexes.map {
            composeRule.onNodeWithTag("recentColor-penColor-$it").getBoundsInRoot().left.value
        }
        // 엄격 증가 — 같은 left 에 겹쳐 쌓인 배치(오름차순 비교가 자명하게 참이 되는 형태)도 RED.
        assertWithMessage("최근 행 노드의 left 좌표가 입력 순서대로 엄격히 증가하지 않는다: $lefts")
            .that(lefts)
            .isInStrictOrder()
    }

    @Test
    fun `표면 팔레트에 이미 있는 합성색은 펜 표면 최근 행에서 빠진다`() {
        // 0x0066CC 는 불투명 합성 시 PenColors.BLUE(0xFF0066CC) 와 같다 — 펜 표면에서 제외.
        setSelectorAndOpenPopup(
            palette = PenColors.ALL,
            surfaceTag = "penColor",
            recentColors = listOf(0x0066CC, 0x1A5E9C),
        )

        composeRule.onAllNodes(recentRowNodesMatcher()).assertCountEquals(1)
        val hex = (0xFF1A5E9C.toInt()).toColorHexTag()
        composeRule.onNodeWithTag("recentColor-penColor-$hex").assertExists()
    }

    @Test
    fun `같은 최근 목록도 텍스트 표면에서는 전건 남는다`() {
        val homePalette = TextColors.palette.flatten().map { it.toArgb() }
        setSelectorAndOpenPopup(
            palette = homePalette,
            surfaceTag = "textColor",
            recentColors = listOf(0x0066CC, 0x1A5E9C),
        )

        composeRule.onAllNodes(recentRowNodesMatcher()).assertCountEquals(2)
    }

    @Test
    fun `최근 행 탭은 색을 커밋하고 최근 색 사용 콜백을 부르며 팝업을 닫는다`() {
        val committed = mutableListOf<Int>()
        val used = mutableListOf<Int>()
        setSelectorAndOpenPopup(
            palette = HighlighterColors.ALL,
            customAlpha = 0x80,
            recentColors = listOf(0x1A5E9C),
            onColorSelected = { committed += it },
            onRecentColorUsed = { used += it },
        )

        val hex = (0x801A5E9C.toInt()).toColorHexTag()
        composeRule.onNodeWithTag("recentColor-penColor-$hex").performClick()
        composeRule.waitForIdle()

        // 탭 1회 = 커밋 1회 + 기록 1회 (합성 ARGB 커밋, RGB 기록).
        assertThat(committed).containsExactly(0x801A5E9C.toInt())
        assertThat(used).containsExactly(0x1A5E9C)
        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
        composeRule.onAllNodes(recentRowNodesMatcher()).assertCountEquals(0)
    }

    /**
     * 4열 그리드와 같은 눌림 붕괴를 검출하려면 전건을 순회해야 한다(마지막 열만 클램프되는
     * 형태는 표본 1개로는 잡히지 않는다 — [ColorPaletteSelectorTest] 의 그리드 판정과 동형).
     */
    @Test
    fun `최근 행 6노드는 전건 36dp 슬롯이다`() {
        setSelectorAndOpenPopup(recentColors = sixArbitraryRecent)

        sixArbitraryRecent.forEachIndexed { i, rgb ->
            val hex = (0xFF000000.toInt() or rgb).toColorHexTag()
            val bounds = composeRule.onNodeWithTag("recentColor-penColor-$hex").getBoundsInRoot()
            assertWithMessage("recent[$i] width").that(bounds.widthDp()).isWithin(0.02f).of(36.0f)
            assertWithMessage("recent[$i] height").that(bounds.heightDp()).isWithin(0.02f).of(36.0f)
        }
    }

    /**
     * 6칸이 팝업 콘텐츠 폭 216dp 안에 들어가는 근거는 슬롯 36dp 에 더해 **간격 0** 이다 — 이웃
     * 슬롯의 left 차가 전건 36dp 여야 한다(간격이 끼면 피치가 36dp 를 넘고, 겹치면 모자란다).
     */
    @Test
    fun `최근 행 6노드는 간격 없이 36dp 피치로 이어진다`() {
        setSelectorAndOpenPopup(recentColors = sixArbitraryRecent)

        val lefts = sixArbitraryRecent.map { rgb ->
            val hex = (0xFF000000.toInt() or rgb).toColorHexTag()
            composeRule.onNodeWithTag("recentColor-penColor-$hex").getBoundsInRoot().left.value
        }
        lefts.zipWithNext().forEachIndexed { i, (left, nextLeft) ->
            assertWithMessage("recent[$i] → recent[${i + 1}] 피치 (lefts=$lefts)")
                .that(nextLeft - left)
                .isWithin(0.02f)
                .of(36.0f)
        }
    }

    private fun assertPopupContentWidth240(recentColors: List<Int>) {
        setSelectorAndOpenPopup(recentColors = recentColors)
        val bounds = composeRule.onNodeWithTag("palettePopup-content").getBoundsInRoot()
        assertWithMessage("최근 색 ${recentColors.size}개에서 palettePopup-content 폭이 240dp 가 아니다")
            .that(bounds.widthDp())
            .isWithin(0.02f)
            .of(240.0f)
    }

    @Test
    fun `팝업 콘텐츠는 최근 색이 없어도 240dp다`() {
        assertPopupContentWidth240(emptyList())
    }

    @Test
    fun `팝업 콘텐츠는 최근 색 4개에서도 240dp다`() {
        assertPopupContentWidth240(sixArbitraryRecent.take(4))
    }

    @Test
    fun `팝업 콘텐츠는 최근 색 5개에서도 240dp다`() {
        assertPopupContentWidth240(sixArbitraryRecent.take(5))
    }

    @Test
    fun `팝업 콘텐츠는 최근 색 6개에서도 240dp다`() {
        assertPopupContentWidth240(sixArbitraryRecent)
    }

    @Test
    fun `최근 행에서 현재색과 합성값이 일치하는 노드만 선택되고 그리드 선택은 없다`() {
        setSelectorAndOpenPopup(
            currentColor = 0xFF1A5E9C.toInt(),
            recentColors = listOf(0x1A5E9C, 0x2A9D8F),
        )

        val hex = (0xFF1A5E9C.toInt()).toColorHexTag()
        composeRule.onAllNodes(hasTestTag("recentColor-penColor-$hex") and isSelected())
            .assertCountEquals(1)
        composeRule.onAllNodes(paletteGridNodesMatcher() and isSelected()).assertCountEquals(0)
    }

    @Test
    fun `최근 색이 있어도 그리드 노드 수는 팔레트 크기와 같다`() {
        setSelectorAndOpenPopup(palette = PenColors.ALL, recentColors = sixArbitraryRecent)

        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(PenColors.ALL.size)
    }

    @Test
    fun `최근 색이 하나 이상이면 최근 사용 색 라벨이 나타난다`() {
        setSelectorAndOpenPopup(recentColors = listOf(0x1A5E9C))

        composeRule.onNodeWithText("최근 사용 색").assertExists()
    }
}
