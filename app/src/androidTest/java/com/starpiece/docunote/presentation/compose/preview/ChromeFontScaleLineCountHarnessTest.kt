package com.starpiece.docunote.presentation.compose.preview

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.application.viewstate.FormattingViewState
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
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarRenderingState
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.AfterClass
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/**
 * D88=A — `ChromeFontScaleLineCounts` 27행(RT-1 잠정 2 + 그룹 1~3 25)의 lineCount(fs) truth 를
 * 실기기 계측으로 채취하는 androidTest 하니스.
 *
 * # fs 주입(D88=A) — `LocalDensity` override, 전역 Configuration 비참조
 *
 * `Density(context.createConfigurationContext(Configuration(base).apply { fontScale = f }))` 로
 * 구성한 실 [Density] 를 `CompositionLocalProvider(LocalDensity provides density)` 로 각 fixture
 * 서브트리에 주입한다. `Density(Context)` 는 [FontScaleConverterFactory] 를 내부 소비해 앱이
 * 실제로 의존하는 값 SSoT 사슬(`DesignPreviewProfile.kt:83-96`)과 동일 비선형 사상을 따른다.
 *
 * **금지 축**: `Density(density, fontScale)` 선형 생성자 사용 금지 — 이 생성자는
 * [FontScaleConverterFactory] 를 소비하지 않아 fontScale≥1.03 비선형 구간에서 실기기와
 * 분기한다. [verifyContinuousAxis] (교정 witness 축②) 가 이 오배선을 fs≥1.03 첫 토큰에서 즉시
 * RED 로 검출한다.
 *
 * # fixture — 29행, `Modifier.width(FIXTURE_WIDTH_DP.dp)` 폭 SSoT
 *
 * [ChromeFontScaleLineCountProbeTest] 그룹 1~3(25행, Robolectric)을 이식하고, RT-1
 * [ToolbarPanel] 실 컴포저블을 신규 호스팅해 HOME/DRAW/INSERT/LAYOUT 4탭 라벨을 더한다(총
 * 29행). lineCount 오라클은 probe 와 동일한 실 노드 `GetTextLayoutResult.lineCount` 다. 이식은
 * fixture 컴포저블과 조회 헬퍼에 한정한다 — probe `assertCell` 의 표 값 커플링(특히
 * `measured == 1` 환경 불변식)은 이식하지 않는다. 이 하니스는 측정값을 **기록만** 한다(표
 * 대조는 하지 않는다 — androidTest 소스셋은 `ChromeFontScaleLineCounts` 를 참조할 수 없다).
 *
 * ## 폭 SSoT 와 소스셋 경계
 *
 * androidTest 는 Robolectric qualifiers 통제가 없어 미구속 fixture 는 액티비티 전폭으로
 * 측정된다. 이 하니스는 probe 와 동일한 `TOOLBAR_WIDTH_DP`(240.0,
 * `DesignPreviewChromeMockupGenerator.kt`) 를 [FIXTURE_WIDTH_DP] 로 손전사해 폭을 명시
 * 구속한다. androidTest ↔ test 소스셋 사이에는 공유 배선이 전무해(`sourceSets`/`srcDir`/
 * `testFixtures` 선언 0건) 이 값을 상수 참조로 파생할 수 없다 — 대신
 * `ChromeFontScaleHarnessSourceDriftGateTest`(test 소스셋)가 이 파일의 소스 텍스트를
 * 구조적 정규식으로 파싱해 [FIXTURE_WIDTH_DP]·[FS_TOKENS]/[FS_VALUES]·[ROW_IDS] 세 값을
 * `TOOLBAR_WIDTH_DP`(internal)·`DesignPreviewProfile.FONT_SCALES`·
 * `ChromeFontScaleLineCounts.table` 키 집합과 tolerance 0 으로 대조한다(R11 — 이탈은 즉시
 * RED). **교정 통과 목적의 fixture 폭·패딩 조정 금지** — 불일치는 표 patch 가 아니라 사용자
 * 보고 후 처분 대상이다.
 *
 * # positive control — 측정 채널 생존 + fs 반영 증거
 *
 * 표 243셀 잠정값이 전건 1 이므로, 채널이 죽은 채(폭 과대·wrap 미발생 호스팅) HARNESS 로
 * 승격되면 placeholder 와 동일 값인데 provenance 만 승격되는 false-green 이 성립한다. 각
 * fixture(RT-1·그룹 1~3, [POSITIVE_CONTROL_TEXT] 2자 + [POSITIVE_CONTROL_WIDTH_DP] 좁은 폭
 * 노드)는 fs 경계 민감형 강제 wrap 대조 노드를 함께 호스팅해, fs=0.8 에서 1줄·fs=2.0 에서
 * ≥2줄을 각 fixture 서브트리에서 직접 단언한다([assertPositiveControlBoundary]).
 *
 * # in-tree 주입 도달 단언
 *
 * 교정 witness 2축([verifyContinuousAxis])은 이 클래스의 [Context] 로 직접 구성한 [Density]
 * 객체만 검사하므로, 그 객체가 실제로 각 fixture 서브트리의 컴포지션에 도달했는지는 별도로
 * 증명해야 한다. [CaptureInTreeWitness] 가 각 fixture 트리 내부에서
 * `LocalDensity.current.fontScale` 과 대표 sp 1건([WITNESS_SAMPLE_SPS] 첫 값)의 sp→dp 값을
 * 읽어 주입 토큰과 대조한다 — 이 단언 없이는 "그룹 서브트리에 주입이 도달하지 않음 +
 * positive control 은 이미 참(다른 경로로 렌더된) + 전건 1" 조합이 truth 승격 전제를
 * 통과할 수 있다.
 *
 * # 교정 게이트(D88 수용 조건) — witness 2축
 *
 * - **축① lineCount** — RT-1 fixture 의 `tabs.insert`/`tabs.layout` 계측값을 이미 확정된
 *   실기기 목시 관측 곡선([KNOWN_INSERT_LAYOUT_CURVE], `ChromeFontScaleLineCounts.kt` 의
 *   `tabInsertLayoutRow()` 값과 동형 — 소스셋 경계로 참조 대신 손전사) 과 9 fs 토큰 전건
 *   대조한다(18셀). 이 축 단독의 정보량은 "전이가 108 과 115 사이" 라는 1비트뿐이다 — 선형
 *   생성자 오배선도 fs≥1.03 에서 텍스트가 더 커져 같은 전이를 낳을 수 있어 18/18 을
 *   통과시킬 수 있다("주입 완전 무효" 극단만 단독 검출).
 * - **축② 연속 수치(선형/비선형 판별)** — [verifyContinuousAxis] 가 대표 sp 4건
 *   ([WITNESS_SAMPLE_SPS]) × 9 fs 토큰 = 36건을, 값 SSoT 와 동일한 2분기 사상
 *   ([expectedSpToDp] — `isNonLinearFontScalingActive` 판정 위임, `DesignPreviewProfile.kt:
 *   83-96` 과 동형 산식)과 tolerance 0.01dp 로 대조한다. 선형 3토큰(0.8/0.9/1.0)은 축소·제외
 *   하지 않고, 그 구간이 실제로 `sp × fontScale` 분기를 통과함을 별도 단언한다(전 토큰 단일
 *   경로 처리의 무음 통과 방지).
 * - **채택 기준**: 축① 18/18 AND 축② 36/36 전건 일치. 어느 한 축이라도 불일치 시 채취
 *   중단 — [HarnessResults] 가 실패를 기록하고, [writeJsonResults] 가 완료성 검사에서 이를
 *   감지해 JSON 을 기록하지 않는다(fail-loud, 부분 산출 금지).
 *
 * ## 선행 실행의 구조 강제
 *
 * `@Before`([verifyCalibrationBeforeCollection])가 축②를 매 테스트 실행 전 전량
 * 재검증한다(순수 계산 — [Context] 만 필요, 컴포지션 불요이므로 `setContent` 1회 제약과
 * 무관하다). 축①은 RT-1 fixture 호스팅이 필요해(순수 계산 불가) `@Before` 에서 직접 재계측할
 * 수 없다 — 대신 `@FixMethodOrder(NAME_ASCENDING)` 로 RT-1 테스트(`aRt1_*`)가 그룹
 * 테스트(`bGroup1_*`/`cGroup2_*`/`dGroup3_*`)보다 먼저 실행되도록 강제하고, RT-1 테스트 자신이
 * 계측 직후 축①을 단언해 [HarnessResults] 에 결과를 기록하며, 이후 모든 테스트의 `@Before`
 * 는 그 기록이 실패였으면 즉시 차단한다. 두 기전의 결합이 "교정 불일치 → 채취 자체 실패" 를
 * 사람 규율이 아니라 코드로 강제한다.
 *
 * # 결과 채널 — JSON
 *
 * [writeJsonResults]([AfterClass]) 가 계측 완료 후 단일 JSON 을
 * `getExternalFilesDir(null)/chrome-font-scale-line-counts.json` 에 기록한다(`adb pull` 로
 * 채취, `app/src/test/resources/` 아래 커밋은 Stage 50 의 책임). 스키마:
 *
 * ```
 * {
 *   "fixtureWidthDp": 240.0,
 *   "fsTokens": [80, 90, ..., 200],
 *   "rowIds": ["tabs.home", ...],
 *   "positiveControl": { "rt1": {"80": 1, ...}, "group1": {...}, "group2": {...}, "group3": {...} },
 *   "witness": {
 *     "lineCountAxis": { "tabs.insert": [1,1,1,1,2,2,2,2,2], "tabs.layout": [...] },
 *     "continuousAxisSpValuesDp": { "11.0": [d0..d8], "14.0": [...], "16.0": [...], "22.0": [...] }
 *   },
 *   "body": { "tabs.home": [v0..v8], ... }
 * }
 * ```
 *
 * 완료성 검사(29행 × 9토큰 전건 + positive control 4곡선 × 9토큰 + 축② 9×4)를 통과하지 못하면
 * [writeJsonResults] 는 JSON 을 기록하지 않고 즉시 실패한다.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ChromeFontScaleLineCountHarnessTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun verifyCalibrationBeforeCollection() {
        verifyContinuousAxis()
        if (HarnessResults.axis1Attempted) {
            assertWithMessage(
                "witness 축① 이 이전 RT-1 계측에서 불일치로 확정됐다 — 데이터 채취를 중단한다" +
                    "(D88 수용 조건 미충족, R2 처분 대상)"
            ).that(HarnessResults.axis1Failed).isFalse()
        }
    }

    // ===== RT-1 — ToolbarPanel 실 컴포저블(4행: tabs.home/draw/insert/layout) =====

    private fun rt1(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val injectedConfiguration = buildInjectedConfiguration(context, fsValue)
        assertInjectedConfigurationMatchesFsToken(injectedConfiguration, fsToken)
        val density = Density(context.createConfigurationContext(injectedConfiguration))
        val witness = InTreeWitness()

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                DocunoteTheme {
                    Column {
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
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                        PositiveControlNode(RT1_POSITIVE_CONTROL_TAG)
                        CaptureInTreeWitness(witness)
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        assertInTreeWitnessMatchesInjection(witness, fsToken, fsValue)

        val home = lineCountOfText("HOME")
        val draw = lineCountOfText("DRAW")
        val insert = lineCountOfText("INSERT")
        val layout = lineCountOfText("LAYOUT")

        val expected = KNOWN_INSERT_LAYOUT_CURVE.getValue(fsToken)
        val axisOk = insert == expected && layout == expected
        HarnessResults.recordAxis1Result(fsToken, axisOk)
        assertWithMessage(
            "witness 축① tabs.insert lineCount(fs=$fsToken) 실측($insert) 이 확정 곡선($expected) 과 다르다"
        ).that(insert).isEqualTo(expected)
        assertWithMessage(
            "witness 축① tabs.layout lineCount(fs=$fsToken) 실측($layout) 이 확정 곡선($expected) 과 다르다"
        ).that(layout).isEqualTo(expected)

        HarnessResults.recordLineCount("tabs.home", fsToken, home)
        HarnessResults.recordLineCount("tabs.draw", fsToken, draw)
        HarnessResults.recordLineCount("tabs.insert", fsToken, insert)
        HarnessResults.recordLineCount("tabs.layout", fsToken, layout)

        val pc = lineCountOfTag(RT1_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_RT1, fsToken, pc)
        assertPositiveControlBoundary(GROUP_RT1, fsToken, pc)
    }

    @Test
    fun aRt1_fs080() = rt1(80, 0.8)

    @Test
    fun aRt1_fs090() = rt1(90, 0.9)

    @Test
    fun aRt1_fs100() = rt1(100, 1.0)

    @Test
    fun aRt1_fs108() = rt1(108, 1.08)

    @Test
    fun aRt1_fs115() = rt1(115, 1.15)

    @Test
    fun aRt1_fs130() = rt1(130, 1.3)

    @Test
    fun aRt1_fs150() = rt1(150, 1.5)

    @Test
    fun aRt1_fs170() = rt1(170, 1.7)

    @Test
    fun aRt1_fs200() = rt1(200, 2.0)

    // ===== 그룹 1 — DrawTab + LayoutTab + InsertTab(기본 상태), 18행 =====

    private fun group1(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val injectedConfiguration = buildInjectedConfiguration(context, fsValue)
        assertInjectedConfigurationMatchesFsToken(injectedConfiguration, fsToken)
        val density = Density(context.createConfigurationContext(injectedConfiguration))
        val witness = InTreeWitness()

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                DocunoteTheme {
                    Column {
                        DrawTab(
                            currentInputMode = InputMode.HandwritingInput,
                            currentPenConfig = PenConfig.default(),
                            fingerAsPenEnabled = true,
                            onInputModeChanged = {},
                            onPenConfigChanged = {},
                            onFingerAsPenEnabledChanged = {},
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                        LayoutTab(
                            currentPageSettings = PageSettings(),
                            onPageSettingsChanged = {},
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                        InsertTab(
                            currentInputMode = InputMode.TextInput,
                            selectedShapeType = ShapeType.RECTANGLE,
                            currentShapeStyle = ShapeStyle.DEFAULT,
                            onShapeTypeChanged = {},
                            onShapeStyleChanged = {},
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                        PositiveControlNode(GROUP1_POSITIVE_CONTROL_TAG)
                        CaptureInTreeWitness(witness)
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        assertInTreeWitnessMatchesInjection(witness, fsToken, fsValue)

        HarnessResults.recordLineCount("draw.switch0.title", fsToken, lineCountOfText("손글씨 입력 모드"))
        HarnessResults.recordLineCount("draw.switch0.subtitle", fsToken, lineCountOfText("활성화 시 화면 터치로 손글씨 입력"))
        HarnessResults.recordLineCount("draw.switch4.title", fsToken, lineCountOfText("스타일러스 펜만 사용"))
        HarnessResults.recordLineCount("draw.switch4.subtitle", fsToken, lineCountOfText("터치 입력 무시 (향후 구현 예정)"))
        HarnessResults.recordLineCount("draw.pentype.pen", fsToken, lineCountOfText("펜"))
        HarnessResults.recordLineCount("draw.pentype.pressurePen", fsToken, lineCountOfText("압력 펜"))
        HarnessResults.recordLineCount("draw.pentype.highlighter", fsToken, lineCountOfText("형광펜"))
        HarnessResults.recordLineCount("draw.pentype.eraser", fsToken, lineCountOfText("지우개"))
        HarnessResults.recordLineCount("layout.orientation.portrait", fsToken, lineCountOfText("세로"))
        HarnessResults.recordLineCount("layout.orientation.landscape", fsToken, lineCountOfText("가로"))
        HarnessResults.recordLineCount("insert.pageBreakButton", fsToken, lineCountOfText("페이지 나누기"))
        HarnessResults.recordLineCount("insert.imageInsertButton", fsToken, lineCountOfText("갤러리에서 선택"))
        HarnessResults.recordLineCount("insert.shapeLineDash.solid", fsToken, lineCountOfText("실선"))
        HarnessResults.recordLineCount("insert.shapeLineDash.dash", fsToken, lineCountOfText("파선"))
        HarnessResults.recordLineCount("insert.shapeLineDash.dot", fsToken, lineCountOfText("점선"))
        HarnessResults.recordLineCount("insert.shapeLineDash.dashDot", fsToken, lineCountOfText("혼합"))
        HarnessResults.recordLineCount("insert.shapeFillType.none", fsToken, lineCountOfText("없음"))
        HarnessResults.recordLineCount("insert.shapeFillType.solid", fsToken, lineCountOfText("단색"))

        val pc = lineCountOfTag(GROUP1_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_1, fsToken, pc)
        assertPositiveControlBoundary(GROUP_1, fsToken, pc)
    }

    @Test
    fun bGroup1_fs080() = group1(80, 0.8)

    @Test
    fun bGroup1_fs090() = group1(90, 0.9)

    @Test
    fun bGroup1_fs100() = group1(100, 1.0)

    @Test
    fun bGroup1_fs108() = group1(108, 1.08)

    @Test
    fun bGroup1_fs115() = group1(115, 1.15)

    @Test
    fun bGroup1_fs130() = group1(130, 1.3)

    @Test
    fun bGroup1_fs150() = group1(150, 1.5)

    @Test
    fun bGroup1_fs170() = group1(170, 1.7)

    @Test
    fun bGroup1_fs200() = group1(200, 2.0)

    // ===== 그룹 2 — InsertTab(Image 선택 · 테두리 없음), 3행 =====

    private fun group2(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val injectedConfiguration = buildInjectedConfiguration(context, fsValue)
        assertInjectedConfigurationMatchesFsToken(injectedConfiguration, fsToken)
        val density = Density(context.createConfigurationContext(injectedConfiguration))
        val witness = InTreeWitness()

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                DocunoteTheme {
                    Column {
                        InsertTab(
                            currentInputMode = InputMode.TextInput,
                            selectedShapeType = ShapeType.RECTANGLE,
                            currentShapeStyle = ShapeStyle.DEFAULT,
                            onShapeTypeChanged = {},
                            onShapeStyleChanged = {},
                            selectedImageStyle = ImageStyle(border = null),
                            onImageStyleChanged = {},
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                        PositiveControlNode(GROUP2_POSITIVE_CONTROL_TAG)
                        CaptureInTreeWitness(witness)
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        assertInTreeWitnessMatchesInjection(witness, fsToken, fsValue)

        HarnessResults.recordLineCount("insert.imageBorderToggle.none", fsToken, lineCountOfText("없음"))
        HarnessResults.recordLineCount("insert.imageBorderToggle.exists", fsToken, lineCountOfText("있음"))
        HarnessResults.recordLineCount("insert.cropToggleButton", fsToken, lineCountOfText("자르기"))

        val pc = lineCountOfTag(GROUP2_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_2, fsToken, pc)
        assertPositiveControlBoundary(GROUP_2, fsToken, pc)
    }

    @Test
    fun cGroup2_fs080() = group2(80, 0.8)

    @Test
    fun cGroup2_fs090() = group2(90, 0.9)

    @Test
    fun cGroup2_fs100() = group2(100, 1.0)

    @Test
    fun cGroup2_fs108() = group2(108, 1.08)

    @Test
    fun cGroup2_fs115() = group2(115, 1.15)

    @Test
    fun cGroup2_fs130() = group2(130, 1.3)

    @Test
    fun cGroup2_fs150() = group2(150, 1.5)

    @Test
    fun cGroup2_fs170() = group2(170, 1.7)

    @Test
    fun cGroup2_fs200() = group2(200, 2.0)

    // ===== 그룹 3 — InsertTab(Image 선택 · 테두리 있음), 4행 =====

    private fun group3(fsToken: Int, fsValue: Double) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val injectedConfiguration = buildInjectedConfiguration(context, fsValue)
        assertInjectedConfigurationMatchesFsToken(injectedConfiguration, fsToken)
        val density = Density(context.createConfigurationContext(injectedConfiguration))
        val witness = InTreeWitness()

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                DocunoteTheme {
                    Column {
                        InsertTab(
                            currentInputMode = InputMode.TextInput,
                            selectedShapeType = ShapeType.RECTANGLE,
                            currentShapeStyle = ShapeStyle.DEFAULT,
                            onShapeTypeChanged = {},
                            onShapeStyleChanged = {},
                            selectedImageStyle = ImageStyle(border = LineStyle()),
                            onImageStyleChanged = {},
                            modifier = Modifier.width(FIXTURE_WIDTH_DP.dp)
                        )
                        PositiveControlNode(GROUP3_POSITIVE_CONTROL_TAG)
                        CaptureInTreeWitness(witness)
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        assertInTreeWitnessMatchesInjection(witness, fsToken, fsValue)

        HarnessResults.recordLineCount("insert.imageBorderDash.solid", fsToken, lineCountOfText("실선"))
        HarnessResults.recordLineCount("insert.imageBorderDash.dash", fsToken, lineCountOfText("파선"))
        HarnessResults.recordLineCount("insert.imageBorderDash.dot", fsToken, lineCountOfText("점선"))
        HarnessResults.recordLineCount("insert.imageBorderDash.dashDot", fsToken, lineCountOfText("혼합"))

        val pc = lineCountOfTag(GROUP3_POSITIVE_CONTROL_TAG)
        HarnessResults.recordPositiveControl(GROUP_3, fsToken, pc)
        assertPositiveControlBoundary(GROUP_3, fsToken, pc)
    }

    @Test
    fun dGroup3_fs080() = group3(80, 0.8)

    @Test
    fun dGroup3_fs090() = group3(90, 0.9)

    @Test
    fun dGroup3_fs100() = group3(100, 1.0)

    @Test
    fun dGroup3_fs108() = group3(108, 1.08)

    @Test
    fun dGroup3_fs115() = group3(115, 1.15)

    @Test
    fun dGroup3_fs130() = group3(130, 1.3)

    @Test
    fun dGroup3_fs150() = group3(150, 1.5)

    @Test
    fun dGroup3_fs170() = group3(170, 1.7)

    @Test
    fun dGroup3_fs200() = group3(200, 2.0)

    // ===== 조회 헬퍼 — probe 이식 =====

    private fun lineCountOfText(text: String): Int {
        val node = composeTestRule.onNodeWithText(text).fetchSemanticsNode()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("\"$text\" 텍스트 노드에 GetTextLayoutResult 액션이 없다")
        val results = mutableListOf<TextLayoutResult>()
        action.action?.invoke(results)
        return results.first().lineCount
    }

    private fun lineCountOfTag(tag: String): Int {
        val node = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?: error("태그 \"$tag\" 노드에 GetTextLayoutResult 액션이 없다")
        val results = mutableListOf<TextLayoutResult>()
        action.action?.invoke(results)
        return results.first().lineCount
    }

    private fun assertPositiveControlBoundary(group: String, fsToken: Int, measuredLineCount: Int) {
        if (fsToken == FS_TOKENS.first()) {
            assertWithMessage(
                "positive control($group) fs=${FS_VALUES.first()} 에서 1줄이 아니다(${measuredLineCount}) " +
                    "— 측정 채널 생존 전제 위반(§2.7.1)"
            ).that(measuredLineCount).isEqualTo(1)
        }
        if (fsToken == FS_TOKENS.last()) {
            assertWithMessage(
                "positive control($group) fs=${FS_VALUES.last()} 에서 2줄 이상이 아니다(${measuredLineCount}) " +
                    "— fs 반영 증거 전제 위반(§2.7.1)"
            ).that(measuredLineCount).isAtLeast(2)
        }
    }

    // ===== 교정 witness 축② — 연속 수치(선형/비선형 판별), 순수 계산 =====

    /**
     * 대표 sp 4건 × fs 9토큰 = 36건을, 값 SSoT 와 동일한 2분기 사상([expectedSpToDp])과
     * tolerance 0.01dp 로 대조한다. `setContent` 를 호출하지 않는 순수 계산이라
     * `@Before` 에서 매 테스트 실행 전 전량 재검증할 수 있다.
     */
    private fun verifyContinuousAxis() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((fsToken, fsValue) in FS_TOKENS.zip(FS_VALUES)) {
            val fontScale = fsValue.toFloat()
            val injectedConfiguration = buildInjectedConfiguration(context, fsValue)
            val density = Density(context.createConfigurationContext(injectedConfiguration))
            val nonLinear = FontScaleConverterFactory.isNonLinearFontScalingActive(fontScale)

            for (sampleSp in WITNESS_SAMPLE_SPS) {
                val measuredDp = with(density) { TextUnit(sampleSp.toFloat(), TextUnitType.Sp).toDp().value }
                val expectedDp = expectedSpToDp(sampleSp, fontScale)
                HarnessResults.recordContinuousAxis(fsToken, sampleSp, measuredDp)

                assertWithMessage(
                    "witness 축② sp=$sampleSp fs=$fsToken(${fsValue}) 측정 dp($measuredDp) 가 SSoT 사상 " +
                        "기대값($expectedDp) 과 tolerance 0.01dp 를 벗어난다 — 주입 Density 가 선형 " +
                        "(Density(density, fontScale) 오배선) 이거나 비선형 사상이 SSoT 와 어긋난다"
                ).that(measuredDp.toDouble()).isWithin(0.01).of(expectedDp)

                if (!nonLinear) {
                    val linearDp = sampleSp * fontScale
                    assertWithMessage(
                        "선형 구간(fs=$fsToken) 측정값(${measuredDp}) 이 sp×fontScale 분기($linearDp) 를 " +
                            "실제로 거치지 않았다 — 전 토큰 단일 경로 처리 의심"
                    ).that(measuredDp.toDouble()).isWithin(0.01).of(linearDp)
                }
            }
        }
        HarnessResults.axis2Verified = true
    }

    /**
     * 값 SSoT 와 동일한 2분기 사상 — `DesignPreviewProfile.kt:83-96` 과 동형 산식(소스셋
     * 경계로 직접 호출 불가, `isNonLinearFontScalingActive` 판정 위임 원칙만 승계).
     */
    private fun expectedSpToDp(sp: Double, fontScale: Float): Double =
        if (FontScaleConverterFactory.isNonLinearFontScalingActive(fontScale)) {
            val converter = FontScaleConverterFactory.forScale(fontScale)
                ?: error(
                    "FontScaleConverterFactory.forScale($fontScale) 가 null 을 반환했다 — " +
                        "isNonLinearFontScalingActive 판정과 forScale 결과가 불일치한다"
                )
            converter.convertSpToDp(sp.toFloat()).toDouble()
        } else {
            sp * fontScale
        }

    companion object {

        /**
         * Toolbar 패널 폭(dp) SSoT — `DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP` 와
         * 동일 리터럴을 손전사한다(소스셋 경계, R11). `ChromeFontScaleHarnessSourceDriftGateTest`
         * 가 이 값을 test 소스셋 상수와 대조한다.
         */
        private const val FIXTURE_WIDTH_DP: Double = 240.0

        /** fs 토큰(×100 정수) — `DesignPreviewProfile.FONT_SCALES` 파생값과 동형(손전사). */
        private val FS_TOKENS = listOf(80, 90, 100, 108, 115, 130, 150, 170, 200)

        /** fs 실값 — `DesignPreviewProfile.FONT_SCALES` 와 동형(손전사). */
        private val FS_VALUES = listOf(0.8, 0.9, 1.0, 1.08, 1.15, 1.3, 1.5, 1.7, 2.0)

        /** witness 축② 대표 sp 표본 — chrome typescale 실사용 범위 대표(`PX1` 게이트 표본과 동형). */
        private val WITNESS_SAMPLE_SPS = listOf(11.0, 14.0, 16.0, 22.0)

        /**
         * 계급 A 29행 인스턴스 주소(rowId) — `ChromeFontScaleLineCounts.table` 키 집합과
         * 동형(손전사, R11). `ChromeFontScaleHarnessSourceDriftGateTest` 가 집합 단위로 대조한다.
         */
        private val ROW_IDS = listOf(
            "tabs.home", "tabs.draw", "tabs.insert", "tabs.layout",
            "draw.switch0.title", "draw.switch0.subtitle", "draw.switch4.title", "draw.switch4.subtitle",
            "draw.pentype.pen", "draw.pentype.pressurePen", "draw.pentype.highlighter", "draw.pentype.eraser",
            "layout.orientation.portrait", "layout.orientation.landscape",
            "insert.shapeLineDash.solid", "insert.shapeLineDash.dash", "insert.shapeLineDash.dot", "insert.shapeLineDash.dashDot",
            "insert.shapeFillType.none", "insert.shapeFillType.solid",
            "insert.imageBorderToggle.none", "insert.imageBorderToggle.exists",
            "insert.imageBorderDash.solid", "insert.imageBorderDash.dash", "insert.imageBorderDash.dot", "insert.imageBorderDash.dashDot",
            "insert.pageBreakButton", "insert.imageInsertButton", "insert.cropToggleButton"
        )

        /**
         * `tabs.insert`/`tabs.layout` 확정 실기기 목시 관측 곡선 —
         * `ChromeFontScaleLineCounts.kt` 의 `tabInsertLayoutRow()`(fs<1.15: 1, fs>=1.15: 2)
         * 와 동형(손전사, 소스셋 경계). witness 축①의 대조 기준이다.
         */
        private val KNOWN_INSERT_LAYOUT_CURVE = mapOf(
            80 to 1, 90 to 1, 100 to 1, 108 to 1, 115 to 2, 130 to 2, 150 to 2, 170 to 2, 200 to 2
        )

        private const val GROUP_RT1 = "rt1"
        private const val GROUP_1 = "group1"
        private const val GROUP_2 = "group2"
        private const val GROUP_3 = "group3"

        private const val RT1_POSITIVE_CONTROL_TAG = "positiveControlRt1"
        private const val GROUP1_POSITIVE_CONTROL_TAG = "positiveControlGroup1"
        private const val GROUP2_POSITIVE_CONTROL_TAG = "positiveControlGroup2"
        private const val GROUP3_POSITIVE_CONTROL_TAG = "positiveControlGroup3"

        /**
         * 계측 완료 후 단일 JSON 을 `getExternalFilesDir(null)` 에 기록한다(`adb pull` 대상).
         * 완료성 검사(29행 × 9토큰 + positive control 4곡선 × 9토큰 + 축② 9×4)를 통과하지
         * 못하거나 witness 축①이 실패로 기록됐으면 JSON 을 기록하지 않고 즉시 실패한다
         * (fail-loud — 부분/오염 산출물을 남기지 않는다).
         */
        @JvmStatic
        @AfterClass
        fun writeJsonResults() {
            val rowsComplete = ROW_IDS.all { rowId ->
                val row = HarnessResults.lineCounts[rowId]
                row != null && FS_TOKENS.all { it in row }
            }
            val controlsComplete = listOf(GROUP_RT1, GROUP_1, GROUP_2, GROUP_3).all { group ->
                val curve = HarnessResults.positiveControlCurve[group]
                curve != null && FS_TOKENS.all { it in curve }
            }
            val axis2Complete = HarnessResults.continuousAxis.size == FS_TOKENS.size &&
                HarnessResults.continuousAxis.values.all { it.size == WITNESS_SAMPLE_SPS.size }

            check(rowsComplete && controlsComplete && axis2Complete && !HarnessResults.axis1Failed) {
                "하니스 계측이 불완전하거나 교정 축이 실패했다 — JSON 을 기록하지 않는다. " +
                    "rowsComplete=$rowsComplete controlsComplete=$controlsComplete " +
                    "axis2Complete=$axis2Complete axis1Failed=${HarnessResults.axis1Failed} " +
                    "axis2Verified=${HarnessResults.axis2Verified}"
            }

            val json = buildResultJson()
            val outFile = File(
                InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
                "chrome-font-scale-line-counts.json"
            )
            outFile.writeText(json)
        }

        private fun buildResultJson(): String {
            val sb = StringBuilder()
            sb.append("{\n")
            sb.append("  \"fixtureWidthDp\": $FIXTURE_WIDTH_DP,\n")
            sb.append("  \"fsTokens\": [${FS_TOKENS.joinToString(", ")}],\n")
            sb.append("  \"rowIds\": [${ROW_IDS.joinToString(", ") { "\"$it\"" }}],\n")

            sb.append("  \"positiveControl\": {\n")
            val groups = listOf(GROUP_RT1, GROUP_1, GROUP_2, GROUP_3)
            groups.forEachIndexed { index, group ->
                val curve = HarnessResults.positiveControlCurve.getValue(group)
                sb.append("    \"$group\": {${FS_TOKENS.joinToString(", ") { "\"$it\": ${curve.getValue(it)}" }}}")
                sb.append(if (index != groups.lastIndex) ",\n" else "\n")
            }
            sb.append("  },\n")

            sb.append("  \"witness\": {\n")
            sb.append("    \"lineCountAxis\": {\n")
            sb.append("      \"tabs.insert\": [${FS_TOKENS.joinToString(", ") { HarnessResults.lineCounts.getValue("tabs.insert").getValue(it).toString() }}],\n")
            sb.append("      \"tabs.layout\": [${FS_TOKENS.joinToString(", ") { HarnessResults.lineCounts.getValue("tabs.layout").getValue(it).toString() }}]\n")
            sb.append("    },\n")
            sb.append("    \"continuousAxisSpValuesDp\": {\n")
            WITNESS_SAMPLE_SPS.forEachIndexed { index, sp ->
                val values = FS_TOKENS.joinToString(", ") { fsToken ->
                    HarnessResults.continuousAxis.getValue(fsToken).getValue(sp).toString()
                }
                sb.append("      \"$sp\": [$values]")
                sb.append(if (index != WITNESS_SAMPLE_SPS.lastIndex) ",\n" else "\n")
            }
            sb.append("    }\n")
            sb.append("  },\n")

            sb.append("  \"body\": {\n")
            ROW_IDS.forEachIndexed { index, rowId ->
                val row = HarnessResults.lineCounts.getValue(rowId)
                sb.append("    \"$rowId\": [${FS_TOKENS.joinToString(", ") { row.getValue(it).toString() }}]")
                sb.append(if (index != ROW_IDS.lastIndex) ",\n" else "\n")
            }
            sb.append("  }\n")
            sb.append("}\n")
            return sb.toString()
        }
    }
}

