package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ColorPaletteSelector] 인라인 계약분 (Stage 3) + 팝업 계약분(Stage 4 확장 — 그리드·
 * 프리셋 탭 commit/dismiss). 커스텀 피커(Hue/SV/HEX) 자체 계약은 [HsvColorFieldTest] 가
 * 별도로 담당한다.
 *
 * 계약 항목: 4슬롯 48dp bounds · `Arrangement.SpaceEvenly` · `presetIndices` 3색 선택
 * (기본 `[0,1,2]`, HOME `[0,4,8]`) · 선택 `==` 판정 · 태그 체계(`colorButton-`/
 * `colorSwatchVisual-`/`paletteTrigger-`/`paletteColor-`) · 시각 원 36dp bounds · CD 이름 ·
 * 프리셋 서로소 · 팝업 open/dismiss · 그리드 노드 수·48dp 슬롯 · 프리셋 탭 commit+dismiss.
 *
 * # guard-first RED (Stage 3 Step1 / Stage 4 Step1)
 *
 * [ColorPaletteSelector] 가 빈 스텁(아무 노드도 emit 하지 않음)인 시점에 본 스위트를 실행하면
 * `onNodeWithTag(...).assertExists()`/`getBoundsInRoot()` 전건이 노드 부재로 **단언 실패**
 * (RED) 한다 — 컴파일은 성공한다(스텁 시그니처가 이미 최종 계약과 동일하므로). Stage 4 확장분은
 * [ColorPalettePopup] 이 빈 스텁인 시점에 동일하게 단언 실패로 RED 를 관측한다.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33], qualifiers = "w1280dp-h800dp-land")`
 * + `DocunoteTheme`. 실사용 배치와 동일한 208dp 콘텐츠 폭(240dp 패널 − 2×16dp padding) 으로
 * 단독 호스팅한다(선례 `InsertTabSliderCommitTest.kt:104-110` 의 240dp 전체-패널 호스팅과
 * 달리, 본 컴포넌트는 패널 내부 콘텐츠 폭 자체가 계약이라 208dp 를 직접 부여한다).
 *
 * @see ColorPaletteSelector
 * @see ColorButton
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class ColorPaletteSelectorTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setSelector(
        palette: List<Int> = PenColors.ALL,
        currentColor: Int = PenColors.BLACK,
        surfaceTag: String = "penColor",
        presetIndices: List<Int> = listOf(0, 1, 2),
        onColorSelected: (Int) -> Unit = {},
    ) {
        composeRule.setContent {
            DocunoteTheme {
                ColorPaletteSelector(
                    palette = palette,
                    currentColor = currentColor,
                    onColorSelected = onColorSelected,
                    surfaceTag = surfaceTag,
                    presetIndices = presetIndices,
                    modifier = Modifier.width(208.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun DpRect.widthDp(): Float = (right - left).value
    private fun DpRect.heightDp(): Float = (bottom - top).value

    /**
     * 4슬롯(프리셋 3 + 트리거) 이 48dp 폭 균일 + `Arrangement.SpaceEvenly` 손계산
     * (n=4, gap=(208−4×48)/5=3.2dp) 과 일치한다 — 4번째 슬롯 우측단이 정확히 208dp
     * (콘텐츠 우측 경계) 에 닿는다.
     */
    @Test
    fun `인라인 4슬롯은 48dp SpaceEvenly로 배치된다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK)

        val hexes = listOf(
            PenColors.BLACK.toColorHexTag(),
            PenColors.BLUE.toColorHexTag(),
            PenColors.RED.toColorHexTag(),
        )
        val expectedLefts = listOf(3.2f, 54.4f, 105.6f)
        hexes.forEachIndexed { i, hex ->
            val bounds = composeRule.onNodeWithTag("colorButton-$hex").getBoundsInRoot()
            assertWithMessage("preset[$i] width").that(bounds.widthDp()).isWithin(0.02f).of(48.0f)
            assertWithMessage("preset[$i] left").that(bounds.left.value).isWithin(1.0f).of(expectedLefts[i])
        }

        val triggerBounds = composeRule.onNodeWithTag("paletteTrigger-penColor").getBoundsInRoot()
        assertWithMessage("trigger width").that(triggerBounds.widthDp()).isWithin(0.02f).of(48.0f)
        assertWithMessage("trigger left").that(triggerBounds.left.value).isWithin(1.0f).of(156.8f)
    }

    @Test
    fun `기본 presetIndices는 palette 선두 3색을 인라인 노출한다`() {
        setSelector(palette = PenColors.ALL, presetIndices = listOf(0, 1, 2))

        composeRule.onNodeWithTag("colorButton-${PenColors.BLACK.toColorHexTag()}").assertExists()
        composeRule.onNodeWithTag("colorButton-${PenColors.BLUE.toColorHexTag()}").assertExists()
        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").assertExists()
    }

    /** HOME 만 `[0,4,8]` — `TextColors.palette.flatten()` 의 각 행 대표색(검정·빨강·파랑). */
    @Test
    fun `HOME presetIndices 0,4,8은 검정 빨강 파랑을 인라인 노출한다`() {
        val homePalette = TextColors.palette.flatten().map { it.toArgb() }
        setSelector(
            palette = homePalette,
            currentColor = TextColors.Black.toArgb(),
            surfaceTag = "textColor",
            presetIndices = listOf(0, 4, 8),
        )

        composeRule.onNodeWithTag("colorButton-${TextColors.Black.toArgb().toColorHexTag()}").assertExists()
        composeRule.onNodeWithTag("colorButton-${TextColors.Red.toArgb().toColorHexTag()}").assertExists()
        composeRule.onNodeWithTag("colorButton-${TextColors.Blue.toArgb().toColorHexTag()}").assertExists()
    }

    @Test
    fun `선택 판정은 currentColor와 정확 일치다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLUE)

        composeRule.onAllNodes(hasTestTag("colorButton-${PenColors.BLUE.toColorHexTag()}") and isSelected())
            .assertCountEquals(1)
        composeRule.onAllNodes(hasTestTag("colorButton-${PenColors.BLACK.toColorHexTag()}") and isSelected())
            .assertCountEquals(0)
    }

    @Test
    fun `프리셋 밖 현재색이면 인라인 스와치 전건 비선택이다`() {
        // presetIndices 기본 [0,1,2] = BLACK/BLUE/RED — PURPLE(인덱스 4)은 밖이다.
        setSelector(palette = PenColors.ALL, currentColor = PenColors.PURPLE)

        listOf(PenColors.BLACK, PenColors.BLUE, PenColors.RED).forEach { color ->
            composeRule.onAllNodes(hasTestTag("colorButton-${color.toColorHexTag()}") and isSelected())
                .assertCountEquals(0)
        }
    }

    /**
     * 시각 원은 슬롯과 별도 태그(`colorSwatchVisual-`)의 36dp 비-selectable 자식 노드다.
     *
     * 슬롯 노드가 `selectable`(mergeDescendants=true) 이라 병합 트리에서는 자식의 고유
     * testTag 가 부모 testTag 에 흡수돼 조회되지 않는다 — `useUnmergedTree = true` 로
     * 조회한다 (선례 `ChromeFontScaleLineCountProbeTest.kt:96`).
     */
    @Test
    fun `시각 원은 36dp bounds를 갖는 별도 태그 노드다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK)

        val visualBounds = composeRule
            .onNodeWithTag("colorSwatchVisual-${PenColors.BLUE.toColorHexTag()}", useUnmergedTree = true)
            .getBoundsInRoot()

        assertWithMessage("visual width").that(visualBounds.widthDp()).isWithin(0.02f).of(36.0f)
        assertWithMessage("visual height").that(visualBounds.heightDp()).isWithin(0.02f).of(36.0f)
    }

    /** 트리거는 색-파생이 아닌 의미 태그(`paletteTrigger-{surfaceTag}`) + 고정 CD 를 갖는다. */
    @Test
    fun `트리거는 서프페이스 태그와 CD를 갖는다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK, surfaceTag = "penColor")

        composeRule.onNodeWithTag("paletteTrigger-penColor")
            .assertExists()
            .assert(hasContentDescription("전체 색상 팔레트 열기"))
    }

    /** 스와치 슬롯 노드의 CD 는 [ColorNames] 파생 한국어 이름이다 (P15). */
    @Test
    fun `스와치는 ColorNames로 파생된 CD를 갖는다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK)

        composeRule.onNodeWithTag("colorButton-${PenColors.BLACK.toColorHexTag()}")
            .assert(hasContentDescription("검정"))
    }

    /**
     * 동시 표시되는 두 팔레트(INSERT 선/채우기)의 인라인 프리셋(선두 3색)은 서로소다 (P18) —
     * `paletteColor-`/`colorButton-` 동일 hex 중복 태그로 테스트 lookup 이 파손되지 않는다는
     * 상호배타 계약의 도메인 명문화.
     */
    @Test
    fun `LINE과 FILL 프리셋 선두 3색은 서로소다`() {
        val linePreset = ShapeColors.LINE_PALETTE.take(3).toSet()
        val fillPreset = ShapeColors.FILL_PALETTE.take(3).toSet()

        assertThat(linePreset.intersect(fillPreset)).isEmpty()
    }

    // ===== Stage 4 — 팝업 계약 =====

    /** `paletteColor-` 접두 노드 전건 매처(그리드 스와치) — 색마다 hex 접미가 달라 exact 태그 매칭이 불가하다. */
    private fun paletteGridNodesMatcher(): SemanticsMatcher =
        SemanticsMatcher("testTag starts with paletteColor-") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("paletteColor-") == true
        }

    /** 트리거 클릭은 팝업을 열어 팔레트 전체 크기만큼의 `paletteColor-` 그리드 노드를 노출한다. */
    @Test
    fun `트리거 클릭은 팝업을 열어 그리드 노드를 노출한다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK, surfaceTag = "penColor")

        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(PenColors.ALL.size)
    }

    /** 트리거 재클릭(토글)은 열린 팝업을 닫는다 — `expanded` 내부 상태 왕복. */
    @Test
    fun `트리거 재클릭은 팝업을 닫는다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK, surfaceTag = "penColor")

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(PenColors.ALL.size)

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
    }

    /** 팝업 그리드 스와치는 인라인 스와치와 동일하게 48dp 터치 슬롯이다(D11=A 공통). */
    @Test
    fun `팝업 그리드 스와치는 48dp 슬롯이다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK, surfaceTag = "penColor")

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()

        val bounds = composeRule
            .onNodeWithTag("paletteColor-${PenColors.BLACK.toColorHexTag()}")
            .getBoundsInRoot()
        assertWithMessage("grid swatch width").that(bounds.widthDp()).isWithin(0.02f).of(48.0f)
    }

    /**
     * 그리드 프리셋 탭은 그 색으로 [onColorSelected] 1회 commit 하고 팝업을 닫는다(1탭 커밋 —
     * P13). 프리셋 밖 색(PURPLE, presetIndices 기본 `[0,1,2]` 밖)으로 검증해 인라인 스와치와의
     * 혼선 없음을 함께 확인한다.
     */
    @Test
    fun `팝업 그리드 탭은 색을 커밋하고 팝업을 닫는다`() {
        var committed: Int? = null
        setSelector(
            palette = PenColors.ALL,
            currentColor = PenColors.BLACK,
            surfaceTag = "penColor",
            onColorSelected = { committed = it },
        )

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("paletteColor-${PenColors.PURPLE.toColorHexTag()}").performClick()
        composeRule.waitForIdle()

        assertThat(committed).isEqualTo(PenColors.PURPLE)
        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
    }
}
