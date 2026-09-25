package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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
 * [ColorPaletteSelector] 인라인 계약 + 그리드 카드 계약(그리드·프리셋 탭 commit/dismiss) +
 * 커스텀 색 편집 카드([CustomColorPickerPopup]) 열기/닫기·커밋·모달 창 claim 계약. 커스텀 피커
 * 필드(Hue/SV/HEX) 자체 계약은 [HsvColorFieldTest] 가 별도로 담당한다.
 *
 * 계약 항목: 4슬롯 48dp bounds · `Arrangement.SpaceEvenly` · `presetIndices` 3색 선택
 * (기본 `[0,1,2]`, HOME `[0,4,8]`) · 선택 `==` 판정 · 태그 체계([SwatchTagScheme] 슬롯·시각
 * 접두 쌍 + `paletteTrigger-`/`paletteTriggerVisual-`) · 시각 원 36dp bounds · CD 이름 ·
 * 프리셋 서로소 · 모달 창 열기/닫기(카드 밖 탭) · 그리드 노드 수·**전건** 48dp 슬롯 · 프리셋 탭
 * commit+dismiss · 체크 tint 합성 판정 · 편집 카드 열기/닫기(기본 접힘) · 두 카드 240dp 폭과
 * 편집 카드 내부 216dp 채움 · HEX 커밋의 `customAlpha` 합성과 카드 유지 · 창 claim 이벤트 발화
 * 순서.
 *
 * # guard-first RED
 *
 * [ColorPaletteSelector] 가 빈 스텁(아무 노드도 emit 하지 않음)인 시점에 본 스위트를 실행하면
 * `onNodeWithTag(...).assertExists()`/`getBoundsInRoot()` 전건이 노드 부재로 **단언 실패**
 * (RED) 한다 — 컴파일은 성공한다(스텁 시그니처가 이미 최종 계약과 동일하므로).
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
        onFocusClaimChanged: (Boolean) -> Unit = {},
    ) {
        composeRule.setContent {
            DocunoteTheme {
                ColorPaletteSelector(
                    palette = palette,
                    currentColor = currentColor,
                    onColorSelected = onColorSelected,
                    surfaceTag = surfaceTag,
                    presetIndices = presetIndices,
                    onFocusClaimChanged = onFocusClaimChanged,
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

    /**
     * `presetIndices` 필터링을 양방향으로 봉인한다 — 선두 3색 존재 + **밖의 2색 부재**.
     * 존재 단언만 두면 팔레트 전량(5색)을 인라인에 쏟아부어도 통과한다.
     */
    @Test
    fun `기본 presetIndices는 palette 선두 3색만 인라인 노출한다`() {
        setSelector(palette = PenColors.ALL, presetIndices = listOf(0, 1, 2))

        composeRule.onNodeWithTag("colorButton-${PenColors.BLACK.toColorHexTag()}").assertExists()
        composeRule.onNodeWithTag("colorButton-${PenColors.BLUE.toColorHexTag()}").assertExists()
        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").assertExists()

        composeRule.onNodeWithTag("colorButton-${PenColors.GREEN.toColorHexTag()}").assertDoesNotExist()
        composeRule.onNodeWithTag("colorButton-${PenColors.PURPLE.toColorHexTag()}").assertDoesNotExist()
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

    /**
     * 계수 0 단언만 두면 컴포넌트가 아무 노드도 emit 하지 않아도 통과한다(vacuous) — 3슬롯
     * 실재를 먼저 단언한 뒤 그 중 선택 상태가 0 임을 확인한다.
     */
    @Test
    fun `프리셋 밖 현재색이면 인라인 스와치 전건 비선택이다`() {
        // presetIndices 기본 [0,1,2] = BLACK/BLUE/RED — PURPLE(인덱스 4)은 밖이다.
        setSelector(palette = PenColors.ALL, currentColor = PenColors.PURPLE)

        listOf(PenColors.BLACK, PenColors.BLUE, PenColors.RED).forEach { color ->
            composeRule.onNodeWithTag("colorButton-${color.toColorHexTag()}").assertExists()
            composeRule.onAllNodes(hasTestTag("colorButton-${color.toColorHexTag()}") and isSelected())
                .assertCountEquals(0)
        }
    }

    /**
     * 시각 원은 슬롯과 별도 태그([SwatchTagScheme.INLINE] 의 `colorSwatchVisual-`)의 36dp
     * 비-selectable 자식 노드다.
     *
     * 슬롯 노드가 `selectable`(mergeDescendants=true) 이라 병합 트리에서는 자식의 고유
     * testTag 가 부모 testTag 에 흡수돼 조회되지 않는다 — `useUnmergedTree = true` 로
     * 조회한다 (선례 `ChromeFontScaleLineCountProbeTest.kt:96`).
     *
     * 조회 색을 **현재색(BLACK)** 으로 잡는다 — 트리거가 현재색 원을 함께 그리므로, 트리거
     * 시각 원이 색-파생 태그를 쓰면 이 조회가 2노드로 파손된다. 트리거는 표면 단위 의미
     * 태그(`paletteTriggerVisual-`)를 쓰므로 단일 조회가 성립한다.
     */
    @Test
    fun `시각 원은 36dp bounds를 갖는 별도 태그 노드다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK)

        val visualBounds = composeRule
            .onNodeWithTag("colorSwatchVisual-${PenColors.BLACK.toColorHexTag()}", useUnmergedTree = true)
            .getBoundsInRoot()

        assertWithMessage("visual width").that(visualBounds.widthDp()).isWithin(0.02f).of(36.0f)
        assertWithMessage("visual height").that(visualBounds.heightDp()).isWithin(0.02f).of(36.0f)

        composeRule.onNodeWithTag("paletteTriggerVisual-penColor", useUnmergedTree = true)
            .assertExists()
    }

    /**
     * 팝업이 열려 인라인·그리드·트리거가 동시 표시된 상태에서도 시각 원 태그가 색-파생
     * 중복을 만들지 않는다 ([SwatchTagScheme] 계약) — 슬롯 접두만 갈라 두고 시각 접두를
     * 공유하면 이 조회가 "found 2" 로 파손된다.
     */
    @Test
    fun `팝업 개방 중에도 시각 원 태그는 표면별로 유일하다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK, surfaceTag = "penColor")

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()

        val hex = PenColors.BLACK.toColorHexTag()
        composeRule.onNodeWithTag("colorSwatchVisual-$hex", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("paletteColorVisual-$hex", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("paletteTriggerVisual-penColor", useUnmergedTree = true).assertExists()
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

    // ===== 체크 아이콘 tint — alpha 합성 기준 판정 (P14-a) =====

    /**
     * 반투명 색은 **합성 후** 밝기로 판정해야 한다. alpha 를 무시한 판정(`Color(color)
     * .luminance()`)은 alpha 채널을 버리고 raw RGB 만으로 밝기를 재는데, 이는 실배경 합성
     * 결과와 값이 갈릴 수 있다.
     *
     * `HighlighterColors.ORANGE`(0x80FF8000, 반투명 주황)가 실 팔레트에서 **유일하게** 두
     * 판정이 갈리는 색이다(alpha-blind 판정 White → 합성 후 판정 Black) — 이 명제가 회귀
     * 가드의 실질 판별력을 담당한다. `0x80FFFF00`(반투명 노랑)·`0xFF000000`(불투명 검정)·
     * `0xFFFFFFFF`(불투명 흰색)은 두 판정이 동일하게 나오는 대조군이다(노랑은 alpha-blind
     * 판정도 Black — alpha 를 버려도 우연히 같은 결론에 도달하므로 이 세 값만으로는 판정
     * 로직 교체를 검출하지 못한다).
     */
    @Test
    fun `체크 tint는 White 합성 후 밝기로 판정한다`() {
        assertWithMessage("반투명 주황 — alpha-blind 판정(White)과 합성 후 판정(Black)이 갈리는 판별 케이스")
            .that(swatchCheckTint(HighlighterColors.ORANGE)).isEqualTo(Color.Black)
        assertWithMessage("반투명 노랑 — 두 판정 모두 Black인 대조군")
            .that(swatchCheckTint(0x80FFFF00.toInt())).isEqualTo(Color.Black)
        assertWithMessage("불투명 검정 — 합성 항등")
            .that(swatchCheckTint(0xFF000000.toInt())).isEqualTo(Color.White)
        assertWithMessage("불투명 흰색 — 합성 항등")
            .that(swatchCheckTint(0xFFFFFFFF.toInt())).isEqualTo(Color.Black)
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

    /**
     * 카드 밖(scrim) 한 점을 실 터치로 누르면 그리드 팝업이 닫히고 창도 사라진다 — 열린 동안
     * 트리거는 scrim 아래라 실기기에서 도달할 수 없으므로, 트리거 재클릭이 아니라 카드 밖 탭으로
     * 닫는다.
     */
    @Test
    fun `카드 밖 탭은 그리드 팝업을 닫는다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK, surfaceTag = "penColor")

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(PenColors.ALL.size)

        composeRule.tapPaletteScrimOutsideCard()
        composeRule.waitForIdle()
        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
        composeRule.onAllNodes(isRoot()).assertCountEquals(1)
    }

    /**
     * 팝업 그리드 스와치는 인라인 스와치와 동일하게 48dp 터치 슬롯이다(D11=A 공통).
     *
     * **전건 순회**로 단언한다 — 4열 그리드에서 폭 예산이 모자라면 `Row` 측정이 앞선 자식과
     * 간격을 차감해 나가므로 **마지막 열만** 클램프된다. 행0 col0 표본 1개만 보는 오라클은
     * 그 붕괴를 통과시킨다(팔레트 4색 이상 전건이 영향 범위). 폭·높이를 함께 봐야 눌림이
     * 원 → 타원으로 변형되는 것까지 잡힌다.
     */
    @Test
    fun `팝업 그리드 스와치는 전건 48dp 슬롯이다`() {
        setSelector(palette = PenColors.ALL, currentColor = PenColors.BLACK, surfaceTag = "penColor")

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()

        PenColors.ALL.forEachIndexed { i, color ->
            val bounds = composeRule
                .onNodeWithTag("paletteColor-${color.toColorHexTag()}")
                .getBoundsInRoot()
            assertWithMessage("grid[$i] (col ${i % 4}) width").that(bounds.widthDp()).isWithin(0.02f).of(48.0f)
            assertWithMessage("grid[$i] (col ${i % 4}) height").that(bounds.heightDp()).isWithin(0.02f).of(48.0f)
        }
    }

    /**
     * 위 테스트의 팔레트 파라미터 확장(OVERFLOW-4) — `HighlighterColors.ALL`(6색)은 4열
     * 그리드에서 4+2행으로 랩되며, 두 번째 행은 2개 셀뿐이다. 위 테스트가 `PenColors.ALL`
     * (5색, 랩 없이 4+1행)만 밟아 "마지막 행이 2개 이하로 짧을 때도 48dp 가 유지되는지"를
     * 검증하지 못하던 공백을 메운다 — 판정 축(폭·높이 48dp 정확 일치)은 동일하고 팔레트만
     * 바뀐다.
     */
    @Test
    fun `팝업 그리드 스와치는 형광펜 6색 2행에서도 전건 48dp 슬롯이다`() {
        setSelector(
            palette = HighlighterColors.ALL,
            currentColor = HighlighterColors.YELLOW,
            surfaceTag = "highlighterColor",
        )

        composeRule.onNodeWithTag("paletteTrigger-highlighterColor").performClick()
        composeRule.waitForIdle()

        HighlighterColors.ALL.forEachIndexed { i, color ->
            val bounds = composeRule
                .onNodeWithTag("paletteColor-${color.toColorHexTag()}")
                .getBoundsInRoot()
            assertWithMessage("grid[$i] (row ${i / 4}, col ${i % 4}) width")
                .that(bounds.widthDp()).isWithin(0.02f).of(48.0f)
            assertWithMessage("grid[$i] (row ${i / 4}, col ${i % 4}) height")
                .that(bounds.heightDp()).isWithin(0.02f).of(48.0f)
        }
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

    // ===== 커스텀 색 편집 카드(모달 창) 계약 =====

    /**
     * "사용자 지정…" 탭은 그리드를 닫고 같은 창 안에 편집 카드를 연다(창 추가·제거 없는 카드
     * 교체). 표출 직후에는 창 루트가 focus 를 갖고 색상 코드 필드는 자동 focus 되지 않는다.
     * 카드의 HEX 필드 커밋은 `(customAlpha shl 24) or rgb` 로 합성하며(HIGHLIGHTER
     * 표면의 `customAlpha = 0x80` 이 산출 RGB 에 실제로 얹히는지 확인한다), 커밋 뒤에도 카드는
     * 유지된다(연속 미세조정 허용).
     *
     * HEX 경로를 오라클로 쓴다 — 제스처 좌표 사상을 거치지 않아 입력 RGB 가 결정론적이다.
     */
    @Test
    fun `사용자 지정 탭은 그리드를 닫고 편집 카드를 열며 HEX 커밋은 customAlpha를 합성하고 카드를 유지한다`() {
        var committed: Int? = null
        composeRule.setContent {
            DocunoteTheme {
                ColorPaletteSelector(
                    palette = PenColors.ALL,
                    currentColor = PenColors.BLACK,
                    onColorSelected = { committed = it },
                    surfaceTag = "penColor",
                    customAlpha = 0x80,
                    modifier = Modifier.width(208.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()

        // 그리드가 닫혔다 — 그리드 노드 0, 편집 카드가 떴다.
        composeRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
        composeRule.onNodeWithTag("palettePicker-editor").assertExists()
        composeRule.onNodeWithTag("palettePicker-hex").assertIsNotFocused()

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("1976D2")
        composeRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeRule.waitForIdle()

        assertThat(committed).isEqualTo(0x801976D2.toInt())
        // 카드 유지 — HEX 필드가 그대로 살아 있다.
        composeRule.onNodeWithTag("palettePicker-hex").assertExists()
    }

    /** 커스텀 색 편집 카드는 기본 접힘이다 — 평상시 패널에 아무 변화가 없다. */
    @Test
    fun `커스텀 색 편집 카드는 기본 접힘이다`() {
        setSelector()

        composeRule.onNodeWithTag("palettePicker-hex").assertDoesNotExist()
        composeRule.onNodeWithTag("palettePicker-preview").assertDoesNotExist()
    }

    /** 카드 헤더의 닫기 버튼(X)은 편집 카드와 창을 함께 닫는다. */
    @Test
    fun `카드 헤더의 닫기 버튼은 편집 카드와 창을 닫는다`() {
        setSelector()

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-editor").assertExists()

        composeRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("palettePicker-editor").assertDoesNotExist()
        composeRule.onNodeWithTag("palettePicker-hex").assertDoesNotExist()
        composeRule.onAllNodes(isRoot()).assertCountEquals(1)
    }

    /**
     * 두 카드는 같은 창 안 같은 자리에서 같은 폭이다 — 그리드 카드와 편집 카드의 외곽은 모두
     * 240dp 이고, 편집 카드 안의 색 고르기 면 · Hue 슬라이더 · 색상 코드 필드는 카드 안쪽 여백
     * (좌우 12dp)을 뺀 콘텐츠 폭 216dp 를 채운다. 창 골격은 카드를 폭 제약 없이 재므로, 카드가
     * 폭을 스스로 정하지 않으면 폭을 채우는 요소들이 제 최소 폭으로 오그라든다(면과 슬라이더가
     * 사실상 보이지 않는다).
     */
    @Test
    fun `편집 카드는 그리드 카드와 같은 240dp 폭이고 면과 슬라이더와 색상 코드가 216dp를 채운다`() {
        setSelector()

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        assertWithMessage("그리드 카드 외곽 폭")
            .that(composeRule.onNodeWithTag("paletteModal-card").getBoundsInRoot().widthDp())
            .isWithin(0.02f).of(240.0f)

        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()
        assertWithMessage("편집 카드 외곽 폭")
            .that(composeRule.onNodeWithTag("paletteModal-card").getBoundsInRoot().widthDp())
            .isWithin(0.02f).of(240.0f)
        // 측정 폭(레이아웃 노드 크기)으로 잰다 — Hue 슬라이더의 의미 노드 경계는 최소 터치 영역만큼
        // 좌우로 넓게 보고돼 레이아웃 폭과 다르다.
        listOf("palettePicker-sv", "palettePicker-hue", "palettePicker-hex").forEach { tag ->
            val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            val measuredWidthDp = node.layoutInfo.coordinates.size.width / node.layoutInfo.density.density
            assertWithMessage("$tag 측정 폭").that(measuredWidthDp).isWithin(0.02f).of(216.0f)
        }
    }

    /**
     * 트리거부터 닫기까지 컴포지션 수명 양보(claim) 이벤트가 열린 동안 한 번만 발화한다 —
     * 그리드 → 편집 카드 교체, HEX 필드의 focus 획득·상실은 모두 같은 창의 수명 안이라 새
     * claim 이벤트를 내지 않고, 창이 닫힐 때만 `false` 가 온다.
     */
    @Test
    fun `트리거부터 닫기까지 창 claim 이벤트가 열린 동안 한 번만 발화한다`() {
        val claimEvents = mutableListOf<Boolean>()
        setSelector(onFocusClaimChanged = { claimEvents += it })

        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        assertThat(claimEvents).isEqualTo(listOf(true))

        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()
        assertThat(claimEvents).isEqualTo(listOf(true))

        composeRule.onNodeWithTag("palettePicker-hex").performClick()
        composeRule.waitForIdle()
        assertThat(claimEvents).isEqualTo(listOf(true))

        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("000000")
        composeRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeRule.waitForIdle()
        assertThat(claimEvents).isEqualTo(listOf(true))

        composeRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeRule.waitForIdle()
        assertThat(claimEvents).isEqualTo(listOf(true, false))
    }
}
