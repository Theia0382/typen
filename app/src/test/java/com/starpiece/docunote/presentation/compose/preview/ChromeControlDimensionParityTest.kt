package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.components.SelectedElementContextMenu
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.DrawTab
import com.starpiece.docunote.presentation.compose.toolbar.HomeTab
import com.starpiece.docunote.presentation.compose.toolbar.InsertTab
import com.starpiece.docunote.presentation.compose.toolbar.toColorHexTag
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * chrome 목업 내부 컨트롤 치수 충실도 오라클 — 실노드 축(CD, 고정 dp 크기·x-위치/갭 한정) +
 * 목업 px pin(CM — 크기·x축)·세로 리듬 pin(CY)·force-text 패널 폭 소스 앵커(CS1)를 검증한다.
 * 파일명의 "Dimension" 은 컨트롤 충실도 오라클의 총칭이며, 타이포 var() 참조 pin(CV) 도 이
 * 동일 파일이 담는다. CM/CY/CV 축은 각 교정 대상 컨트롤이 확정되는 시점에 함께 pin 되며,
 * CM1~CM10 + CY1~CY9 + CV1~CV14(다이얼로그·메뉴·Library 분 CV9~CV14 포함) 가
 * 전건 존재한다. CY5~CY9 는 실 탭의 인터섹션 `Spacer`(`HomeTab.kt:197` ·
 * `InsertTab.kt:218/:347/:381/:234`) 미러를, CM10 은 도형 grid 셀 높이를, CD8 은 실
 * `SelectedElementContextMenu` 항목 높이(F-11)를 각각 봉인한다.
 *
 * [ChromeTabMockupParityTest] 가 상태(선택·개수) parity 를 전담하고 [EditorAppBarMockupParityTest]
 * 가 AppBar 밴드 기하를 전담하는 것과 병렬로, 본 파일은 Toolbar 4탭 내부 컨트롤의 **치수**
 * (크기·x-위치/갭) 충실도를 전담한다(SRP).
 *
 * CM8/CM9(LIBRARY 카드 overflow·OVERLAYS 메뉴 항목)와 CV9~CV14(다이얼로그·메뉴·Library 타이포)는
 * D51 확장 표면(Library·다이얼로그·메뉴·썸네일) 교정 Stage 에서 추가되었다.
 *
 * # 대상 축에서 제외된 것 (정직한 한계)
 *
 * 텍스트 높이 파생 y-위치 전건(Robolectric 텍스트 메트릭 비신뢰), 도형 grid 셀 폭(intrinsic
 * 텍스트 폭 파생), Slider 내부 기하(track/handle/tick 개별 치수 — 단일 semantics 노드라 전체
 * bounds 까지만 오라클 대상), Segmented 내부 텍스트 줄바꿈, 색·보더·코너는 실노드 축에서
 * 제외한다. 이 축들은 사용자 수동 재열람(M-9) 전담이다.
 *
 * # pre-probe 실측표 (F-1~F-6·F-11 확정 — 이후 상수 목표값의 근거)
 *
 * 240dp 폭 fixture 로 각 탭을 단독 호스팅해 [androidx.compose.ui.test.getBoundsInRoot] 로
 * 실측한 결과다. 실측은 CD1~CD8 하단 각 테스트에서 재현되며, 이 표는 그 결과의 요약이다.
 * Planning 의 예측치와 다른 항목은 실측을 채택한다(R1 — "예측이 실측과 상이 시 실측값 채택").
 *
 * | # | 대상 | 실측 | 비고 |
 * |---|---|---|---|
 * | F-1 | HOME BIUS 아이콘 시각 폭(1~4번째 전부) | 40.0dp 균일 | `IconButtonTokens.StateLayerSize` 그대로 — 48dp 슬롯 확장 없음(CD4) |
 * | F-2 | DRAW Slider 노드 높이 | 44.0dp | 기본 470dp 높이 창에서는 16dp 로 잘못 코어스됨 — 창 확대 후 실측(CD5) |
 * | F-3 | HOME 폰트 크기 드롭다운 높이 | 68.0dp | `TextFieldDefaults.MinHeight`(56dp) 대비 Robolectric 텍스트 shadow 메트릭 팽창분 포함(CD6) |
 * | F-4 | DRAW Section 4 Switch 노드 bounds | 52.0dp × 32.0dp | `SwitchTokens.TrackWidth/TrackHeight` 그대로 — 터치 타깃 확장 없음(CD7) |
 * | F-5 | DRAW 펜 인라인 4슬롯(프리셋 3색+트리거) Row SpaceEvenly left | [19.0,70.0,122.0,173.0] | 폭은 48.0dp 균일 — 콘텐츠 여백 16dp + SpaceEvenly gap 3.2dp 손계산 [19.2,70.4,121.6,172.8] 의 정수 px 라운딩(D8=C 착지)(CD3) |
 * | F-6 | HOME BIUS 4개 아이콘 left(`Arrangement.SpaceEvenly`, P1 착지) | [23.0,74.0,126.0,177.0] | 48dp 터치 슬롯 SpaceEvenly + 40dp 시각의 4dp 인셋 손계산 [23.2,74.4,125.6,176.8] 의 정수 px 라운딩(D24=A)(CD4) |
 * | F-11 | 실 `SelectedElementContextMenu` 메뉴 항목(`TextButton`) 높이 | 52.0dp | Robolectric 텍스트 shadow 메트릭 팽창 포함(F-3 동형) — 실기기 기대값은 48dp(`minimumInteractiveComponentSize` 지배), 목업 상수는 48dp 채택(CD8) |
 *
 * F-1 은 `IconButton` 의 시각 폭이 전 구간 40dp 로 균일함을 보인다(P1 SpaceEvenly 착지
 * 이후에도 불변). F-6 은 BIUS `Row` 배치를 `spacedBy(8.dp)` 에서 `Arrangement.SpaceEvenly`
 * 로 교체한 착지 실측이다 — 배치 항목은 40dp 시각이 아니라 `minimumInteractiveComponentSize`
 * 가 부여하는 **48dp 터치 슬롯**이므로 free = 208 − 4×48 = 16dp 가 5구간에 3.2dp 씩 분배되고
 * (pitch 51.2dp), 40dp 시각은 각 슬롯 안에 4dp 인셋 중앙 배치된다. 그 손계산
 * [23.2,74.4,125.6,176.8] 과 실측 [23.0,74.0,126.0,177.0] 의 차는 ≤0.4dp — 부동소수 좌표의
 * 정수 px 라운딩이다(D24=A — pin 값은 실행 결과 손전사이며, 이 문단은 그 값이 어떤 모델에서
 * 나오는지의 설명이다). F-5 도 같은 산식이며 콘텐츠 여백 16dp 만 더해진다. F-2 는 Planning 의 "44 또는 48" 추정 중 44 로
 * 확정되었다. F-3 은 M3 디자인 토큰(56dp)과
 * 다르지만, Robolectric 텍스트 shadow 메트릭이 실기기와 달라 발생하는 테스트 환경 고유 편차로
 * 관측된다 — 실기기 기대값은 이 축에서 확인하지 않는다(회귀 감지 전용 — 현재 실 노드 기준선
 * 고정). M3 토큰 자체의 증명은 이 축의 대상이 아니다. F-4 는 Planning 의 "48 예상"과 달리 터치 타깃 확장이 이 환경에서
 * 관측되지 않아 SwitchTokens 원래 치수(32dp)로 실측된다.
 *
 * # 허용 오차 규약
 *
 * 실노드 축(CD1~CD4)은 전부 실측치를 정확 일치(±0.02dp)로 pin 한다 — `Arrangement.SpaceEvenly`
 * 의 부동소수 간격이 정수 px 로 라운딩되어 실측 자체가 안정적인 정수값으로 수렴하므로
 * (D24=A), 손계산 기대값과의 ≤0.4dp 괴리를 흡수하는 별도 허용 오차가 불필요하다. 이 pin 들이
 * 대조하는 상대는 손계산이 아니라 **이전 실행의 실측**이므로 tolerance 를 좁게 잡는 것이
 * 회귀 검출력에 유리하다.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h1280dp-land")` + `createComposeRule` — 폭 qualifier 는
 * [InsertTabSliderCommitTest] 선례, 높이는 본 파일에서 최초로 확대한다. `DrawTab` 은
 * `InsertTab`/`LayoutTab` 과 동형으로 `verticalScroll` 조상을 가진다(D7) — 본 파일의 h1280dp
 * 창은 그 스크롤 가능 콘텐츠 전체가 스크롤 조작 없이 뷰포트 안에 들어오도록 충분한 높이를
 * 확보한다(진단: 기본 창 240×470dp 에서는 Section 4 Switch bounds 가 전부 0 이었고 Slider
 * 높이가 16dp 로 관측되었다 — 창 확대 후 각각 52×32dp/44dp 의 참값으로 복원됨). 각 탭은
 * `Modifier.width(240.dp)` 로 단독
 * 호스팅해 240dp 폭 fixture 를 강제한다(선례 `InsertTabSliderCommitTest.kt:104-110`) — 창
 * 자체가 1280dp 로 넓어도 이 명시적 폭 modifier 가 fixture 폭을 결정한다. CS1 은 Compose
 * 조성이 불요한 순수 소스 텍스트 검사라 동일 클래스 내에서도 `composeTestRule` 를 사용하지
 * 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class ChromeControlDimensionParityTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val chromeMockup = DesignPreviewChromeMockupGenerator(DesignPreviewProfile.BASE)

    private fun setHomeTab() {
        composeTestRule.setContent {
            DocunoteTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = SimpleTextFormat().fontSize,
                    currentFormat = SimpleTextFormat(),
                    onFormatChanged = {},
                    onFontSizeChanged = {},
                    onAlignmentChanged = {},
                    onColorSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun setDrawTab(penConfig: PenConfig = PenConfig.default()) {
        composeTestRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.ShapeDrawing,
                    currentPenConfig = penConfig,
                    fingerAsPenEnabled = true,
                    onPenConfigChanged = {},
                    onFingerAsPenEnabledChanged = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun setInsertTab() {
        composeTestRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.RECTANGLE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /** 패널-상대 폭(dp) — `bounds.right - bounds.left` (DpRect 에는 별도 width 프로퍼티 import 불요). */
    private fun DpRect.widthDp(): Float = (right - left).value

    /**
     * CD1 — HOME 텍스트 색 인라인 4슬롯(프리셋 3색 + 트리거) `Row` SpaceEvenly 배치 실측
     * (D11=A 착지, 36dp 그리드→인라인 48dp 슬롯 대상 재정의). `ColorPaletteSelector` 가
     * `TextColors.palette.flatten()`(12색) 중 `presetIndices=[0,4,8]`(검정·빨강·파랑 — 행별
     * 대표색이라 무채색 수렴을 피한다)만 인라인에 노출하고 4번째 슬롯은 트리거
     * (`paletteTrigger-textColor`)다 — CD3(DRAW)와 동일한 `Arrangement.SpaceEvenly` n=4
     * 산술(208dp 콘텐츠 폭)이라 실측치도 동일하다.
     */
    @Test
    fun CD1_homeTextColorSwatchBoundsMatchSpaceEvenlyHandCalc() {
        setHomeTab()

        val presetHexes = listOf("FF000000", "FFD32F2F", "FF1976D2")
        val expectedWidth = 48.0f
        val expectedLefts = listOf(19.0f, 70.0f, 122.0f)

        presetHexes.forEachIndexed { i, hex ->
            val bounds = composeTestRule.onNodeWithTag("colorButton-$hex").getBoundsInRoot()

            assertWithMessage("CD1[$i] ($hex) 프리셋 스와치 폭 불일치")
                .that(bounds.widthDp())
                .isWithin(0.02f)
                .of(expectedWidth)

            assertWithMessage("CD1[$i] ($hex) 프리셋 스와치 left 불일치")
                .that(bounds.left.value)
                .isWithin(0.02f)
                .of(expectedLefts[i])
        }

        val triggerBounds = composeTestRule.onNodeWithTag("paletteTrigger-textColor").getBoundsInRoot()

        assertWithMessage("CD1 트리거 슬롯 폭 불일치")
            .that(triggerBounds.widthDp())
            .isWithin(0.02f)
            .of(expectedWidth)

        assertWithMessage("CD1 트리거 슬롯 left 불일치")
            .that(triggerBounds.left.value)
            .isWithin(0.02f)
            .of(173.0f)
    }

    /**
     * CD2 — INSERT 선 색 인라인 4슬롯(프리셋 3색 + 트리거) `Row` SpaceEvenly 배치 실측
     * (D11=A 착지, 5색 행→인라인 48dp 슬롯 대상 재정의). `ColorPaletteSelector` 가
     * `ShapeColors.LINE_PALETTE`(5색) 중 `presetIndices` 기본값 `[0,1,2]`(검정·파랑·빨강)만
     * 인라인에 노출하고 4번째 슬롯은 트리거(`paletteTrigger-lineColor`)다 — CD1/CD3 와 동일한
     * `Arrangement.SpaceEvenly` n=4 산술이라 실측치도 동일하다.
     */
    @Test
    fun CD2_insertLineColorSwatchBoundsMatchSpaceEvenlyHandCalc() {
        setInsertTab()

        val presetHexes = listOf("FF000000", "FF1976D2", "FFD32F2F")
        val expectedWidth = 48.0f
        val expectedLefts = listOf(19.0f, 70.0f, 122.0f)

        presetHexes.forEachIndexed { i, hex ->
            val bounds = composeTestRule.onNodeWithTag("colorButton-$hex").performScrollTo().getBoundsInRoot()

            assertWithMessage("CD2[$i] ($hex) 프리셋 스와치 폭 불일치")
                .that(bounds.widthDp())
                .isWithin(0.02f)
                .of(expectedWidth)

            assertWithMessage("CD2[$i] ($hex) 프리셋 스와치 left 불일치")
                .that(bounds.left.value)
                .isWithin(0.02f)
                .of(expectedLefts[i])
        }

        val triggerBounds = composeTestRule.onNodeWithTag("paletteTrigger-lineColor")
            .performScrollTo()
            .getBoundsInRoot()

        assertWithMessage("CD2 트리거 슬롯 폭 불일치")
            .that(triggerBounds.widthDp())
            .isWithin(0.02f)
            .of(expectedWidth)

        assertWithMessage("CD2 트리거 슬롯 left 불일치")
            .that(triggerBounds.left.value)
            .isWithin(0.02f)
            .of(173.0f)
    }

    /**
     * CD3 — DRAW 펜 인라인 4슬롯(프리셋 3색 + 트리거) `Row` SpaceEvenly 배치 실측(D8=C 착지,
     * 5색 코어스 [48,48,48,40,0] 대상 재정의). `ColorPaletteSelector` 가 `PenColors.ALL`(5색)
     * 중 `presetIndices` 기본값 `[0,1,2]`(검정·파랑·빨강)만 인라인에 노출하고 4번째 슬롯은
     * 트리거(`paletteTrigger-penColor`)다 — CD1(HOME)·CD2(INSERT) 와 동일한 `Arrangement.
     * SpaceEvenly` n=4 산술(208dp 콘텐츠 폭, 슬롯 48dp×4, gap 5개소 3.2dp 균등)이라 클래스
     * KDoc "허용 오차 규약"대로 ±0.02dp 정확 일치를 적용한다.
     */
    @Test
    fun CD3_drawInlinePaletteRowBoundsMatchSpaceEvenlyMeasurement() {
        setDrawTab()

        val presetHexes = listOf("FF000000", "FF0066CC", "FFCC0000")
        val expectedWidth = 48.0f
        // 콘텐츠 여백 16 + SpaceEvenly gap 3.2dp 손계산 [19.2,70.4,121.6] 의 정수 px 라운딩(D24=A 실측 손전사).
        val expectedLefts = listOf(19.0f, 70.0f, 122.0f)

        presetHexes.forEachIndexed { i, hex ->
            val bounds = composeTestRule.onNodeWithTag("colorButton-$hex").getBoundsInRoot()

            assertWithMessage("CD3[$i] ($hex) 프리셋 스와치 폭 불일치")
                .that(bounds.widthDp())
                .isWithin(0.02f)
                .of(expectedWidth)

            assertWithMessage("CD3[$i] ($hex) 프리셋 스와치 left 불일치")
                .that(bounds.left.value)
                .isWithin(0.02f)
                .of(expectedLefts[i])
        }

        val triggerBounds = composeTestRule.onNodeWithTag("paletteTrigger-penColor").getBoundsInRoot()

        assertWithMessage("CD3 트리거 슬롯 폭 불일치")
            .that(triggerBounds.widthDp())
            .isWithin(0.02f)
            .of(expectedWidth)

        assertWithMessage("CD3 트리거 슬롯 left 불일치")
            .that(triggerBounds.left.value)
            .isWithin(0.02f)
            .of(173.0f)
    }

    /**
     * CD3b — `setDrawTab` 의 파라미터 확장(OVERFLOW-4 보강). CD3 은 `PenConfig.default()`
     * (PEN, `PenColors.ALL` 5색) 경로만 측정해 DRAW 탭이 HIGHLIGHTER 상태일 때의 인라인 4슬롯
     * 실노드를 밟지 않는 공백이 있었다. `presetIndices` 기본값 `[0,1,2]` 가
     * `HighlighterColors.ALL`(6색)에서는 노랑·초록·분홍을 선두 노출한다는 점만 CD3 과 다르고,
     * `Arrangement.SpaceEvenly` n=4 산술(208dp 콘텐츠 폭)은 동일해 실측치도 CD3 과 같다 —
     * 판정 축 순증이 아니다.
     */
    @Test
    fun CD3b_drawHighlighterInlinePaletteRowBoundsMatchSpaceEvenlyMeasurement() {
        setDrawTab(PenConfig.highlighter())

        val presetHexes = listOf(
            HighlighterColors.YELLOW.toColorHexTag(),
            HighlighterColors.GREEN.toColorHexTag(),
            HighlighterColors.PINK.toColorHexTag(),
        )
        val expectedWidth = 48.0f
        val expectedLefts = listOf(19.0f, 70.0f, 122.0f)

        presetHexes.forEachIndexed { i, hex ->
            val bounds = composeTestRule.onNodeWithTag("colorButton-$hex").getBoundsInRoot()

            assertWithMessage("CD3b[$i] ($hex) 프리셋 스와치 폭 불일치")
                .that(bounds.widthDp())
                .isWithin(0.02f)
                .of(expectedWidth)

            assertWithMessage("CD3b[$i] ($hex) 프리셋 스와치 left 불일치")
                .that(bounds.left.value)
                .isWithin(0.02f)
                .of(expectedLefts[i])
        }

        val triggerBounds = composeTestRule.onNodeWithTag("paletteTrigger-penColor").getBoundsInRoot()

        assertWithMessage("CD3b 트리거 슬롯 폭 불일치")
            .that(triggerBounds.widthDp())
            .isWithin(0.02f)
            .of(expectedWidth)

        assertWithMessage("CD3b 트리거 슬롯 left 불일치")
            .that(triggerBounds.left.value)
            .isWithin(0.02f)
            .of(173.0f)
    }

    /**
     * CD4 — HOME BIUS(굵게/기울임/밑줄/취소선) 4개 아이콘 버튼 bounds(F-1/F-6, P1 SpaceEvenly
     * 착지 — 한국어 contentDescription lookup 동반 재봉인).
     *
     * `Arrangement.spacedBy(8.dp)` 고정 피치 배치 → `Arrangement.SpaceEvenly` 로 교체되어
     * (4번째 코어스 없이 208dp 콘텐츠 폭에 배치) lookup 문자열(영문→한국어)과 left 실측치가
     * 함께 갱신됐다. 시각 폭(40dp 균일)은 F-1 그대로 불변이다.
     */
    @Test
    fun CD4_homeBiusIconButtonBoundsMatchRowSequentialSlotArithmetic() {
        setHomeTab()

        val labels = listOf("굵게", "기울임", "밑줄", "취소선")
        val expectedWidth = 40.0f
        val expectedLefts = listOf(23.0f, 74.0f, 126.0f, 177.0f)

        labels.forEachIndexed { i, label ->
            val bounds = composeTestRule.onNodeWithContentDescription(label).getBoundsInRoot()

            assertWithMessage("CD4[$i] ($label) BIUS 버튼 폭 불일치")
                .that(bounds.widthDp())
                .isWithin(0.02f)
                .of(expectedWidth)

            assertWithMessage("CD4[$i] ($label) BIUS 버튼 left 불일치")
                .that(bounds.left.value)
                .isWithin(0.02f)
                .of(expectedLefts[i])
        }
    }

    /**
     * CD5 — DRAW Slider 노드(`ProgressBarRangeInfo` semantics 유일 노드) bounds(F-2).
     *
     * 폭은 208dp(콘텐츠 폭) 로 실측된다 — Slider 자신의 semantics 노드가 `fillMaxWidth()`
     * 할당 폭보다 좌우 각 10dp 씩 더 넓게 보고되던 내부 handle 트랙 여백 초과분이 실측
     * bounds 에서 사라지는 기전은 미규명이다 — 이 축의 판정 근거는 실측 208dp pin 뿐이다
     * (정확한 M3 내부 산식은 이 축의 오라클 대상이 아니다, 실측치만 pin 한다). 높이는
     * `SLIDER_ROW_HEIGHT_DP` 목표값의 실측 근거로, 창 높이가 부족하면(기본 470dp) `Column`
     * 순차 측정이 이 노드까지 코어스시켜 16dp 로 잘못 관측되므로 본 파일의 확대된 창
     * (`h1280dp`) 에서만 참값 44dp 가 나온다.
     */
    @Test
    fun CD5_drawSliderNodeBoundsMatchRowHeightTarget() {
        setDrawTab()

        val progressBarMatcher = SemanticsMatcher("ProgressBarRangeInfo 보유") {
            it.config.contains(SemanticsProperties.ProgressBarRangeInfo)
        }
        val bounds = composeTestRule.onNode(progressBarMatcher).getBoundsInRoot()

        assertWithMessage("CD5 Slider 노드 폭 불일치")
            .that(bounds.widthDp())
            .isWithin(0.02f)
            .of(208.0f)

        assertWithMessage("CD5 Slider 노드 높이가 SLIDER_ROW_HEIGHT_DP 목표값(F-2=44.0dp)과 불일치")
            .that(bounds.height.value)
            .isWithin(0.02f)
            .of(44.0f)
    }

    /**
     * CD6 — HOME 폰트 크기 드롭다운(`FontSizeDropdown` 의 `OutlinedTextField`) 높이(F-3).
     *
     * `readOnly = true` 필드라 `hasSetTextAction()` 은 매치되지 않는다(SetText 액션이 아예
     * emit 되지 않음) — `EditableText` semantics 값 보유로 매치한다. 병합 트리에서 이 노드는
     * 값 텍스트("12 pt")와 동일 bounds 를 갖는 컴포넌트 전체의 병합 루트다. 실측 68dp 는
     * `TextFieldDefaults.MinHeight`(56dp) 보다 크다 — Robolectric 텍스트 shadow 메트릭이
     * 값 텍스트 라인 높이를 실기기보다 크게 계산해 필드가 최소 높이를 초과해 늘어난 결과로,
     * 이 축은 실기기 56dp 증명이 아니라 현재 실 노드 기준선의 회귀 감지가 목적이다.
     */
    @Test
    fun CD6_homeFontSizeDropdownHeightMatchesRealNodeBaseline() {
        setHomeTab()

        val editableTextMatcher = SemanticsMatcher("EditableText 보유") {
            it.config.contains(SemanticsProperties.EditableText)
        }
        val bounds = composeTestRule.onNode(editableTextMatcher).getBoundsInRoot()

        assertWithMessage("CD6 폰트 크기 드롭다운 높이가 실측 기준선(F-3=68.0dp)과 불일치")
            .that(bounds.height.value)
            .isWithin(0.02f)
            .of(68.0f)
    }

    /**
     * CD7 — DRAW Section 4(Stylus-only, disabled) Switch 노드 bounds(F-4).
     *
     * `Role.Switch` 매치는 전체 트리에서 정확히 2건이다 — Section 0 은 부모 `Row` 자신이
     * `.toggleable(role = Role.Switch)` 로 semantics 를 보유해(내부 `Switch(onCheckedChange =
     * null)` 는 semantics 를 전혀 emit 하지 않는다) `Row` 전체 폭(208dp)이 bounds 로 잡히고,
     * Section 4 는 `Row` 자체가 toggleable 이 아니라 내부 `Switch(onCheckedChange = { … },
     * enabled = false)` 자신이 `Role.Switch` 를 보유해 시각 컨트롤 자체의 작은 bounds 가 잡힌다.
     * 슬롯 산술의 실측 입력은 후자이므로, 두 매치 중 **폭이 더 작은 노드**를 선택해
     * 선택 로직 자체가 이 구분을 실증한다(단순 index 고정은 우연한 컴포지션 순서 의존이라 회피).
     * 실측 52×32dp 는 `SwitchTokens.TrackWidth/TrackHeight` 그대로다 — 이 환경에서는 터치
     * 타깃 확장(48dp 최소치)이 보고 크기에 반영되지 않는다(CD4 의 40dp IconButton 실측과
     * 동일한 관측).
     */
    @Test
    fun CD7_drawSwitchNodeBoundsMatchSlotArithmeticInput() {
        setDrawTab()

        val switchMatcher = SemanticsMatcher("Role is Switch") {
            it.config.getOrNull(SemanticsProperties.Role) == Role.Switch
        }
        val matches = composeTestRule.onAllNodes(switchMatcher)
        val count = matches.fetchSemanticsNodes().size

        assertWithMessage("Role.Switch 노드 수가 예상(Section 0 Row 1 + Section 4 Switch 1 = 2)과 다르다")
            .that(count)
            .isEqualTo(2)

        val allBounds = (0 until count).map { matches[it].getBoundsInRoot() }
        val switchVisualBounds = allBounds.minByOrNull { it.widthDp() }!!

        assertWithMessage("CD7 Switch 노드 폭이 TrackWidth 실측(52.0dp)과 불일치")
            .that(switchVisualBounds.widthDp())
            .isWithin(0.02f)
            .of(52.0f)

        assertWithMessage("CD7 Switch 노드 높이가 TrackHeight 실측(32.0dp)과 불일치")
            .that(switchVisualBounds.height.value)
            .isWithin(0.02f)
            .of(32.0f)
    }

    private fun setSelectedElementContextMenu() {
        composeTestRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset.Zero,
                    actions = listOf(SelectedElementMenuAction.Crop, SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * CD8 — 실 element 컨텍스트 메뉴([SelectedElementContextMenu] = `Popup` + `Surface` +
     * `Column` of `TextButton`) 항목 노드 높이 실측(F-11) — `MENU_ITEM_HEIGHT_DP` 근거
     * 컴포넌트의 실 노드 기준선이다.
     *
     * 목업 `.chrome-menu-item` 이 미러하는 실 컴포넌트는 `EditorCanvas` 가 렌더하는 이
     * Composable 이며 Material3 `DropdownMenu`/`DropdownMenuItem` 이 아니다 — 항목의 실체는
     * `TextButton`(자르기/삭제) 이라 높이의 근거 토큰도 `MenuKt.MenuListItemContainerHeight`
     * 가 아니라 `ButtonDefaults.MinHeight`(40dp) + M3 `Surface(onClick)` 의
     * `minimumInteractiveComponentSize`(48dp 최소 터치 타깃, 레이아웃 크기에 반영) 다.
     *
     * 실측 52dp 는 48dp(터치 타깃) 초과다 — Robolectric 텍스트 shadow 메트릭이 라벨 높이를
     * 실기기보다 크게 계산해 콘텐츠(라벨 + v패딩 16)가 터치 타깃을 넘어선 결과로, F-3/CD6
     * (드롭다운 68dp vs 토큰 56dp)과 동형의 테스트 환경 고유 편차다. 이 축의 목적은 회귀
     * 감지(현재 실 노드 기준선 고정)이지 실기기 48dp 증명이 아니며, 목업 상수
     * `MENU_ITEM_HEIGHT_DP` 는 디바이스 불변 48dp(터치 타깃 지배)를 채택한다(F-3 →
     * `TEXTFIELD_HEIGHT_DP`=56 채택과 동형 처리). 두 항목(자르기 + 삭제) 모두 검사해 항목
     * 종류와 무관한 균일 높이임을 함께 실증한다.
     */
    @Test
    fun CD8_selectedElementContextMenuItemHeightsMatchRealNodeBaseline() {
        setSelectedElementContextMenu()

        val buttonMatcher = SemanticsMatcher("Role is Button") {
            it.config.getOrNull(SemanticsProperties.Role) == Role.Button
        }
        val matches = composeTestRule.onAllNodes(buttonMatcher)
        val count = matches.fetchSemanticsNodes().size

        assertWithMessage("Role.Button 노드 수가 예상(자르기 + 삭제 = 2)과 다르다")
            .that(count)
            .isEqualTo(2)

        (0 until count).forEach { i ->
            val bounds = matches[i].getBoundsInRoot()
            assertWithMessage("CD8[$i] 메뉴 항목(TextButton) 높이가 F-11 실측 기준선(52.0dp)과 불일치")
                .that(bounds.height.value)
                .isWithin(0.02f)
                .of(52.0f)
        }
    }

    /**
     * [variant] 목업에서 class 속성이 [classToken] 으로 시작하는 라인만 필터한다 — 손전사 px
     * 리터럴 pin 을 그 class 의 라인으로 한정한다(라인 스코프, 선례
     * `EditorAppBarMockupParityTest.kt:86-91`). `class="chrome-swatch"`·
     * `class="chrome-swatch chrome-swatch--selected"` 양쪽 다 `class="chrome-swatch` 로
     * 시작하므로 이 접두 매치 하나로 선택/비선택 모두 포함한다.
     */
    private fun mockupLinesWithClass(
        variant: DesignPreviewChromeMockupGenerator.ChromeStageVariant,
        classToken: String
    ): List<String> =
        chromeMockup.stageContent(variant)
            .lines()
            .filter { "class=\"$classToken" in it }

    /**
     * CM1 — HOME `chrome-swatch`(인라인 프리셋 3색, D8=C·D10=A) 목업 px pin(guard-first).
     *
     * `Arrangement.SpaceEvenly` 4슬롯(프리셋 3 + 트리거) 손계산(n=4, slotDp=48, gap=3.2dp) 미러
     * (CD1 손계산과 동형, CSS px pin 대상 — [spaceEvenlySlotLefts]). 스와치 시각 원 폭은 3건
     * 전부 균일 36dp(63.00px), 마지막(3번째) 스와치 패널-상대 left 는 127.6dp(223.30px)다.
     * 트리거(4번째 슬롯)는 `chrome-color-trigger` 별도 class 라 이 계수 밖이다(RadioButton 이 아니라 Button 역할). 3행×4색
     * 상시 그리드(12건, justified 배치)였던 이전 값은 이 pin 이 RED 로 봉인한다.
     */
    @Test
    fun CM1_homeSwatchPxPinMatchesSpaceEvenlyHandCalc() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT,
            "chrome-swatch"
        )
        assertWithMessage("CM1 — HOME chrome-swatch 라인 수(인라인 프리셋 3)가 예상과 다르다")
            .that(lines).hasSize(3)

        for (line in lines) {
            assertWithMessage("CM1 — chrome-swatch 폭이 36dp(63.00px) 가 아니다: $line")
                .that(line)
                .contains("width:63.00px")
        }
        assertWithMessage("CM1 — 마지막 chrome-swatch left 가 127.6dp(223.30px) 가 아니다")
            .that(lines.last())
            .contains("left:223.30px")
    }

    /**
     * CM2 — DRAW `chrome-swatch`(인라인 프리셋 3색, D8=C) 목업 px pin(guard-first).
     *
     * 가로 기하는 HOME(CM1)과 동일 산식·동일 값이다 — 스와치 시각 원이 팔레트 색값과 무관하게
     * 슬롯 기하만으로 결정된다는 사실의 재확증이라 그 자체로는 CM1 과 구별되는 검출력이 없다.
     * 그래서 **세로 좌표(top)** 를 이 pin 의 고유 축으로 함께 봉인한다 — DRAW 탭 고유의 세로
     * 리듬(입력 모드 스위치 → 펜 타입 Segmented → 색상 행)이 무너지면 CM1 은 무풍인데 이 축이
     * 잡는다. 5색 팔레트를 `Row` 순차 측정 코어스([48,48,48,40,0] — D8=C 착지 이전 세대의
     * pre-probe 실측이며 현행 F-5 행이 담는 값이 아니다)로 미러하던 이전 값은 이 pin 이 RED 로
     * 봉인한다.
     */
    @Test
    fun CM2_drawSwatchPxPinMatchesSpaceEvenlyHandCalc() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT,
            "chrome-swatch"
        )
        assertWithMessage("CM2 — DRAW chrome-swatch 라인 수(인라인 프리셋 3)가 예상과 다르다")
            .that(lines).hasSize(3)

        for (line in lines) {
            assertWithMessage("CM2 — chrome-swatch 폭이 36dp(63.00px) 가 아니다: $line")
                .that(line)
                .contains("width:63.00px")
        }
        assertWithMessage("CM2 — 마지막 chrome-swatch left 가 127.6dp(223.30px) 가 아니다")
            .that(lines.last())
            .contains("left:223.30px")

        val tops = lines.map { line ->
            Regex("""top:([0-9.]+)px""").find(line)?.groupValues?.get(1)
        }.distinct()
        assertWithMessage("CM2 — 인라인 프리셋 3색은 같은 행이므로 top 이 하나여야 한다: $tops")
            .that(tops).hasSize(1)
        assertWithMessage("CM2 — DRAW 색상 행 top 이 실측 손전사 리터럴과 다르다(DRAW 고유 세로 리듬 회귀)")
            .that(tops.single()).isEqualTo(DRAW_SWATCH_ROW_TOP_PX)
    }

    /**
     * CM6 — HOME `chrome-icon-btn`(BIUS 4버튼, AppBar 라인 제외 스코프) 목업 px pin
     * (guard-first, P1 SpaceEvenly 모델 반영).
     *
     * `Arrangement.SpaceEvenly` 4슬롯(slotDp=48) 산술 안에 시각 원(40dp)을 센터링 —
     * [spaceEvenlySlotLefts] 첫 슬롯 left 19.2dp + 시각 오프셋 4dp = 23.2dp(40.60px). AppBar
     * 의 `chrome-icon-btn` 4건은 단일 `chrome-appbar` 라인에 중첩되어 있어(`editorAppBar()`
     * 단일 subtree emit) 이 필터에서 자연히 제외된다. `Row` 순차 측정 코어스로 슬롯 센터링
     * (pitch 56dp = 슬롯 48 + `spacedBy` 8) 하던 직전 세대의 값(20dp, 35.00px)은 이 pin 이
     * RED 로 봉인한다.
     */
    @Test
    fun CM6_homeBiusIconButtonPxPinMatchesSlotCenteringHandCalc() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT,
            "chrome-icon-btn"
        ).filterNot { "chrome-appbar" in it }

        assertWithMessage("CM6 — HOME BIUS chrome-icon-btn 라인 수(4)가 예상과 다르다")
            .that(lines).hasSize(4)
        assertWithMessage("CM6 — 첫 BIUS 아이콘 시각 left 가 23.2dp(40.60px) 슬롯 센터링이 아니다")
            .that(lines.first())
            .contains("left:40.60px")
    }

    /**
     * CY3 — INSERT "이미지" 라벨 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(16) 세로 리듬 모델 손계산 체인 — 65.0(CY1 KDoc 근거 동일, F-1 구분선
     * +1.0 반영) →(라벨 자연 라인박스 17.376+16) 버튼 top 98.376 →(레이아웃 슬롯 48+16, F-2 —
     * `ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP`. 가시 높이 40dp 가 아니라 슬롯 48dp 로
     * 전진한다) 구분선 top 162.376 →(1+16) "이미지" 179.376dp = 313.91px. 실노드 y 축은
     * Robolectric 텍스트 메트릭 비신뢰로 오라클 대상에서 제외되지만, 이 축은 텍스트 메트릭이
     * 아니라 고정 dp spacedBy 파생 결정값이라 목업 측에서 독립적으로 pin 가능하다.
     */
    @Test
    fun CY3_insertImageLabelTopPxPinMatchesSpacedByHandCalc() {
        val insertDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT
        )
        val label = insertDefault.lines().single { ">이미지</div>" in it }

        assertWithMessage("CY3 — INSERT \"이미지\" 라벨 top 이 179.376dp(313.91px) 가 아니다")
            .that(label)
            .contains("top:313.91px")
    }

    /**
     * CM3 — HOME `chrome-dropdown`(폰트 크기) 목업 px pin(guard-first).
     *
     * `TEXTFIELD_HEIGHT_DP`(56dp) 전환 — 구형 40dp(70.00px) 였던 이전 값은 이 pin 이 RED 로
     * 봉인한다.
     */
    @Test
    fun CM3_homeDropdownHeightPxPinMatchesTextFieldHeightDp() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT,
            "chrome-dropdown"
        )
        assertWithMessage("CM3 — HOME chrome-dropdown 라인 수(폰트 크기 1개)가 예상과 다르다")
            .that(lines).hasSize(1)
        assertWithMessage("CM3 — chrome-dropdown 높이가 56dp(98.00px) 가 아니다")
            .that(lines.single())
            .contains("height:98.00px")
    }

    /**
     * CM4 — DRAW `chrome-slider-track`/`chrome-slider-thumb` 목업 px pin(guard-first).
     *
     * Slider 신형 재작화 — track 16dp(28.00px)·handle bar 44dp(77.00px). 구형
     * track 4dp(7.00px)·thumb 16dp(28.00px) 였던 이전 값은 이 pin 이 RED 로 봉인한다.
     */
    @Test
    fun CM4_drawSliderTrackAndThumbPxPinMatchesNewGeometry() {
        val trackLines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT,
            "chrome-slider-track"
        )
        assertWithMessage("CM4 — DRAW chrome-slider-track 라인 수(슬라이더 1개)가 예상과 다르다")
            .that(trackLines).hasSize(1)
        assertWithMessage("CM4 — chrome-slider-track 높이가 16dp(28.00px) 가 아니다")
            .that(trackLines.single())
            .contains("height:28.00px")

        val thumbLines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT,
            "chrome-slider-thumb"
        )
        assertWithMessage("CM4 — DRAW chrome-slider-thumb 라인 수(슬라이더 1개)가 예상과 다르다")
            .that(thumbLines).hasSize(1)
        assertWithMessage("CM4 — chrome-slider-thumb 높이가 44dp(77.00px) 가 아니다")
            .that(thumbLines.single())
            .contains("height:77.00px")
    }

    /**
     * CM5 — DRAW `chrome-switch-track` 목업 px pin(guard-first).
     *
     * Switch 이원 모델 — track 52×32dp(91.00px×56.00px, `SwitchTokens.TrackWidth`/
     * `TrackHeight`). 구형 36×20dp(63.00px×35.00px) 였던 이전 값은 이 pin 이 RED 로 봉인한다.
     * Section 0(on)·Section 4(off) 양쪽 모두 동일 track 치수라 2건 전부 검사한다.
     */
    @Test
    fun CM5_drawSwitchTrackPxPinMatchesSwitchTokens() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT,
            "chrome-switch-track"
        )
        assertWithMessage("CM5 — DRAW chrome-switch-track 라인 수(Section 0 + Section 4 = 2)가 예상과 다르다")
            .that(lines).hasSize(2)
        for (line in lines) {
            assertWithMessage("CM5 — chrome-switch-track 이 52×32dp(91.00px×56.00px) 가 아니다: $line")
                .that(line)
                .contains("width:91.00px; height:56.00px")
        }
    }

    /**
     * CM7 — LAYOUT `chrome-textfield`(사용자 정의 여백 2×2) 목업 px pin(guard-first).
     *
     * `TEXTFIELD_HEIGHT_DP`(56dp) 전환 — 구형 48dp(84.00px) 였던 이전 값은 이 pin 이 RED 로
     * 봉인한다.
     */
    @Test
    fun CM7_layoutTextFieldHeightPxPinMatchesTextFieldHeightDp() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_CUSTOM_MARGIN,
            "chrome-textfield"
        )
        assertWithMessage("CM7 — LAYOUT chrome-textfield 라인 수(2×2=4)가 예상과 다르다")
            .that(lines).hasSize(4)
        for (line in lines) {
            assertWithMessage("CM7 — chrome-textfield 높이가 56dp(98.00px) 가 아니다: $line")
                .that(line)
                .contains("height:98.00px")
        }
    }

    /**
     * CM8 — LIBRARY 카드 우상단 `chrome-icon-btn`(overflow 배지) 목업 px pin(guard-first).
     *
     * 실 `IconButton(modifier = Modifier.size(48.dp))`(`LibraryItemCard.kt:249`) 노드 전체를
     * flush 코너(right:0/top:0)로 emit 한다 — 구형 28dp(49.00px) 였던 이전 값은 이 pin 이
     * RED 로 봉인한다. LIBRARY appbar 의 Import `chrome-icon-btn`(단일 `chrome-appbar` 라인에
     * 중첩)은 `chrome-appbar` 포함 라인을 제외해 자연히 제외된다(CM6 과 동형 필터).
     */
    @Test
    fun CM8_libraryCardOverflowIconButtonPxPinMatchesNodeSize() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY,
            "chrome-icon-btn"
        ).filterNot { "chrome-appbar" in it }

        assertWithMessage("CM8 — LIBRARY 카드 chrome-icon-btn 라인 수(카드 3장)가 예상과 다르다")
            .that(lines).hasSize(3)
        for (line in lines) {
            assertWithMessage("CM8 — 카드 overflow 배지 폭이 48dp(84.00px) 가 아니다: $line")
                .that(line)
                .contains("width:84.00px")
        }
    }

    /**
     * CM9 — OVERLAYS `chrome-menu-item` 목업 px pin(guard-first).
     *
     * `MENU_ITEM_HEIGHT_DP`(48dp — 실 [SelectedElementContextMenu] `TextButton` 의
     * `ButtonDefaults.MinHeight` 40dp 를 `minimumInteractiveComponentSize` 48dp 가 지배,
     * CD8/F-11 실측 근거) 전환 —
     * 구형 44dp(77.00px) 였던 이전 값은 이 pin 이 RED 로 봉인한다. `stageContent(OVERLAYS)`
     * 단일 스테이지 콘텐츠 기준(전체 `generate()` 는 Light/Dark 중복 emit 이라 개수가 2배로
     * 오염된다). 이미지 선택 메뉴(2항목)+도형 선택 메뉴(1항목)가 각 `chrome-menu` 컨테이너
     * 안에 단일 중첩 subtree(단일 `appendLine`)로 emit 되어 항목 3개가 모두 한 줄에 걸치므로
     * (에디터 AppBar 선례와 동형), 라인 필터가 아니라 태그별 정규식 추출로 개수·값을 검사한다.
     */
    @Test
    fun CM9_overlaysMenuItemPxPinMatchesMenuItemHeightDp() {
        val overlays = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.OVERLAYS
        )
        val heights = Regex("""class="chrome-menu-item[^"]*" style="height:([0-9.]+)px;"""")
            .findAll(overlays)
            .map { it.groupValues[1] }
            .toList()

        assertWithMessage("CM9 — OVERLAYS chrome-menu-item 개수(이미지 메뉴 2 + 도형 메뉴 1 = 3)가 예상과 다르다")
            .that(heights).hasSize(3)
        for (height in heights) {
            assertWithMessage("CM9 — chrome-menu-item 높이가 48dp(84.00px) 가 아니다: $height")
                .that(height)
                .isEqualTo("84.00")
        }
    }

    /**
     * CM10 — INSERT `chrome-shape-btn`(도형 grid 셀 6개) 높이 목업 px pin(회귀 봉인).
     *
     * 셀 높이 54dp(94.50px) = v패딩 8×2 + Icon 20 + spacedBy 2 + labelSmall lineHeight 16
     * (`InsertTab.kt:649-670` 고정 dp 합산 — `ShapeTypeButton` 의 `Column`). 텍스트 파생인 셀 **폭**과 달리 높이는 고정 dp
     * 합산이라 대상 축 제외(정직한 한계)의 대상이 아니다 — pin 시점에 emit 이 이미 목표값과
     * 일치해 pre-fix RED 가 없는 순수 회귀 봉인 pin 이며, 이후 54dp 에서 이탈하는 회귀만
     * RED 로 잡는다.
     */
    @Test
    fun CM10_insertShapeGridCellHeightPxPinMatchesFixedDpSum() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT,
            "chrome-shape-btn"
        )
        assertWithMessage("CM10 — INSERT chrome-shape-btn 라인 수(도형 6종)가 예상과 다르다")
            .that(lines).hasSize(6)
        for (line in lines) {
            assertWithMessage("CM10 — chrome-shape-btn 높이가 54dp(94.50px) 가 아니다: $line")
                .that(line)
                .contains("height:94.50px")
        }
    }

    /**
     * CY1 — HOME "서식" 라벨 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(12) 세로 리듬 모델 손계산 체인 — 65.0(Cursor 진입 y — 실 탭 밴드
     * fs=1.0 높이 48.0dp(uiautomator `TabRow` 컨테이너 bounds 직독, 아이콘 전용 탭(D5=A1)
     * 세대는 물리 하한과 정확히 일치) + 실 `TabRow` 하단 구분선 두께 1.0dp(F-1,
     * `TAB_ROW_DIVIDER_HEIGHT_DP`) + 16dp) →(라벨 자연 라인박스 17.376+12) 드롭다운 top
     * 94.376 →(56+12) spacer top 162.376 →(4+12) "서식" 178.376dp = 312.16px. 라벨 행 높이는
     * labelMedium 자연 라인박스(1.448×12sp=17.376dp,
     * `DesignPreviewChromeMockupGenerator.label` 참고)다.
     */
    @Test
    fun CY1_homeFormatLabelTopPxPinMatchesSpacedByHandCalc() {
        val homeDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT
        )
        val label = homeDefault.lines().single { ">서식</div>" in it }

        assertWithMessage("CY1 — HOME \"서식\" 라벨 top 이 178.376dp(312.16px) 가 아니다")
            .that(label)
            .contains("top:312.16px")
    }

    /**
     * CY2 — DRAW "펜 타입" 라벨 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(16) 세로 리듬 모델 손계산 체인 — 65.0(CY1 KDoc 근거 동일)
     * →(라벨 17.376+16) 스위치 top 98.376 →(69.648+16) spacer top 184.024 →(8+16) "펜 타입"
     * 208.024dp = 364.04px. 스위치 행 69.648dp = 제목(bodyMedium 자연 라인박스 20.272) +
     * 설명(bodySmall 자연 라인박스 17.376 + 다중 줄 가산항 16, 2줄) + vPad16 = 69.648
     * (`DesignPreviewChromeMockupGenerator.switchRow` 가 직접 산출).
     */
    @Test
    fun CY2_drawPenTypeLabelTopPxPinMatchesSpacedByHandCalc() {
        val drawDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.DRAW_DEFAULT
        )
        val label = drawDefault.lines().single { ">펜 타입</div>" in it }

        assertWithMessage("CY2 — DRAW \"펜 타입\" 라벨 top 이 208.024dp(364.04px) 가 아니다")
            .that(label)
            .contains("top:364.04px")
    }

    /**
     * CY4 — LAYOUT "방향" 라벨 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(16) 세로 리듬 모델 손계산 체인 — 65.0(CY1 KDoc 근거 동일)
     * →(라벨 17.376+16) 드롭다운 top 98.376 →(56+16) 구분선 top 170.376 →(1+16) "방향"
     * 187.376dp = 327.91px.
     */
    @Test
    fun CY4_layoutOrientationLabelTopPxPinMatchesSpacedByHandCalc() {
        val layoutDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_DEFAULT
        )
        val label = layoutDefault.lines().single { ">방향</div>" in it }

        assertWithMessage("CY4 — LAYOUT \"방향\" 라벨 top 이 187.376dp(327.91px) 가 아니다")
            .that(label)
            .contains("top:327.91px")
    }

    /**
     * CY5 — HOME "텍스트 색상" 라벨 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(12) 손계산 체인 — "서식" 178.376(CY1 KDoc 근거) →(라벨 17.376+12)
     * BIUS 슬롯 top 207.752 →(48+12) spacer(`HomeTab.kt:197`) top 267.752 →(8+12) "정렬"
     * 287.752 →(라벨 17.376+12) spacer(`:208`) 317.128 →(8+12) "텍스트 색상" 337.128dp =
     * 589.97px.
     */
    @Test
    fun CY5_homeTextColorLabelTopPxPinMatchesSpacedByHandCalc() {
        val homeDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT
        )
        val label = homeDefault.lines().single { ">텍스트 색상</div>" in it }

        assertWithMessage("CY5 — HOME \"텍스트 색상\" 라벨 top 이 337.128dp(589.97px) 가 아니다")
            .that(label)
            .contains("top:589.97px")
    }

    /**
     * CY6 — INSERT "선 색상" 라벨 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(16) 손계산 체인 — 65.0(CY1 KDoc 근거) →(라벨 17.376+16) 버튼1("페이지
     * 나누기") top 98.376 →(레이아웃 슬롯 48+16, F-2) 구분선 top 162.376 →(1+16) "이미지"
     * 179.376(CY3 KDoc 근거와 동일) →(라벨 17.376+16) 버튼2("갤러리에서 선택") top 212.752
     * →(48+16, F-2) 구분선 top 276.752 →(1+16) "도형 타입" 293.752 →(라벨 17.376+16) grid 1행
     * top 327.128 →(행 피치 54+8) 2행 top 389.128 →(54+16) spacer(`InsertTab.kt:218`) top
     * 459.128 →(8+16) "선 색상" 483.128dp = 845.47px.
     */
    @Test
    fun CY6_insertLineColorLabelTopPxPinMatchesSpacedByHandCalc() {
        val insertDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT
        )
        val label = insertDefault.lines().single { ">선 색상</div>" in it }

        assertWithMessage("CY6 — INSERT \"선 색상\" 라벨 top 이 483.128dp(845.47px) 가 아니다")
            .that(label)
            .contains("top:845.47px")
    }

    /**
     * CY7 — INSERT "채우기" 라벨 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(16) 손계산 체인(CY6 에서 이어짐) — "선 색상" 483.128 →(라벨 17.376+16)
     * 스와치 행 top 516.504 →(D11=A 인라인 팔레트 행 슬롯 48+16 — 시각 원 36dp 는 슬롯 48dp
     * 안에 센터링되고 행 진행은 슬롯 치수를 쓴다) 값 행 top 580.504 →(값 행도 라벨과 같은
     * 자연 라인박스 17.376+16) 슬라이더 top 613.88 →(레이아웃 슬롯 48+16 — slider 도 F-2
     * 슬롯을 쓴다) "선 패턴" 677.88 →(라벨 17.376+16) 세그먼트 top 711.256 →(레이아웃 슬롯
     * 48+16, F-2) spacer(`InsertTab.kt:347`) top 775.256 →(4+16) "채우기" 795.256dp =
     * 1391.70px.
     */
    @Test
    fun CY7_insertFillLabelTopPxPinMatchesSpacedByHandCalc() {
        val insertDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT
        )
        val label = insertDefault.lines().single { ">채우기</div>" in it }

        assertWithMessage("CY7 — INSERT \"채우기\" 라벨 top 이 795.256dp(1391.70px) 가 아니다")
            .that(label)
            .contains("top:1391.70px")
    }

    /**
     * CY8 — INSERT_SOLID_FILL 채우기 스와치 행 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(16) 손계산 체인(CY7 에서 이어짐) — "채우기" 795.256 →(라벨 17.376+16)
     * 세그먼트 top 828.632 →(레이아웃 슬롯 48+16, F-2) spacer(`InsertTab.kt:381`) top
     * 892.632 →(4+16) 채우기 스와치 행 912.632dp = 1597.11px. SOLID 변형의 `chrome-swatch`
     * 는 선 색상 프리셋 3 + 채우기 프리셋 3 = 6건이고(D8=C — 인라인 프리셋 3 + 트리거는
     * `chrome-color-trigger` 별도 class 라 이 계수 밖) 채우기 행은 후반 3건(동일 top)이라
     * 마지막 라인으로 검사한다.
     */
    @Test
    fun CY8_insertSolidFillSwatchRowTopPxPinMatchesSpacedByHandCalc() {
        val lines = mockupLinesWithClass(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_SOLID_FILL,
            "chrome-swatch"
        )
        assertWithMessage("CY8 — INSERT_SOLID_FILL chrome-swatch 라인 수(선 프리셋 3 + 채우기 프리셋 3 = 6)가 예상과 다르다")
            .that(lines).hasSize(6)

        assertWithMessage("CY8 — 채우기 스와치 행 top 이 912.632dp(1597.11px) 가 아니다")
            .that(lines.last())
            .contains("top:1597.11px")
    }

    /**
     * CY9 — INSERT_IMAGE_SELECTED "⛶ 자르기" 버튼 top 세로 리듬 목업 px pin(guard-first).
     *
     * Cursor spacedBy(16) 손계산 체인 — spacer(`InsertTab.kt:218`) 후 "테두리"
     * 483.128(CY6 KDoc 근거로 anchor 상향) →(라벨 17.376+16) 세그먼트 top 516.504 →(레이아웃
     * 슬롯 48+16, F-2) "테두리 색상" 580.504 →(라벨 17.376+16) 스와치 행 top 613.88 →(D11=A
     * 인라인 팔레트 행 슬롯 48+16) 값 행 top 677.88 →(값 행도 라벨과 같은 자연 라인박스
     * 17.376+16) 슬라이더 top 711.256 →(레이아웃 슬롯 48+16) "테두리 패턴" 775.256 →(라벨
     * 17.376+16) 세그먼트 top 808.632 →(48+16, F-2) spacer(`InsertTab.kt:234`) top 872.632
     * →(4+16) "⛶ 자르기" 버튼 슬롯 top 892.632, 그 안에서 가시 박스(40dp)가 중앙 정렬되어
     * `(48−40)/2=4.0` 만큼 아래로 밀린 896.632dp = 1569.11px 가 이 버튼 자신의 가시 top 이다
     * (F-2 — 버튼 자기 자신도 outlinedButton 이라 레이아웃 슬롯 대비 중앙 정렬 대상).
     */
    @Test
    fun CY9_insertImageCropButtonTopPxPinMatchesSpacedByHandCalc() {
        val imageSelected = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_IMAGE_SELECTED
        )
        // 자르기 버튼은 Crop SVG 아이콘 + 간격 span + 라벨 순으로 emit 된다 — 라벨 직전
        // 태그는 `</span>` 이므로 `>자르기</div>` 부분 문자열로 그 행을 특정할 수 있다.
        val button = imageSelected.lines().single { ">자르기</div>" in it }

        assertWithMessage("CY9 — 자르기 버튼 행에 Crop 아이콘 path 데이터가 없다(아이콘 소실)")
            .that(button)
            .contains(DesignPreviewChromeMockupGenerator.ICON_D_CROP)

        assertWithMessage("CY9 — INSERT_IMAGE_SELECTED \"⛶ 자르기\" 버튼 top 이 896.632dp(1569.11px) 가 아니다")
            .that(button)
            .contains("top:1569.11px")
    }

    /**
     * [prefix] 로 시작하는 CSS 규칙 선언 라인 하나를 [DesignPreviewChromeMockupGenerator.css]
     * 산출물에서 찾는다 — 각 규칙이 단일 문자열 결합(개행 없음)으로 emit 되므로 `.lines()`
     * 로 정확히 한 줄에 대응한다(CV pin 의 "CSS class 선언 라인" 스코프).
     */
    private fun cssDeclarationLine(prefix: String): String =
        chromeMockup.css().lines().single { it.trimStart().startsWith(prefix) }

    /**
     * CV1 — `.chrome-tab` 타이포 var() 참조 pin(guard-first).
     *
     * Tab titleSmall 14/Medium — 손전사 px 리터럴(13px/700) 이었던 이전 값은 이 pin 이 RED 로
     * 봉인한다. C4 게이트는 신규 CSS 변수 **선언**만 검사하고 참조 롤 정합은 검사하지 않으므로,
     * CV 계열이 그 사각(선언은 맞지만 엉뚱한 롤을 참조하는 경우)을 pin 으로 봉쇄한다.
     */
    @Test
    fun CV1_chromeTabReferencesTitleSmallVars() {
        val line = cssDeclarationLine(".chrome-tab {")
        assertWithMessage("CV1 — .chrome-tab 이 title-small size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-title-small-size)")
        assertWithMessage("CV1 — .chrome-tab 이 title-small line-height var 를 참조하지 않는다")
            .that(line).contains("line-height: var(--md-sys-typescale-title-small-line-height)")
        assertWithMessage("CV1 — .chrome-tab 이 title-small weight var 를 참조하지 않는다")
            .that(line).contains("font-weight: var(--md-sys-typescale-title-small-weight)")
    }

    /**
     * CV2 — `.chrome-label` 타이포 var() 참조 pin(guard-first, weight 교정 행).
     *
     * labelMedium 12/Medium — 손전사 12px, weight 700(Bold 과대 표현) 이었던 이전 값을 이 pin 이
     * RED 로 봉인한다(weight 가 격차 본질이라 size 뿐 아니라 weight 도 pin).
     */
    @Test
    fun CV2_chromeLabelReferencesLabelMediumVars() {
        val line = cssDeclarationLine(".chrome-label {")
        assertWithMessage("CV2 — .chrome-label 이 label-medium size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-label-medium-size)")
        assertWithMessage("CV2 — .chrome-label 이 label-medium weight var 를 참조하지 않는다")
            .that(line).contains("font-weight: var(--md-sys-typescale-label-medium-weight)")
    }

    /** CV3 — `.chrome-sublabel` 타이포 var() 참조 pin(guard-first) — bodySmall 12(구형 11px). */
    @Test
    fun CV3_chromeSublabelReferencesBodySmallVar() {
        val line = cssDeclarationLine(".chrome-sublabel {")
        assertWithMessage("CV3 — .chrome-sublabel 이 body-small size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-small-size)")
    }

    /** CV4 — `.chrome-value` 타이포 var() 참조 pin(guard-first) — bodyMedium 14(구형 13px). */
    @Test
    fun CV4_chromeValueReferencesBodyMediumVar() {
        val line = cssDeclarationLine(".chrome-value {")
        assertWithMessage("CV4 — .chrome-value 가 body-medium size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-medium-size)")
    }

    /**
     * CV5 — `.chrome-segment` 타이포 var() 참조 pin(guard-first, 기본+패턴 세그먼트 인라인
     * 변형 양쪽).
     *
     * 기본 labelLarge 14 는 class 선언에서, 패턴 세그먼트(선/테두리 패턴, `InsertTab.kt:339`/
     * `:544` 명시 labelSmall) 한정 labelSmall 은 대표 사용처 인라인에서 참조한다(css class 가 아닌
     * 콜사이트별 인라인 전환 행이라, 대표 사용처 한 라인만 스코프로 삼는다).
     */
    @Test
    fun CV5_chromeSegmentReferencesLabelLargeAndPatternUsesLabelSmall() {
        val baseLine = cssDeclarationLine(".chrome-segment {")
        assertWithMessage("CV5 — .chrome-segment 가 label-large size var 를 참조하지 않는다")
            .that(baseLine).contains("font-size: var(--md-sys-typescale-label-large-size)")

        val insertDefault = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT
        )
        val patternSegmentLine = insertDefault.lines().single { "class=\"chrome-segment" in it && "실선" in it }
        assertWithMessage("CV5 — INSERT 선 패턴 세그먼트(대표 \"실선\")가 label-small size var 인라인 재정의를 참조하지 않는다")
            .that(patternSegmentLine)
            .contains("font-size: var(--md-sys-typescale-label-small-size)")
    }

    /**
     * CV6 — `.chrome-outlined-btn`/`.chrome-textbutton` 타이포 var() 참조 pin(guard-first).
     *
     * labelLarge 14/Medium — `.chrome-textbutton` 은 구형 700(Bold 과대 표현) 이었던 weight 도
     * 함께 교정한다.
     */
    @Test
    fun CV6_chromeOutlinedBtnAndTextButtonReferenceLabelLargeVars() {
        val outlinedLine = cssDeclarationLine(".chrome-outlined-btn {")
        assertWithMessage("CV6 — .chrome-outlined-btn 이 label-large size var 를 참조하지 않는다")
            .that(outlinedLine).contains("font-size: var(--md-sys-typescale-label-large-size)")

        val textButtonLine = cssDeclarationLine(".chrome-textbutton {")
        assertWithMessage("CV6 — .chrome-textbutton 이 label-large size var 를 참조하지 않는다")
            .that(textButtonLine).contains("font-size: var(--md-sys-typescale-label-large-size)")
        assertWithMessage("CV6 — .chrome-textbutton 이 label-large weight var 를 참조하지 않는다")
            .that(textButtonLine).contains("font-weight: var(--md-sys-typescale-label-large-weight)")
    }

    /** CV7 — `.chrome-dropdown`/`.chrome-textfield` 타이포 var() 참조 pin(guard-first) — bodyLarge 16. */
    @Test
    fun CV7_chromeDropdownAndTextFieldReferenceBodyLargeVar() {
        val dropdownLine = cssDeclarationLine(".chrome-dropdown {")
        assertWithMessage("CV7 — .chrome-dropdown 이 body-large size var 를 참조하지 않는다")
            .that(dropdownLine).contains("font-size: var(--md-sys-typescale-body-large-size)")

        val textFieldLine = cssDeclarationLine(".chrome-textfield {")
        assertWithMessage("CV7 — .chrome-textfield 가 body-large size var 를 참조하지 않는다")
            .that(textFieldLine).contains("font-size: var(--md-sys-typescale-body-large-size)")
    }

    /** CV8 — `.chrome-shape-btn` 라벨 타이포 var() 참조 pin(guard-first) — labelSmall 11. */
    @Test
    fun CV8_chromeShapeBtnReferencesLabelSmallVar() {
        val line = cssDeclarationLine(".chrome-shape-btn {")
        assertWithMessage("CV8 — .chrome-shape-btn 이 label-small size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-label-small-size)")
    }

    /**
     * CV9 — `.chrome-dialog-title` 타이포 var() 참조 pin(guard-first) —
     * headlineSmall 24(구형 18px/700, Bold 과대 표현).
     */
    @Test
    fun CV9_chromeDialogTitleReferencesHeadlineSmallVar() {
        val line = cssDeclarationLine(".chrome-dialog-title {")
        assertWithMessage("CV9 — .chrome-dialog-title 이 headline-small size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-headline-small-size)")
        assertWithMessage("CV9 — .chrome-dialog-title 이 headline-small line-height var 를 참조하지 않는다")
            .that(line).contains("line-height: var(--md-sys-typescale-headline-small-line-height)")
    }

    /** CV10 — `.chrome-dialog-text` 타이포 var() 참조 pin(guard-first) — bodyMedium 14(구형 13px). */
    @Test
    fun CV10_chromeDialogTextReferencesBodyMediumVar() {
        val line = cssDeclarationLine(".chrome-dialog-text {")
        assertWithMessage("CV10 — .chrome-dialog-text 가 body-medium size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-medium-size)")
    }

    /**
     * CV11 — `.chrome-menu-item` 타이포 var() 참조 pin(guard-first) — labelLarge 14/Medium.
     *
     * 이 목업이 미러하는 실 element 컨텍스트 메뉴는 [SelectedElementContextMenu](`Surface` +
     * `Column` of `TextButton`, CD8/F-11)이고, M3 Button 계열 라벨은
     * `ProvideTextStyle(labelLarge)` 를 소비한다(`DropdownMenuItem` 해석을 취하더라도
     * `MenuKt.DropdownMenuItemContent` 가 labelLarge 를 소비해 동일 결론 — javap 실측).
     * `ListTokens.ListItemLabelTextFont`(BodyLarge, `ListItem` 컴포넌트 토큰) 오귀속으로
     * body-large 16 을 참조하던 이전 값은 이 pin 이 RED 로 봉인한다(weight 격차 —
     * Regular↔Medium — 도 함께 pin).
     */
    @Test
    fun CV11_chromeMenuItemReferencesLabelLargeVars() {
        val line = cssDeclarationLine(".chrome-menu-item {")
        assertWithMessage("CV11 — .chrome-menu-item 이 label-large size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-label-large-size)")
        assertWithMessage("CV11 — .chrome-menu-item 이 label-large weight var 를 참조하지 않는다")
            .that(line).contains("font-weight: var(--md-sys-typescale-label-large-weight)")
    }

    /**
     * CV12 — LIBRARY AppBar 제목 타이포 var() 참조 pin(guard-first) — titleLarge 22(구형 20px/700
     * 하드코딩). `chrome-appbar` 인라인 전환 행이라 css class 가 아닌 `stageContent(LIBRARY)`
     * 산출물 라인을 스코프로 한다(css class 가 아닌 콜사이트 인라인 전환 행이라, 대표 사용처
     * 한 라인만 스코프로 삼는다).
     */
    @Test
    fun CV12_libraryAppBarTitleReferencesTitleLargeVars() {
        val library = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY
        )
        val line = library.lines().single { ">라이브러리</div>" in it }
        assertWithMessage("CV12 — LIBRARY AppBar 제목이 title-large size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-title-large-size)")
        assertWithMessage("CV12 — LIBRARY AppBar 제목이 title-large weight var 를 참조하지 않는다")
            .that(line).contains("font-weight: var(--md-sys-typescale-title-large-weight)")
    }

    /**
     * CV13 — LIBRARY 카드 이름 타이포 var() 참조 pin(guard-first) — bodyMedium 14.
     * `.chrome-card-meta` 기본값(override 없는 콜사이트가 카드 이름 유일)을 스코프로 한다 —
     * 파일 크기·수정일 행은 각자 body-small typescale var 를 인라인으로 참조해 무영향이다.
     */
    @Test
    fun CV13_libraryCardNameReferencesBodyMediumVar() {
        val line = cssDeclarationLine(".chrome-card-meta {")
        assertWithMessage("CV13 — .chrome-card-meta 기본값이 body-medium size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-medium-size)")
    }

    /**
     * CV14 — LIBRARY_EMPTY 제목/부제 타이포 var() 참조 pin(guard-first) — headlineSmall 24
     * (구형 22px/700) + bodyMedium 14(구형 14px, 그대로였으나 var 미참조). 두 서브파트를
     * 하나의 pin 에 담는다(행당 대표 1핀 원칙 — CV5 의 2-서브파트 선례와 동형).
     */
    @Test
    fun CV14_libraryEmptyTitleAndSubtitleReferenceHeadlineSmallAndBodyMediumVars() {
        val libraryEmpty = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY_EMPTY
        )
        val titleLine = libraryEmpty.lines().single { ">문서가 없습니다</div>" in it }
        assertWithMessage("CV14 — LIBRARY_EMPTY 제목이 headline-small size var 를 참조하지 않는다")
            .that(titleLine).contains("font-size: var(--md-sys-typescale-headline-small-size)")

        val subtitleLine = libraryEmpty.lines().single { "새 문서를 만들어 시작하세요</div>" in it }
        assertWithMessage("CV14 — LIBRARY_EMPTY 부제가 body-medium size var 를 참조하지 않는다")
            .that(subtitleLine).contains("font-size: var(--md-sys-typescale-body-medium-size)")
    }

    /**
     * CV15 — `.chrome-thumb-page` 타이포 var() 참조 pin(guard-first) — titleLarge 22
     * (구형 13px 손근사). 실 대응물은 `ThumbnailItem.kt:67`
     * `Text(pageNumber, style = MaterialTheme.typography.titleLarge)` 다(D60).
     */
    @Test
    fun CV15_chromeThumbPageReferencesTitleLargeVar() {
        val line = cssDeclarationLine(".chrome-thumb-page {")
        assertWithMessage("CV15 — .chrome-thumb-page 가 title-large size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-title-large-size)")
    }

    /**
     * CV16 — `.chrome-dialog-field` 타이포 var() 참조 pin(guard-first) — bodyLarge 16
     * (구형 13px 손근사). 실 대응물은 [RenameDialog] 의 `OutlinedTextField` 이고, M3
     * `OutlinedTextFieldTokens.InputFont` = bodyLarge(javap 실측 — `.chrome-textfield`/
     * `.chrome-dropdown` 과 동일 var, D60).
     */
    @Test
    fun CV16_chromeDialogFieldReferencesBodyLargeVar() {
        val line = cssDeclarationLine(".chrome-dialog-field {")
        assertWithMessage("CV16 — .chrome-dialog-field 가 body-large size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-large-size)")
    }

    /**
     * CV17 — `.chrome-snackbar` 타이포 var() 참조 pin(guard-first) — bodyMedium 14
     * (구형 13px 손근사). 실 Snackbar 는 표준 M3 `SnackbarHost`(`EditorScreen.kt:936`) 이고
     * `SnackbarTokens.SupportingTextFont` = bodyMedium(javap 실측, D60).
     */
    @Test
    fun CV17_chromeSnackbarReferencesBodyMediumVar() {
        val line = cssDeclarationLine(".chrome-snackbar {")
        assertWithMessage("CV17 — .chrome-snackbar 가 body-medium size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-medium-size)")
    }

    /**
     * CV18 — LIBRARY 카드 파일 크기 행 타이포 var() 참조 pin(guard-first) — bodySmall 12
     * (구형 11px 손근사). 실 대응물은 `LibraryItemCard.kt:333`
     * `Text(formatFileSize(...), style = MaterialTheme.typography.bodySmall)` 다(D60). 표본
     * 데이터의 첫 카드 파일 크기("1.2 MB")가 유일한 콜사이트 앵커다.
     */
    @Test
    fun CV18_libraryCardFileSizeReferencesBodySmallVar() {
        val library = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY
        )
        val line = library.lines().single { ">1.2 MB</div>" in it }
        assertWithMessage("CV18 — LIBRARY 카드 파일 크기 행이 body-small size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-small-size)")
    }

    /**
     * CV19 — LIBRARY 카드 수정일 행 타이포 var() 참조 pin(guard-first) — bodySmall 12
     * (구형 11px 손근사). 실 대응물은 `LibraryItemCard.kt:340`
     * `Text(formatModifiedAt(...), style = MaterialTheme.typography.bodySmall)` 다(D60). 표본
     * 데이터의 첫 카드 수정일("2026-07-20")이 유일한 콜사이트 앵커다.
     */
    @Test
    fun CV19_libraryCardModifiedDateReferencesBodySmallVar() {
        val library = chromeMockup.stageContent(
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY
        )
        val line = library.lines().single { ">2026-07-20</div>" in it }
        assertWithMessage("CV19 — LIBRARY 카드 수정일 행이 body-small size var 를 참조하지 않는다")
            .that(line).contains("font-size: var(--md-sys-typescale-body-small-size)")
    }

    /**
     * CS1 — `EditorScreen.kt` 소스 텍스트에서 `.width(120.dp)`(페이지 썸네일 패널)와
     * `.width(240.dp)`(Toolbar 패널) 리터럴이 각각 파일 내 유일함을 검사한다(force-text 소스 앵커).
     *
     * 실 노드 측정이 아니라 소스 텍스트 정적 검사다 — `EditorScreen` 은 Koin/ViewModel 3종 +
     * `EditorDependencies` 결선이 필요해 단독 조성 선례가 없고, 두
     * 패널 폭이 이 두 콜사이트에만 존재한다는 사실 자체가 CD1~CD7 가 사용하는 240dp fixture
     * 폭의 근거다 — fixture 폭은 이 앵커로 고정된 값의 재사용이며 독립 검증이 아니다.
     *
     * 경로는 Gradle Test 작업 디렉터리(모듈 루트) 기준 상대 경로 `src/main/java/...` 로
     * 해석한다(선례 [com.starpiece.docunote.presentation.gesture.GesturePurityGateTest]).
     */
    @Test
    fun CS1_editorScreenPanelWidthLiteralsAreUnique() {
        val editorScreenSource = File(
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt"
        ).readText()

        assertWithMessage("EditorScreen.kt 에 .width(120.dp) 리터럴이 유일하지 않다 — 썸네일 패널 폭 앵커 훼손")
            .that(Regex("""\.width\(120\.dp\)""").findAll(editorScreenSource).count())
            .isEqualTo(1)

        assertWithMessage("EditorScreen.kt 에 .width(240.dp) 리터럴이 유일하지 않다 — Toolbar 패널 폭 앵커 훼손")
            .that(Regex("""\.width\(240\.dp\)""").findAll(editorScreenSource).count())
            .isEqualTo(1)
    }

    /**
     * CS2 — `LibraryScreen.kt` 소스 텍스트에서 Library 그리드 파라미터 리터럴
     * (`GridCells.Adaptive(minSize = 160.dp)` 1건 · `PaddingValues(12.dp)` 1건 ·
     * `spacedBy(12.dp)` 2건 — 세로/가로 Arrangement)이 정확한 건수로 존재함을 검사한다
     * (force-text 소스 앵커, [CS1_editorScreenPanelWidthLiteralsAreUnique] 계보).
     *
     * 생성기 mirror 상수(`LIBRARY_GRID_MIN_CELL_DP`/`LIBRARY_GRID_GAP_DP`)와 DS4
     * ([LibraryAdaptiveColumnRealNodeTest]) fixture 가 이 리터럴들을 손전사 미러하므로,
     * 실소스의 minSize/spacing 이 변경되면 이 앵커가 먼저 RED 로 desync 를 드러낸다 —
     * 출처 주석만으로는 조용한 표류를 막지 못하는 공백을 메운다.
     */
    @Test
    fun CS2_libraryScreenGridParameterLiteralsAreAnchored() {
        val libraryScreenSource = File(
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt"
        ).readText()

        assertWithMessage(
            "LibraryScreen.kt 에 GridCells.Adaptive(minSize = 160.dp) 리터럴이 유일하지 않다 — " +
                "Library 그리드 minSize 앵커 훼손"
        ).that(Regex("""GridCells\.Adaptive\(minSize = 160\.dp\)""").findAll(libraryScreenSource).count())
            .isEqualTo(1)

        assertWithMessage("LibraryScreen.kt 에 PaddingValues(12.dp) 리터럴이 유일하지 않다 — contentPadding 앵커 훼손")
            .that(Regex("""PaddingValues\(12\.dp\)""").findAll(libraryScreenSource).count())
            .isEqualTo(1)

        assertWithMessage("LibraryScreen.kt 의 spacedBy(12.dp) 리터럴이 2건(세로·가로 Arrangement)이 아니다 — 그리드 간격 앵커 훼손")
            .that(Regex("""spacedBy\(12\.dp\)""").findAll(libraryScreenSource).count())
            .isEqualTo(2)
    }

    private companion object {
        /**
         * DRAW 인라인 팔레트 행의 목업 top(base 밀도 CSS px) — 실행 결과 손전사(D24=A).
         * DRAW 탭 고유의 세로 리듬 파생값이라 CM1(HOME)과 값이 다르다.
         */
        const val DRAW_SWATCH_ROW_TOP_PX = "592.86"
    }
}
