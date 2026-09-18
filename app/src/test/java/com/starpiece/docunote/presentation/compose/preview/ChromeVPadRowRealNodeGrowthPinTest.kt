package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.DrawTab
import com.starpiece.docunote.presentation.compose.toolbar.InsertTab
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * EN-7 보완 — vPad>0 행 중 [ChromeFontScaleClassBHeightRegressionPinTest](dropdown)·
 * [ToolbarPanelFontScaleProbeTest](F12, 탭 밴드) 가 커버하지 않는 나머지 3종(switchRow
 * Section 0/outlinedButton/segmented)의 실 노드 h(fs) 곡선 9단계 회귀 pin — 동일 harness
 * (`RobolectricTestRunner` + `@Config(fontScale)` + `getBoundsInRoot`).
 *
 * # 노드 식별 방법
 *
 * - **switchRow Section 0** — [CD7][ChromeControlDimensionParityTest] 선례와 동형: `Role.Switch`
 *   매치 노드가 이 환경에서 2건(Section 0/Section 4) 나오는데, Section 0 은 부모 `Row` 자신이
 *   `.toggleable(role = Role.Switch)` 로 semantics 를 보유해(내부 `Switch(onCheckedChange =
 *   null)` 는 semantics 를 emit 하지 않는다) `Row` 전체(폭 208dp)가 bounds 로 잡히고, Section 4
 *   는 `Switch(onCheckedChange = {...})` 자신이 `Role.Switch` 를 보유해 시각 컨트롤의 작은
 *   bounds(52×32dp 고정, CD7 pin)만 잡힌다 — **폭이 더 넓은 쪽**이 Section 0 Row 전체다.
 * - **outlinedButton** — `onNodeWithText("새 페이지 삽입")` 는 병합 트리에서 그 텍스트를 포함하는
 *   가장 가까운 병합 루트(= `OutlinedButton` 자신, `Role.Button` 병합)에 해석된다([measureTextNodeHeightDp]
 *   자신이 `onNodeWithText` 기본값(병합 트리) 질의라는 점이 그 근거다 — 대상인
 *   `InsertTab.kt` 의 `새 페이지 삽입` 버튼은 `Icon`+`Spacer`+`Text` 를 감싼 `OutlinedButton`
 *   (`Role.Button` 병합 루트)이라 텍스트 질의가 버튼 전체 bounds 로 해석되며, 이 파일 자신의
 *   9단계 실측(52.0→51.0→54.0dp, 아래 실측 결과 절 참고)이 그 해석이 유효함을 뒷받침한다).
 *   대상은 INSERT 페이지 관리 섹션의 잔존 버튼으로, 동일 스타일·`fillMaxWidth` 라 이전 대상과
 *   대표성이 동형이다.
 * - **segmented(펜 타입)** — 4항목 각각 독립 selectable 노드라 병합되지 않는다. D4=A 로 라벨
 *   `Text` 가 소멸해 `onNodeWithText` 식별이 성립하지 않으므로, 아이콘에 이미 실린
 *   `contentDescription`("일반 펜"/"압력 펜"/"형광펜"/"지우개" — `DrawTab.kt` `PenTypeSegmentedIcon`)
 *   으로 개별 매치한다(`onNodeWithText` 와 동일하게 병합 트리에서 그 노드를 포함하는 selectable
 *   병합 루트에 해석된다 — 식별 앵커만 텍스트에서 CD 로 바뀌었을 뿐 병합 방향은 동형이다).
 *   항목 4개 전부의 bounds.height 중 최댓값이 [TextSlotCombine.MAX] 결합과 동형인 행 높이다.
 *
 * # 실측 결과 — switchRow Section 0·segmented(펜 타입) 는 이 harness 에서 완전히 평평하다
 *
 * outlinedButton 은 미세하게 성장한다(52.0→51.0→54.0, dropdown 과 동형의 비단조 Robolectric
 * 편차). switchRow Section 0 Row 는 9단계 전 구간에서 **정확히 동일한 86.0dp** 를 보고한다 —
 * 텍스트 미성장이 아니라(Column 내부 bodyMedium/bodySmall 텍스트 자체는 성장한다, dropdown 과
 * 동형), `Switch` 컴포넌트 자신의 보고 높이가 이 Row 컨텍스트에서(CD7 의 Section 4 단독
 * 호스팅과 달리) 텍스트 결합 높이(vPad 포함 최대 ~60dp 대)를 훨씬 상회하는 고정값으로 Row
 * 전체 높이를 지배하기 때문이다. segmented(펜 타입)는 D4=A 아이콘화 이후 9단계 전 구간에서
 * **정확히 동일한 40.0dp** 를 보고한다 — 라벨 텍스트가 소멸해 결합 높이가 항상 40dp 클램프
 * 하한 아래에 머물기 때문이다(`DesignPreviewGeometryEngineRealNodeFloorGateTest` 의
 * pentype 클램프 지배 재분류와 실측으로 정합). 두 행 모두 EN-7 의 검출 표면을
 * 좁히지 않는다 — 하한 부등식은 애초에 "실노드 성장분이 양(+)인 지점"만 유효 검출 지점으로
 * 삼으므로 이 행들은 유효 지점 0개로 자연히 제외된다(제외 사유는 실 성장 부재이지 hosting
 * 실패가 아니다 — 이 pin 자체가 그 실측 근거다).
 *
 * # 테스트 환경
 *
 * [DrawTab]+[InsertTab] 을 한 `Column` 에 동시 호스팅(라벨 텍스트 상호 배타 —
 * [ChromeFontScaleLineCountProbeTest] 그룹 1 선례와 동일 구성) + `Modifier.width(240.dp)`
 * (프로덕션 폭 fixture, `ChromeControlDimensionParityTest.kt:109-114` 확대 창 선례).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class ChromeVPadRowRealNodeGrowthPinTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun hostGroup() {
        composeTestRule.setContent {
            DocunoteTheme {
                Column {
                    DrawTab(
                        currentInputMode = InputMode.ShapeDrawing,
                        currentPenConfig = PenConfig.default(),
                        fingerAsPenEnabled = true,
                        onPenConfigChanged = {},
                        onFingerAsPenEnabledChanged = {},
                        onFocusClaimChanged = {},
                        modifier = Modifier.width(240.dp)
                    )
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
        }
        composeTestRule.waitForIdle()
    }

    private val switchRoleMatcher = SemanticsMatcher("Role is Switch") {
        it.config.getOrNull(SemanticsProperties.Role) == Role.Switch
    }

    /**
     * switchRow Section 0 Row 전체 bounds — `Role.Switch` 매치 2건 중 더 넓은 쪽.
     * `SemanticsNode.boundsInRoot` 는 px 공간 [androidx.compose.ui.geometry.Rect] 라 밀도로
     * 나눠 dp 로 정규화한다 — 텍스트 노드 측정([measureTextNodeHeightDp])의 `DpRect` 경로와
     * 단위를 통일해, 밀도 qualifier 가 붙는 확장 시 pin 이 무음 오염되지 않게 한다(현
     * qualifier 는 밀도 미지정 = 배율 1.0 이라 값 자체는 종전과 같다).
     */
    private fun measureSwitchSection0RowHeightDp(): Float {
        val matches = composeTestRule.onAllNodes(switchRoleMatcher).fetchSemanticsNodes()
        assertWithMessage("Role.Switch 노드 수(Section 0 Row 1 + Section 4 Switch 1 = 2)가 예상과 다르다")
            .that(matches).hasSize(2)
        val heightPx = matches.map { it.boundsInRoot }.maxByOrNull { it.width }!!.height
        return heightPx / composeTestRule.density.density
    }

    private fun measureTextNodeHeightDp(text: String): Float =
        composeTestRule.onNodeWithText(text).getBoundsInRoot().height.value

    private fun measureContentDescriptionNodeHeightDp(contentDescription: String): Float =
        composeTestRule.onNodeWithContentDescription(contentDescription).getBoundsInRoot().height.value

    private fun measureMaxContentDescriptionNodeHeightDp(contentDescriptions: List<String>): Float =
        contentDescriptions.maxOf { measureContentDescriptionNodeHeightDp(it) }

    private fun probe(
        fsToken: Int,
        expectedSwitchSection0Dp: Float,
        expectedOutlinedButtonDp: Float,
        expectedSegmentedDp: Float
    ) {
        assertFsTokenMatchesActiveFontScale(fsToken)
        hostGroup()

        assertWithMessage("switchRow Section 0 Row 높이(fs=$fsToken)가 실측 회귀 기준선과 다르다")
            .that(measureSwitchSection0RowHeightDp())
            .isWithin(0.02f)
            .of(expectedSwitchSection0Dp)

        assertWithMessage("outlinedButton(새 페이지 삽입) 높이(fs=$fsToken)가 실측 회귀 기준선과 다르다")
            .that(measureTextNodeHeightDp("새 페이지 삽입"))
            .isWithin(0.02f)
            .of(expectedOutlinedButtonDp)

        assertWithMessage("segmented(펜 타입) 행 높이(fs=$fsToken)가 실측 회귀 기준선과 다르다")
            .that(measureMaxContentDescriptionNodeHeightDp(listOf("일반 펜", "압력 펜", "형광펜", "지우개")))
            .isWithin(0.02f)
            .of(expectedSegmentedDp)
    }

    @Config(fontScale = 0.8f)
    @Test
    fun vPadRows_fontScale080_heightsMatchRealNodeBaseline() =
        probe(80, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 52.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 0.9f)
    @Test
    fun vPadRows_fontScale090_heightsMatchRealNodeBaseline() =
        probe(90, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 52.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 1.0f)
    @Test
    fun vPadRows_fontScale100_heightsMatchRealNodeBaseline() =
        probe(100, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 52.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 1.08f)
    @Test
    fun vPadRows_fontScale108_heightsMatchRealNodeBaseline() =
        probe(108, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 52.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 1.15f)
    @Test
    fun vPadRows_fontScale115_heightsMatchRealNodeBaseline() =
        probe(115, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 52.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 1.3f)
    @Test
    fun vPadRows_fontScale130_heightsMatchRealNodeBaseline() =
        probe(130, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 51.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 1.5f)
    @Test
    fun vPadRows_fontScale150_heightsMatchRealNodeBaseline() =
        probe(150, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 52.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 1.7f)
    @Test
    fun vPadRows_fontScale170_heightsMatchRealNodeBaseline() =
        probe(170, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 51.0f, expectedSegmentedDp = 40.0f)

    @Config(fontScale = 2.0f)
    @Test
    fun vPadRows_fontScale200_heightsMatchRealNodeBaseline() =
        probe(200, expectedSwitchSection0Dp = 86.0f, expectedOutlinedButtonDp = 54.0f, expectedSegmentedDp = 40.0f)
}
