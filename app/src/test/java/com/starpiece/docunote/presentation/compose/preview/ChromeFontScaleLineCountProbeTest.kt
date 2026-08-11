package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.DrawTab
import com.starpiece.docunote.presentation.compose.toolbar.InsertTab
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTab
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * EN-2 (부분) — 계급 A(텍스트-랩 성장) 행 lineCount(fs) 전수 실측 probe.
 *
 * [ToolbarPanelFontScaleProbeTest](RT-1, fontScale 축)와 [SwitchRowWrapPreProbeTest](RT-3
 * subtitle, width 축)가 각각 독립 축으로 확인한 "이 Robolectric 환경은 텍스트 폭 제약 기반
 * 자동 wrap 을 계산하지 않는다"는 구조적 한계를, 이 클래스는 계급 A 나머지 전 인스턴스
 * (RT-3 4 + RT-4 18 + RT-8 3 —
 * [ChromeFontScaleLineCounts.ROW_COUNT] − RT-1 4행 = 25행)로 fontScale 9단계 전 구간
 * 확장 재확인한다.
 *
 * **실측 결과: 예외 없음.** 240dp 프로덕션 폭 fixture 에서 fontScale 0.8~2.0 전 구간,
 * 계급 A 전 인스턴스가 `lineCount == 1` 을 고정 보고한다 — 가장 긴 라벨(Segmented "압력
 * 펜" 3자, switchRow 설명문 19자)도 fontScale=2.0 에서 wrap 되지 않는다. 이는
 * [ChromeFontScaleLineCounts] 전 셀이 `DEVICE` provenance 인 이유다 — `ROBOLECTRIC`
 * provenance 셀은 계급 A 에 0건이다(이 실측으로 확정).
 *
 * 이 클래스가 실행하는 것은 그래서 "실노드 vs 표 리터럴 parity 단언"(`ROBOLECTRIC` 셀
 * 대조 — 대상 0건이라 공집합)이 아니라, **그 공집합 자체가 옳다는 것을 매 fontScale 에서
 * 재확인하는 회귀 감지**다 — `lineCount == 1` 편차가 생기면(이 환경의 wrap 계산 능력이
 * 바뀐 신호), 그 셀은 `ROBOLECTRIC` 으로 전환해야 하는 새 사실이 생겼다는 뜻이며 이
 * 테스트가 즉시 RED 로 알린다. 계급 B 는 [ChromeFontScaleClassBHeightRegressionPinTest]
 * 가 별도 담당한다(해석 모델 delta parity 는 그 실측에서 불성립 확인 — 실 노드 h(fs) 곡선
 * 자체를 회귀 pin).
 *
 * # 그룹 편성 — `setContent` 1회/테스트 제약
 *
 * `AndroidComposeTestRule.setContent` 는 테스트당 1회만 허용된다. 세 그룹으로 나눠 그룹
 * 내부는 텍스트 충돌이 없는 컴포저블만 한 `Column` 에 동시 호스팅한다:
 *
 * - **그룹 1** ([DrawTab] + [LayoutTab] + [InsertTab] 기본 상태) — 세 컴포저블의 라벨
 *   텍스트 전수가 상호 배타적임을 소스로 확인(펜 타입/스위치 문구 vs 세로·가로 vs 도형
 *   패턴·채우기·버튼 라벨). RT-3 4 + RT-4 pentype 4 + RT-4 orientation 2 + RT-4
 *   shapeLineDash 4 + RT-4 shapeFillType 2 + RT-8 페이지나누기·이미지삽입 2 = 18행.
 * - **그룹 2** ([InsertTab] Image 선택·테두리 없음, `ImageStyle(border = null)`) — 테두리
 *   토글("없음"/"있음") + 자르기 버튼. 3행.
 * - **그룹 3** ([InsertTab] Image 선택·테두리 있음, `ImageStyle(border = LineStyle())`) —
 *   테두리 패턴 Segmented("실선"/"파선"/"점선"/"혼합"). 4행. (그룹 2 의 토글/자르기 텍스트도
 *   이 상태에 여전히 존재하나 이미 그룹 2 가 측정했으므로 재조회하지 않는다 — 중복 등재
 *   방지, 충돌은 없음 — 별도 테스트/컴포지션이라 그룹 2 와 상호 간섭 없음.)
 *
 * 세 그룹 모두 페이지 나누기/이미지 삽입 버튼·도형 grid 는 잔존한다(`InsertTab.kt:122-129`
 * KDoc "직교한 액션") — 그룹 1 만 이 둘을 대표 측정한다(중복 배제).
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + 클래스 레벨 `@Config(qualifiers = "w1280dp-h1280dp-land")`
 * (확대 창 선례 — `ChromeControlDimensionParityTest`/`ToolbarPanelFontScaleProbeTest` 동형)
 * + 메서드 레벨 `@Config(fontScale = …)` 9단계. 각 컴포저블은 `Modifier.width(240.dp)` 로
 * 단독 호스팅한다(호스팅 선례 `ChromeControlDimensionParityTest.kt:118-170`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class ChromeFontScaleLineCountProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * `useUnmergedTree = true` 로 질의하고 두 구조 단언을 수행한다 — 병합 트리 질의는
     * `mergeDescendants` 조상 노드를 반환할 수 있어 개별 텍스트 조회 의도와 어긋난다. ①
     * [GetTextLayoutResult] 결과가 정확히 1건인지(병합 노드는 자식 수만큼 반환할 수 있다) ②
     * 조회된 노드 자신의 텍스트가 질의 문자열과 같은지(병합 노드는 자식 텍스트가 이어붙는다).
     */
    private fun lineCountOf(text: String): Int {
        val node = composeTestRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val ownText = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(separator = "") { it.text }
        assertWithMessage(
            "질의 문자열(\"$text\") 로 찾은 노드 자신의 텍스트(\"$ownText\") 가 질의와 다르다 — " +
                "병합 노드가 반환돼 자식 텍스트가 합쳐졌을 가능성이 있다"
        ).that(ownText).isEqualTo(text)

        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("\"$text\" 텍스트 노드에 GetTextLayoutResult 액션이 없다")
        val results = mutableListOf<TextLayoutResult>()
        action.action?.invoke(results)
        assertWithMessage(
            "\"$text\" 조회에서 TextLayoutResult 가 정확히 1건이 아니다(${results.size}건) — " +
                "병합 노드가 반환돼 자식들의 레이아웃이 함께 딸려온 것일 수 있다"
        ).that(results.size).isEqualTo(1)
        return results.single().lineCount
    }

    /**
     * provenance 별로 단언 대상을 분리한다(D73 의 범주 오류 차단을 스키마가 아니라 게이트
     * 수준에서 물질화):
     *
     * - `ROBOLECTRIC` 셀 — 표 리터럴과 실 노드의 parity 를 단언한다(이 환경이 그 셀의 진실
     *   원천일 때만 성립하는 대조).
     * - `DEVICE_OBSERVED`/`DEVICE_HARNESS`/`DEVICE_EXTRAPOLATED`/`DEVICE_PROVISIONAL` 셀 — 표
     *   값(실기기 진실 원천 값 또는 잠정값, 1 이 아닐 수 있다)에 실 노드 측정을 **커플링하지
     *   않는다**. 대신 "이 환경은 width 기반 자동 wrap 을 계산하지 않는다"는 환경 불변식
     *   (`measured == 1`)만 회귀 감지한다 — 확정 여부·진실 원천 종류는 표 값의 신뢰도 축일 뿐
     *   이 환경 불변식과 무관하다(4분류 모두 동형 처리 — `DEVICE_HARNESS`/`DEVICE_EXTRAPOLATED`
     *   신설도 이 환경 불변식 판정을 바꾸지 않는다). 실기기 캡처로 셀이 `PROVISIONAL`→
     *   `HARNESS`/`OBSERVED` 로 전환되고 값이 2 로 정정되어도 이 probe 는 무풍이고(허위 RED
     *   없음), 이 환경의 wrap 계산 능력이 바뀌면 즉시 RED 로 ROBOLECTRIC 전환 검토를 알린다.
     * - `ANALYTIC` 셀 — 계급 A 표에 존재해서는 안 되는 범주라 즉시 실패한다.
     *
     * 4분기 전부를 열거하며 `else` 로 뭉치지 않는다 — 243셀이 `PROVISIONAL`→`HARNESS` 로
     * 전사될 때 blanket `else` 였다면 그 243셀이 이 환경 불변식 검사에서 무음 이탈했을
     * 것이다(신규 provenance 값이 게이트 분기에 명시 등재되지 않은 채 조용히 통과하는
     * 경로를 구조로 봉쇄).
     */
    private fun assertCell(rowId: String, fsToken: Int, measuredLineCount: Int) {
        val cell = ChromeFontScaleLineCounts.table.getValue(rowId).getValue(fsToken)
        when (cell.provenance) {
            GeometryCellProvenance.ROBOLECTRIC -> assertWithMessage(
                "\"$rowId\" lineCount(fs=$fsToken) 실측(${measuredLineCount})이 ROBOLECTRIC 표 값" +
                    "(${cell.lineCount})과 다르다 — 표 정정 또는 회귀"
            )
                .that(measuredLineCount)
                .isEqualTo(cell.lineCount)
            GeometryCellProvenance.DEVICE_OBSERVED,
            GeometryCellProvenance.DEVICE_HARNESS,
            GeometryCellProvenance.DEVICE_EXTRAPOLATED,
            GeometryCellProvenance.DEVICE_PROVISIONAL -> assertWithMessage(
                "\"$rowId\" (fs=$fsToken) 실측 lineCount(${measuredLineCount})가 1 이 아니다 — 이 환경의 " +
                    "wrap 미재현 불변식이 이 셀에서 깨졌다(ROBOLECTRIC 전환 검토 신호). ${cell.provenance} 표 값" +
                    "(${cell.lineCount})은 실기기 진실 원천(확정 또는 잠정) 값이라 이 측정과 대조하지 않는다"
            )
                .that(measuredLineCount)
                .isEqualTo(1)
            GeometryCellProvenance.ANALYTIC ->
                error("계급 A 표에 ANALYTIC 셀이 있다 — 범주 오류: $rowId(fs=$fsToken)")
        }
    }

    /**
     * 표 구조 census — 행 수가 [ChromeFontScaleLineCounts.ROW_COUNT] 와 일치하고(상수 drift
     * 차단), `ROBOLECTRIC` provenance 셀이 0건임을 명시 단언한다(공집합 자체가 실측 결론이다 —
     * 셀을 ROBOLECTRIC 으로 전환하는 순간 이 pin 을 의식적으로 갱신해야 한다).
     */
    @Test
    fun tableCensus_rowCountMatchesAndRobolectricProvenanceIsEmpty() {
        assertWithMessage("표 행 수가 ROW_COUNT census 상수와 다르다 — 상수 또는 표 갱신 누락")
            .that(ChromeFontScaleLineCounts.table)
            .hasSize(ChromeFontScaleLineCounts.ROW_COUNT)

        val robolectricCells = ChromeFontScaleLineCounts.table.values
            .flatMap { it.values }
            .count { it.provenance == GeometryCellProvenance.ROBOLECTRIC }
        assertWithMessage(
            "ROBOLECTRIC provenance 셀이 생겼다 — 이 환경의 wrap 재현 능력이 바뀐 신호이며, " +
                "assertCell 의 provenance 분기·이 pin 을 함께 의식적으로 갱신하라"
        )
            .that(robolectricCells)
            .isEqualTo(0)
    }

    /**
     * DEVICE 4분류 세분화의 confirmation census — 29행 전체가 실기기 진실 원천으로 확정됐고
     * 원천 종류가 셀 단위로 갈린다: 11행(99셀)은 실기기 screencap 직접 판독
     * ([DEVICE_OBSERVED] — `tabs.insert`/`tabs.layout` 재관측 2행 + 수동 캡처 9행),
     * 18행(162셀)은 androidTest 계측 하니스 산출([DEVICE_HARNESS]). [DEVICE_PROVISIONAL]/
     * [DEVICE_EXTRAPOLATED] 는 0건이 이 시점의 실측 결론이다 — 공집합 자체가 결론이라
     * `ROBOLECTRIC` 0건 pin([tableCensus_rowCountMatchesAndRobolectricProvenanceIsEmpty])과
     * 동형으로 명시 단언한다. [ChromeFontScaleLineCounts.provisionalCells] 가 잠정 셀을
     * patch 시점마다 자동 재산출하므로, 이 pin 은 향후 신규 행 추가 시 미확정 잔여가 무음으로
     * 누적되지 않는지 감지하는 기준점으로 남는다.
     */
    @Test
    fun provenanceSplit_deviceFourWayCellCountsMatchCensus() {
        val allCells = ChromeFontScaleLineCounts.table.values.flatMap { it.values }
        val observedCount = allCells.count { it.provenance == GeometryCellProvenance.DEVICE_OBSERVED }
        val harnessCount = allCells.count { it.provenance == GeometryCellProvenance.DEVICE_HARNESS }
        val extrapolatedCount = allCells.count { it.provenance == GeometryCellProvenance.DEVICE_EXTRAPOLATED }
        val provisionalCount = allCells.count { it.provenance == GeometryCellProvenance.DEVICE_PROVISIONAL }

        assertWithMessage("DEVICE_OBSERVED 셀 수(screencap 직접 판독 11행 x fs 9)")
            .that(observedCount).isEqualTo(99)
        assertWithMessage("DEVICE_HARNESS 셀 수(계측 하니스 산출 18행 x fs 9)")
            .that(harnessCount).isEqualTo(162)
        assertWithMessage("DEVICE_EXTRAPOLATED 셀 수(하니스 정상 경로에서 0건이 목표 상태)")
            .that(extrapolatedCount).isEqualTo(0)
        assertWithMessage("DEVICE_PROVISIONAL 셀 수(표 patch 후 0건이 실측 결론)")
            .that(provisionalCount).isEqualTo(0)
        assertWithMessage("4분류 총합이 표 전체 셀 수(29행 x fs 9 = 261)와 다르다")
            .that(observedCount + harnessCount + extrapolatedCount + provisionalCount).isEqualTo(261)

        val provisionalCells = ChromeFontScaleLineCounts.provisionalCells()
        assertWithMessage("잠정 셀 기계 열거 결과 수가 provenance 카운트와 다르다")
            .that(provisionalCells).hasSize(provisionalCount)
        assertWithMessage("tabs.insert/tabs.layout(확정 2행) 이 잠정 셀 열거에 잘못 섞여 있다")
            .that(provisionalCells.map { it.first }.toSet())
            .containsNoneOf("tabs.insert", "tabs.layout")
    }

    /** 그룹 1 — [DrawTab] + [LayoutTab] + [InsertTab](기본 상태) 동시 호스팅, 18행. */
    private fun probeGroup1(fsToken: Int) {
        assertFsTokenMatchesActiveFontScale(fsToken)
        composeTestRule.setContent {
            DocunoteTheme {
                Column {
                    DrawTab(
                        currentInputMode = InputMode.HandwritingInput,
                        currentPenConfig = PenConfig.default(),
                        fingerAsPenEnabled = true,
                        onInputModeChanged = {},
                        onPenConfigChanged = {},
                        onFingerAsPenEnabledChanged = {},
                        modifier = Modifier.width(240.dp)
                    )
                    LayoutTab(
                        currentPageSettings = PageSettings(),
                        onPageSettingsChanged = {},
                        onFocusClaimChanged = {},
                        modifier = Modifier.width(240.dp)
                    )
                    InsertTab(
                        currentInputMode = InputMode.TextInput,
                        selectedShapeType = ShapeType.RECTANGLE,
                        currentShapeStyle = ShapeStyle.DEFAULT,
                        onShapeTypeChanged = {},
                        onShapeStyleChanged = {},
                        modifier = Modifier.width(240.dp)
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        assertCell("draw.switch0.title", fsToken, lineCountOf("손글씨 입력 모드"))
        assertCell("draw.switch0.subtitle", fsToken, lineCountOf("활성화 시 화면 터치로 손글씨 입력"))
        assertCell("draw.switch4.title", fsToken, lineCountOf("스타일러스 펜만 사용"))
        assertCell("draw.switch4.subtitle", fsToken, lineCountOf("터치 입력 무시 (향후 구현 예정)"))
        assertCell("draw.pentype.pen", fsToken, lineCountOf("펜"))
        assertCell("draw.pentype.pressurePen", fsToken, lineCountOf("압력 펜"))
        assertCell("draw.pentype.highlighter", fsToken, lineCountOf("형광펜"))
        assertCell("draw.pentype.eraser", fsToken, lineCountOf("지우개"))
        assertCell("layout.orientation.portrait", fsToken, lineCountOf("세로"))
        assertCell("layout.orientation.landscape", fsToken, lineCountOf("가로"))
        assertCell("insert.pageBreakButton", fsToken, lineCountOf("페이지 나누기"))
        assertCell("insert.imageInsertButton", fsToken, lineCountOf("갤러리에서 선택"))
        assertCell("insert.shapeLineDash.solid", fsToken, lineCountOf("실선"))
        assertCell("insert.shapeLineDash.dash", fsToken, lineCountOf("파선"))
        assertCell("insert.shapeLineDash.dot", fsToken, lineCountOf("점선"))
        assertCell("insert.shapeLineDash.dashDot", fsToken, lineCountOf("혼합"))
        assertCell("insert.shapeFillType.none", fsToken, lineCountOf("없음"))
        assertCell("insert.shapeFillType.solid", fsToken, lineCountOf("단색"))
    }

    /** 그룹 2 — [InsertTab] Image 선택·테두리 없음, 3행. */
    private fun probeGroup2(fsToken: Int) {
        assertFsTokenMatchesActiveFontScale(fsToken)
        composeTestRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.RECTANGLE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = {},
                    selectedImageStyle = ImageStyle(border = null),
                    onImageStyleChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()

        assertCell("insert.imageBorderToggle.none", fsToken, lineCountOf("없음"))
        assertCell("insert.imageBorderToggle.exists", fsToken, lineCountOf("있음"))
        assertCell("insert.cropToggleButton", fsToken, lineCountOf("자르기"))
    }

    /** 그룹 3 — [InsertTab] Image 선택·테두리 있음, 4행. */
    private fun probeGroup3(fsToken: Int) {
        assertFsTokenMatchesActiveFontScale(fsToken)
        composeTestRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.RECTANGLE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = {},
                    selectedImageStyle = ImageStyle(border = LineStyle()),
                    onImageStyleChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeTestRule.waitForIdle()

        assertCell("insert.imageBorderDash.solid", fsToken, lineCountOf("실선"))
        assertCell("insert.imageBorderDash.dash", fsToken, lineCountOf("파선"))
        assertCell("insert.imageBorderDash.dot", fsToken, lineCountOf("점선"))
        assertCell("insert.imageBorderDash.dashDot", fsToken, lineCountOf("혼합"))
    }

    @Config(fontScale = 0.8f)
    @Test
    fun group1_fontScale080_lineCountFixedAtOne() = probeGroup1(80)

    @Config(fontScale = 0.9f)
    @Test
    fun group1_fontScale090_lineCountFixedAtOne() = probeGroup1(90)

    @Config(fontScale = 1.0f)
    @Test
    fun group1_fontScale100_lineCountFixedAtOne() = probeGroup1(100)

    @Config(fontScale = 1.08f)
    @Test
    fun group1_fontScale108_lineCountFixedAtOne() = probeGroup1(108)

    @Config(fontScale = 1.15f)
    @Test
    fun group1_fontScale115_lineCountFixedAtOne() = probeGroup1(115)

    @Config(fontScale = 1.3f)
    @Test
    fun group1_fontScale130_lineCountFixedAtOne() = probeGroup1(130)

    @Config(fontScale = 1.5f)
    @Test
    fun group1_fontScale150_lineCountFixedAtOne() = probeGroup1(150)

    @Config(fontScale = 1.7f)
    @Test
    fun group1_fontScale170_lineCountFixedAtOne() = probeGroup1(170)

    @Config(fontScale = 2.0f)
    @Test
    fun group1_fontScale200_lineCountFixedAtOne() = probeGroup1(200)

    @Config(fontScale = 0.8f)
    @Test
    fun group2_fontScale080_lineCountFixedAtOne() = probeGroup2(80)

    @Config(fontScale = 0.9f)
    @Test
    fun group2_fontScale090_lineCountFixedAtOne() = probeGroup2(90)

    @Config(fontScale = 1.0f)
    @Test
    fun group2_fontScale100_lineCountFixedAtOne() = probeGroup2(100)

    @Config(fontScale = 1.08f)
    @Test
    fun group2_fontScale108_lineCountFixedAtOne() = probeGroup2(108)

    @Config(fontScale = 1.15f)
    @Test
    fun group2_fontScale115_lineCountFixedAtOne() = probeGroup2(115)

    @Config(fontScale = 1.3f)
    @Test
    fun group2_fontScale130_lineCountFixedAtOne() = probeGroup2(130)

    @Config(fontScale = 1.5f)
    @Test
    fun group2_fontScale150_lineCountFixedAtOne() = probeGroup2(150)

    @Config(fontScale = 1.7f)
    @Test
    fun group2_fontScale170_lineCountFixedAtOne() = probeGroup2(170)

    @Config(fontScale = 2.0f)
    @Test
    fun group2_fontScale200_lineCountFixedAtOne() = probeGroup2(200)

    @Config(fontScale = 0.8f)
    @Test
    fun group3_fontScale080_lineCountFixedAtOne() = probeGroup3(80)

    @Config(fontScale = 0.9f)
    @Test
    fun group3_fontScale090_lineCountFixedAtOne() = probeGroup3(90)

    @Config(fontScale = 1.0f)
    @Test
    fun group3_fontScale100_lineCountFixedAtOne() = probeGroup3(100)

    @Config(fontScale = 1.08f)
    @Test
    fun group3_fontScale108_lineCountFixedAtOne() = probeGroup3(108)

    @Config(fontScale = 1.15f)
    @Test
    fun group3_fontScale115_lineCountFixedAtOne() = probeGroup3(115)

    @Config(fontScale = 1.3f)
    @Test
    fun group3_fontScale130_lineCountFixedAtOne() = probeGroup3(130)

    @Config(fontScale = 1.5f)
    @Test
    fun group3_fontScale150_lineCountFixedAtOne() = probeGroup3(150)

    @Config(fontScale = 1.7f)
    @Test
    fun group3_fontScale170_lineCountFixedAtOne() = probeGroup3(170)

    @Config(fontScale = 2.0f)
    @Test
    fun group3_fontScale200_lineCountFixedAtOne() = probeGroup3(200)
}