/** fontScale 을 [fontScale] 로 오버라이드한 [Configuration] 사본을 구성한다. */
private fun buildInjectedConfiguration(context: Context, fontScale: Double): Configuration =
    Configuration(context.resources.configuration).apply { this.fontScale = fontScale.toFloat() }

/** positive control 텍스트 — 2자, 저 fs 에서 1줄·고 fs 에서 wrap 되도록 [POSITIVE_CONTROL_WIDTH_DP] 와 함께 교정. */
private const val POSITIVE_CONTROL_TEXT = "가나"

/**
 * positive control 노드 폭(dp) — 기본 typography(`bodyLarge` 16sp) 기준, fs=0.8 에서 2자가
 * 여유 있게 1줄에 들어가고(추정 25.6dp < 40dp) fs=2.0 에서는 명확히 넘쳐(추정 64dp > 40dp)
 * wrap 되도록 폭을 좁혔다 — 실기기 정밀 튜닝이 아니라 두 경계에서 방향이 명확히 갈리도록
 * 여유를 둔 설계값이다.
 */
private const val POSITIVE_CONTROL_WIDTH_DP = 40.0

/** in-tree 주입 도달 단언용 캡처 상태 — 컴포지션 밖에서 읽기 위한 단순 가변 홀더. */
private class InTreeWitness {
    @Volatile var fontScale: Float = Float.NaN
    @Volatile var sampleSpToDp: Float = Float.NaN
}

