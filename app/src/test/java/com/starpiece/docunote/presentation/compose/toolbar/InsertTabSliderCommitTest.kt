package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.FillStyle
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [InsertTab] 선 두께 Slider commit-시점 emit · race 드롭 · 패널 표시 정합 — Robolectric 실 노드 검증.
 *
 * | ID | 시나리오 | oracle |
 * |----|---------|--------|
 * | T-D4-1 | 정상 drag 1회 (swipe) | `onShapeStyleChanged` 정확히 1회 (release 시점) — drag-중 emit 0 |
 * | T-SC-1 | drag 중 시스템 터치 취소 | emit 0 · 표시값(진행 semantics) 3 — 끌기 전 두께 |
 * | T-D4-2 | drag 중 외부 base 교체(내용 상이) → 추가 move 없이 up | emit 0 — stale drag 드롭 |
 * | T-D4-5 | drag 중 외부 base 교체 → 추가 move → up | emit 정확히 1, 캡처값 == 새 base 기준 독립 리터럴 (구 base 비혼입) |
 * | T-A1-3 | element style 주입 후 선 색 버튼 실 노드 click | 캡처값 == 주입 base 의 색만 교체된 독립 리터럴 (다음-그리기 값 비혼입) |
 * | T-D2-1 | element style 주입 → 패널 표시 | pt 라벨 "3pt" + 해당 색 버튼 isSelected ∧ testTag 매칭 노드 정확히 1 |
 * | T-D2-2 | `selectedShapeType = RECTANGLE` 주입 | 채우기 섹션 노드 존재 |
 * | T-D2-3 | TextInput + 임의 `selectedShapeType` 주입 | 도형 타입 grid 범위 isSelected 노드 0 (InputMode 게이트, steady-state) |
 * | T-D2-3 양성 컨트롤 | ShapeDrawing + RECTANGLE 주입 | isSelected ∧ contentDescription("사각형") 노드 정확히 1 — T-D2-3 absence oracle 의 matcher 도달성 고정 |
 * | G15-1 | 선 두께 저장값 7.9999995 주입 | 라벨 "8pt" (절사 "7pt" 아님) |
 * | G15-2 | 이미지 테두리 두께 저장값 7.9999995 주입 | 라벨 "8pt" |
 * | G15-3 | 선 두께 Slider `SetProgress(7f)` | 커밋 두께 == 7.0f 정확히 (Slider 눈금 보간 오차 비혼입) |
 * | G15-3b | 이미지 테두리 두께 Slider `SetProgress(7f)` | 커밋 테두리 두께 == 7.0f 정확히 |
 *
 * 모든 oracle 은 실 노드 semantics 측정이다 — Slider 는 `SetProgress` 액션 보유 노드로,
 * 색 버튼은 `colorButton-{ARGB hex}` testTag + selected semantics 로 식별한다.
 * 기대값은 독립 리터럴 [ShapeStyle] 전체 생성자로 기술한다 (forward 산식 재유도 금지).
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33], qualifiers = "w1280dp-h800dp-land")`
 * + Theme [DocunoteTheme]. 노드 조작 전 [performScrollTo] 로 가시화한다 (세로 스크롤 패널).
 *
 * @see InsertTab
 * @see ColorButton
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class InsertTabSliderCommitTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /** 선택 element 모사 base — 빨강 실선 3pt (다음-그리기 기본값 검정 2pt 와 내용 상이) */
    private val elementBase = ShapeStyle(
        lineStyle = LineStyle(color = 0xFFD32F2F.toInt(), width = 3f),
        fillStyle = FillStyle()
    )

    /** 외부 교체용 base — 파랑 실선 5pt (elementBase 와 내용 상이) */
    private val switchedBase = ShapeStyle(
        lineStyle = LineStyle(color = 0xFF1976D2.toInt(), width = 5f),
        fillStyle = FillStyle()
    )

    /** Slider 실 노드 — SetProgress semantics 액션 보유 노드는 패널에서 유일하다 */
    private fun sliderNode() =
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))

    /**
     * InsertTab 을 240dp 툴바 폭으로 호스팅한다.
     *
     * @param styleProvider currentShapeStyle 공급자 (외부 base 교체 모사용 state 읽기)
     * @param inputMode 주입할 InputMode
     * @param shapeType 주입할 selectedShapeType
     * @param onStyleChanged emit 캡처 콜백
     */
    private fun setInsertTab(
        styleProvider: () -> ShapeStyle,
        inputMode: InputMode = InputMode.TextInput,
        shapeType: ShapeType = ShapeType.LINE,
        onStyleChanged: (ShapeStyle) -> Unit
    ) {
        composeRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = inputMode,
                    selectedShapeType = shapeType,
                    currentShapeStyle = styleProvider(),
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = onStyleChanged,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
    }

    /**
     * T-D4-1 — 정상 drag 1회에서 `onShapeStyleChanged` 가 release 시점에 정확히 1회
     * emit 된다. 제스처를 down+move 블록과 up 블록으로 분리하고 release 직전 emit 0 을
     * 중간 단언해 "drag-중 emit 0" 과 "release 시점 emit" 을 테스트 단독으로 직접 관측한다
     * (첫 move 에서 emit 후 release 침묵인 가상 구현도 RED).
     */
    @Test
    fun `single drag gesture emits exactly once at release`() {
        val emitted = mutableListOf<ShapeStyle>()
        setInsertTab(styleProvider = { elementBase }) { emitted += it }

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.waitForIdle()

        // release 전 — drag 중 emit 0 (구 즉시-emit 회귀 직접 관측)
        assertThat(emitted).isEmpty()

        sliderNode().performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(emitted).hasSize(1)
    }

    /**
     * 선 두께 슬라이더를 끄는 도중 시스템이 터치를 취소하면 커밋하지 않고, 표시값은 끌기 전 두께(base 3pt)로
     * 돌아온다 — 선택 element 의 스타일을 시스템 취소가 바꾸지 않는다.
     */
    @Test
    fun `drag cancelled by the system commits nothing and restores the pre-drag width`() {
        val emitted = mutableListOf<ShapeStyle>()
        setInsertTab(styleProvider = { elementBase }) { emitted += it }

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.waitForIdle()
        // 취소 전 — 표시값이 끈 두께로 바뀌어 있다.
        assertThat(sliderProgress()).isNotEqualTo(3f)

        sliderNode().performTouchInput { cancel() }
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
        assertThat(sliderProgress()).isEqualTo(3f)
    }

    /** 두께 슬라이더의 현재 표시값(진행 semantics). */
    private fun sliderProgress(): Float =
        sliderNode().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    /**
     * T-D4-2 — drag 중 외부에서 currentShapeStyle 이 내용 상이 값으로 교체되면
     * (선택 해제/전환 모사) 추가 move 없는 release 에서 emit 0 — stale drag 드롭.
     */
    @Test
    fun `base switch during drag drops stale commit`() {
        val emitted = mutableListOf<ShapeStyle>()
        var base by mutableStateOf(elementBase)
        setInsertTab(styleProvider = { base }) { emitted += it }

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.runOnIdle { base = switchedBase }
        composeRule.waitForIdle()
        sliderNode().performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
    }

    /**
     * T-D4-5 — drag 중 외부 base 교체 후 drag 가 계속되면 (추가 move → up)
     * 새 base 기준으로 정확히 1회 emit 된다 — 구 base 비혼입 (coherent-at-commit).
     *
     * 추가 move 는 thumb 를 우측 끝까지 이동시켜 최종 두께를 10pt 로 고정한다
     * (valueRange 1..10 의 우측 경계 — 위치 의존 없는 결정적 oracle).
     */
    @Test
    fun `drag continued after base switch emits once on new base`() {
        val emitted = mutableListOf<ShapeStyle>()
        var base by mutableStateOf(elementBase)
        setInsertTab(styleProvider = { base }) { emitted += it }

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 8f, 0f))
        }
        composeRule.runOnIdle { base = switchedBase }
        composeRule.waitForIdle()
        sliderNode().performTouchInput {
            // 우측 경계 밖으로 이동 — thumb 반폭 패딩과 무관하게 max(10pt) 로 coerce 보장
            moveTo(Offset(width + 100f, height / 2f))
            up()
        }
        composeRule.waitForIdle()

        // 독립 리터럴 기대값: switchedBase(파랑 실선 5pt) 의 두께만 10pt 로 교체된 전체 생성자
        val expected = ShapeStyle(
            lineStyle = LineStyle(color = 0xFF1976D2.toInt(), width = 10f),
            fillStyle = FillStyle()
        )
        assertThat(emitted).containsExactly(expected)
    }

    /**
     * T-A1-3 — element style (빨강 실선 3pt) 주입 후 선 색 파랑 버튼 실 노드 click 시
     * 캡처값이 주입 base 의 선 색만 파랑으로 교체된 값이다 — 다음-그리기 값 비혼입 (base 정확성).
     */
    @Test
    fun `line color tap commits on injected element base`() {
        val emitted = mutableListOf<ShapeStyle>()
        setInsertTab(styleProvider = { elementBase }) { emitted += it }

        composeRule.onNodeWithTag("colorButton-FF1976D2").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 독립 리터럴 기대값: 빨강 실선 3pt base 에서 선 색만 파랑 — width 3f 보존
        val expected = ShapeStyle(
            lineStyle = LineStyle(color = 0xFF1976D2.toInt(), width = 3f),
            fillStyle = FillStyle()
        )
        assertThat(emitted).containsExactly(expected)
    }

    /**
     * T-D2-1 — element style (빨강 실선 3pt) 주입 시 패널이 그 값을 표시한다:
     * pt 라벨 "3pt" + 빨강 선 색 버튼이 isSelected ∧ testTag 매칭으로 정확히 1개.
     */
    @Test
    fun `panel displays injected element style`() {
        setInsertTab(styleProvider = { elementBase }) {}

        composeRule.onNodeWithText("3pt").assertExists()
        composeRule.onAllNodes(hasTestTag("colorButton-FFD32F2F") and isSelected())
            .assertCountEquals(1)
    }

    /**
     * T-D2-2 — `selectedShapeType = RECTANGLE` (element 타입 모사) 주입 시
     * 채우기 섹션이 노출된다 (닫힌 도형 노출 전환).
     */
    @Test
    fun `closed shape type injection shows fill section`() {
        setInsertTab(styleProvider = { elementBase }, shapeType = ShapeType.RECTANGLE) {}

        composeRule.onNodeWithText("채우기").assertExists()
    }

    /**
     * T-D2-3 — `currentInputMode = TextInput` + 임의 `selectedShapeType` 주입 시
     * 도형 타입 grid 범위에 isSelected 노드가 0 이다 (InputMode 게이트 — steady-state oracle).
     *
     * grid 범위 식별: 도형 타입 버튼의 merged semantics 는 아이콘 contentDescription
     * (한글 도형 이름) 을 포함한다 — 독립 리터럴 라벨 전수로 범위를 한정한다.
     */
    @Test
    fun `text input mode keeps shape type grid unselected`() {
        setInsertTab(
            styleProvider = { elementBase },
            inputMode = InputMode.TextInput,
            shapeType = ShapeType.RECTANGLE
        ) {}

        val shapeTypeLabels = listOf("직선", "사각형", "타원", "화살표", "다각형", "텍스트")
        shapeTypeLabels.forEach { label ->
            composeRule.onAllNodes(isSelected() and hasContentDescription(label))
                .assertCountEquals(0)
        }
    }

    /**
     * T-D2-3 양성 컨트롤 — ShapeDrawing 모드 + RECTANGLE 주입 시 동일 matcher family
     * (isSelected ∧ hasContentDescription("사각형")) 가 정확히 1개 노드에 도달한다.
     *
     * T-D2-3 의 absence oracle (count 0) 이 라벨 문자열/semantics 병합 드리프트로 공허
     * 통과(vacuous pass)하지 않도록 matcher 도달 가능성을 스위트 안에서 고정한다.
     */
    @Test
    fun `shape drawing mode marks injected shape type selected`() {
        setInsertTab(
            styleProvider = { elementBase },
            inputMode = InputMode.ShapeDrawing,
            shapeType = ShapeType.RECTANGLE
        ) {}

        composeRule.onAllNodes(isSelected() and hasContentDescription("사각형"))
            .assertCountEquals(1)
    }

    /**
     * G15-1 — 저장값이 7.9999995 인 선 두께는 라벨이 반올림 정수 "8pt" 다(정수 절사로 "7pt" 가 되지 않는다).
     */
    @Test
    fun `line width label rounds a near-integer stored width`() {
        val nearEight = ShapeStyle(
            lineStyle = LineStyle(color = 0xFFD32F2F.toInt(), width = 7.9999995f),
            fillStyle = FillStyle()
        )
        setInsertTab(styleProvider = { nearEight }) {}

        composeRule.onNodeWithText("8pt").assertExists()
    }

    /**
     * G15-2 — 저장값이 7.9999995 인 이미지 테두리 두께도 라벨이 "8pt" 다.
     */
    @Test
    fun `border width label rounds a near-integer stored width`() {
        composeRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.LINE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = {},
                    selectedImageStyle = ImageStyle(
                        border = LineStyle(color = 0xFFD32F2F.toInt(), width = 7.9999995f)
                    ),
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }

        composeRule.onNodeWithText("8pt").assertExists()
    }

    /**
     * G15-3 — Slider 를 7 눈금에 놓으면 커밋 두께가 정확히 7.0 이다(눈금 보간의 float 오차가 저장값에 섞이지 않는다).
     */
    @Test
    fun `line width commit is an exact integer`() {
        val emitted = mutableListOf<ShapeStyle>()
        setInsertTab(styleProvider = { elementBase }) { emitted += it }

        sliderNode().performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
        composeRule.waitForIdle()

        val expected = ShapeStyle(
            lineStyle = LineStyle(color = 0xFFD32F2F.toInt(), width = 7f),
            fillStyle = FillStyle()
        )
        assertThat(emitted).containsExactly(expected)
    }

    /**
     * G15-3b — 이미지 테두리 두께 Slider 를 7 눈금에 놓아도 커밋 두께가 정확히 7.0 이다(선 두께와 같은 1..10 · 8 눈금 Slider —
     * 7 눈금의 보간 값은 7.0000005).
     */
    @Test
    fun `border width commit is an exact integer`() {
        val emitted = mutableListOf<ImageStyle>()
        composeRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.LINE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = {},
                    selectedImageStyle = ImageStyle(border = LineStyle(color = 0xFFD32F2F.toInt(), width = 3f)),
                    onImageStyleChanged = { emitted += it },
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }

        sliderNode().performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
        composeRule.waitForIdle()

        assertThat(emitted).containsExactly(ImageStyle(border = LineStyle(color = 0xFFD32F2F.toInt(), width = 7f)))
    }
}