/** [witness] 트리 내부에서 실 `LocalDensity.current` 값을 캡처한다(in-tree 주입 도달 단언). */
@Composable
private fun CaptureInTreeWitness(witness: InTreeWitness) {
    val density = LocalDensity.current
    SideEffect {
        witness.fontScale = density.fontScale
        witness.sampleSpToDp = with(density) { 11.0.sp.toDp().value }
    }
}

/** positive control 노드 — fs 경계 민감형 강제 wrap 대조. */
@Composable
private fun PositiveControlNode(tag: String) {
    Text(
        text = POSITIVE_CONTROL_TEXT,
        modifier = Modifier
            .width(POSITIVE_CONTROL_WIDTH_DP.dp)
            .testTag(tag)
    )
}

/**
 * [witness] 가 실제로 [fsToken]/[fsValue] 주입을 관측했는지 대조한다 — 컴포지션 내부 도달
 * 증거(§2.7.1 in-tree 주입 도달 단언). fontScale 은 정확 일치, 대표 sp(11.0)→dp 는 값 SSoT
 * 동일 사상 대비 tolerance 0.01dp.
 */
private fun assertInTreeWitnessMatchesInjection(witness: InTreeWitness, fsToken: Int, fsValue: Double) {
    assertWithMessage(
        "in-tree LocalDensity.current.fontScale(${witness.fontScale}) 이 주입 토큰(fs=$fsToken, " +
            "$fsValue) 에 도달하지 않았다 — CompositionLocalProvider 주입이 이 서브트리에 반영되지 않았다"
    ).that(witness.fontScale.toDouble()).isWithin(0.0001).of(fsValue)

    val fontScale = fsValue.toFloat()
    val expectedDp = if (FontScaleConverterFactory.isNonLinearFontScalingActive(fontScale)) {
        val converter = FontScaleConverterFactory.forScale(fontScale)
            ?: error("FontScaleConverterFactory.forScale($fontScale) 가 null 을 반환했다")
        converter.convertSpToDp(11.0f).toDouble()
    } else {
        11.0 * fontScale
    }
    assertWithMessage(
        "in-tree 대표 sp(11.0)→dp 측정(${witness.sampleSpToDp}) 이 SSoT 사상 기대값($expectedDp) 과 " +
            "tolerance 0.01dp 를 벗어난다 — 이 서브트리에 도달한 Density 가 주입 객체와 다르다"
    ).that(witness.sampleSpToDp.toDouble()).isWithin(0.01).of(expectedDp)
}

/**
 * 하니스 전체 실행(단일 `am instrument` 프로세스)에 걸쳐 계측 결과를 누적하는 공유 상태.
 * JUnit4 는 테스트 메서드마다 새 클래스 인스턴스를 만들지만 이 파일-스코프 `object` 는
 * 클래스로더당 단일 인스턴스라 인스턴스 경계를 넘어 누적된다. 계측은 단일 스레드 순차
 * 실행을 전제한다(표준 `am instrument` 실행 모델 — 병렬 실행 설정 없음).
 */
private object HarnessResults {
    val lineCounts: MutableMap<String, MutableMap<Int, Int>> = mutableMapOf()
    val positiveControlCurve: MutableMap<String, MutableMap<Int, Int>> = mutableMapOf()
    val continuousAxis: MutableMap<Int, MutableMap<Double, Float>> = mutableMapOf()

    @Volatile var axis1Attempted: Boolean = false
    @Volatile var axis1Failed: Boolean = false
    @Volatile var axis2Verified: Boolean = false

    fun recordLineCount(rowId: String, fsToken: Int, count: Int) {
        lineCounts.getOrPut(rowId) { mutableMapOf() }[fsToken] = count
    }

    fun recordPositiveControl(group: String, fsToken: Int, count: Int) {
        positiveControlCurve.getOrPut(group) { mutableMapOf() }[fsToken] = count
    }

    fun recordContinuousAxis(fsToken: Int, sp: Double, measuredDp: Float) {
        continuousAxis.getOrPut(fsToken) { mutableMapOf() }[sp] = measuredDp
    }

    fun recordAxis1Result(fsToken: Int, ok: Boolean) {
        axis1Attempted = true
        if (!ok) axis1Failed = true
    }
}
