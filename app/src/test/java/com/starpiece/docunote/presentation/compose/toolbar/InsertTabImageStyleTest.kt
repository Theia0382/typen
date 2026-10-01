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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.LineCap
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineJoin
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
 * [InsertTab] Image 선택 중 패널 전환 · Image 테두리 섹션 emit — Robolectric 실 노드 검증.
 *
 * | 시나리오 | oracle |
 * |---------|--------|
 * | selectedImageStyle = null | Shape 스타일 그룹("선 색상"/"선 두께"/"선 패턴") 노출 + Image 테두리 섹션("테두리") 부재 |
 * | selectedImageStyle non-null | Image 테두리 섹션 노출 + Shape 스타일 그룹·채우기 부재 + 새 페이지 삽입/이미지 삽입/도형 grid 잔존 |
 * | 테두리 없음 base | 토글("테두리")만 노출 — 색상/두께/패턴 컨트롤 부재 (FillType.SOLID 팔레트 표시 선례 동형) |
 * | 테두리 토글 on (border null base) | `onImageStyleChanged` 정확히 1회 — 검정 2pt 실선 기본 테두리 (독립 리터럴) |
 * | 테두리 토글 off | `withBorder(null)` 형상 emit 1회 |
 * | 테두리 토글 on 재탭 (border 보유 base) | 기존 테두리 보존 내용-동일 emit — 기본값으로 초기화되지 않음 |
 * | 두께 Slider drag 1회 | drag 중 emit 0 + release 시점 정확히 1 emit (독립 리터럴 width 10pt) |
 * | 두께 Slider drag 중 시스템 터치 취소 | emit 0 · 표시값(진행 semantics) 3 — 끌기 전 두께 |
 * | drag 중 외부 base 교체 → up | emit 0 — stale drag 드롭 |
 * | drag 중 선택 해제 (base → null) → up | emit 0 — Image 섹션 composition 이탈로 drag state 소멸 |
 * | Shape 두께 drag 중 Image 선택 전환 (base null → non-null) → up | `onShapeStyleChanged` emit 0 — Shape 그룹 composition 이탈 |
 * | 테두리 색 버튼 click | 즉시 1 emit — 주입 base 의 색만 교체 (독립 리터럴) |
 * | 테두리 패턴 SegmentedButton click | 즉시 1 emit — 주입 base 의 패턴만 교체 (독립 리터럴) |
 *
 * 모든 oracle 은 실 노드 semantics 측정이다 — Slider 는 `SetProgress` 액션 보유 노드
 * (Image 선택 중 Shape Slider 가 composition 에서 떠나 유일), 색 버튼은
 * `colorButton-{ARGB hex}` testTag 로 식별한다. 기대값은 독립 리터럴 [ImageStyle]
 * 전체 생성자로 기술한다 (forward 산식 재유도 금지).
 *
 * 테두리 토글(2버튼 SegmentedButton 행)의 click 만 [performSemanticsAction] (OnClick) 으로
 * 발화한다 — Robolectric 터치 주입이 광폭(약 100dp+) M3 SegmentedButton 노드에 도달하지
 * 않는 환경 한계 (4버튼 패턴 행의 약 52dp 버튼은 실 터치 정상 도달 — 본 스위트 패턴
 * 테스트가 실 터치로 관측). semantics OnClick 액션도 실 composition 노드의 onClick
 * 결선을 그대로 구동하므로 emit 형상 oracle 은 동일하게 유지된다.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33], qualifiers = "w1280dp-h800dp-land")`
 * + Theme [DocunoteTheme]. 노드 조작 전 [performScrollTo] 로 가시화한다 (세로 스크롤 패널).
 *
 * @see InsertTab
 * @see InsertTabSliderCommitTest Shape 선 두께 Slider 측 동형 스위트
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class InsertTabImageStyleTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /** 선택 Image 모사 base — 빨강 파선 3pt 테두리 (토글 기본값 검정 2pt 실선과 내용 상이) */
    private val borderedBase = ImageStyle(
        border = LineStyle(
            color = 0xFFD32F2F.toInt(),
            width = 3f,
            dashPattern = LineDash.DASH,
            capStyle = LineCap.ROUND,
            joinStyle = LineJoin.ROUND
        ),
        crop = null
    )

    /** 외부 교체용 base — 파랑 실선 5pt 테두리 (borderedBase 와 내용 상이) */
    private val switchedBase = ImageStyle(
        border = LineStyle(
            color = 0xFF1976D2.toInt(),
            width = 5f,
            dashPattern = LineDash.SOLID,
            capStyle = LineCap.ROUND,
            joinStyle = LineJoin.ROUND
        ),
        crop = null
    )

    /** Slider 실 노드 — Image 선택 중 SetProgress 액션 보유 노드는 패널에서 유일하다 */
    private fun sliderNode() =
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))

    /**
     * InsertTab 을 240dp 툴바 폭으로 호스팅한다.
     *
     * element 선택은 TextInput 모드에서만 성립하는 불변(ModeSelectionGuard)에 따라
     * InputMode.TextInput 고정으로 호스팅한다. selectedShapeType 은 닫힌 도형
     * (RECTANGLE) 으로 주입해 "채우기 섹션 부재" 단언이 공허 통과하지 않게 한다.
     *
     * @param imageStyleProvider selectedImageStyle 공급자 (외부 base 교체 모사용 state 읽기)
     * @param onShapeStyleChanged Shape 스타일 emit 캡처 콜백 (패널 전환 late commit 관측용)
     * @param onImageStyleChanged emit 캡처 콜백
     */
    private fun setInsertTab(
        imageStyleProvider: () -> ImageStyle?,
        onShapeStyleChanged: (ShapeStyle) -> Unit = {},
        cropActive: Boolean = false,
        onEnterCrop: () -> Unit = {},
        onCommitCrop: () -> Unit = {},
        onImageStyleChanged: (ImageStyle) -> Unit = {}
    ) {
        composeRule.setContent {
            DocunoteTheme {
                InsertTab(
                    currentInputMode = InputMode.TextInput,
                    selectedShapeType = ShapeType.RECTANGLE,
                    currentShapeStyle = ShapeStyle.DEFAULT,
                    onShapeTypeChanged = {},
                    onShapeStyleChanged = onShapeStyleChanged,
                    selectedImageStyle = imageStyleProvider(),
                    onImageStyleChanged = onImageStyleChanged,
                    cropActive = cropActive,
                    onEnterCrop = onEnterCrop,
                    onCommitCrop = onCommitCrop,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
    }

    /**
     * T6(a) — selectedImageStyle = null (Image 비선택) 이면 Shape 스타일 그룹이
     * 노출되고 Image 테두리 섹션은 존재하지 않는다 (현행 패널 보존).
     */
    @Test
    fun `null image style shows shape style groups without border section`() {
        setInsertTab(imageStyleProvider = { null })

        composeRule.onNodeWithText("선 색상").assertExists()
        composeRule.onNodeWithText("선 두께").assertExists()
        composeRule.onNodeWithText("선 패턴").assertExists()
        composeRule.onNodeWithText("채우기").assertExists()
        composeRule.onNodeWithText("테두리").assertDoesNotExist()
    }

    /**
     * T6(a) — selectedImageStyle non-null (Image 선택 중) 이면 패널이 Image 테두리
     * 섹션으로 전환된다: 테두리 4그룹 노출 + Shape 스타일 그룹·채우기 부재 +
     * 새 페이지 삽입 / 이미지 삽입 / 도형 타입 grid 잔존 (스타일 편집과 직교).
     */
    @Test
    fun `selected image style switches panel to border section keeping orthogonal actions`() {
        setInsertTab(imageStyleProvider = { borderedBase })

        // Image 테두리 4그룹 노출 (border non-null 이므로 색상/두께/패턴 표시)
        composeRule.onNodeWithText("테두리").assertExists()
        composeRule.onNodeWithText("테두리 색상").assertExists()
        composeRule.onNodeWithText("테두리 두께").assertExists()
        composeRule.onNodeWithText("테두리 패턴").assertExists()

        // Shape 스타일 그룹 부재 (RECTANGLE 닫힌 도형 주입 — 채우기 부재가 공허하지 않음)
        composeRule.onNodeWithText("선 색상").assertDoesNotExist()
        composeRule.onNodeWithText("선 두께").assertDoesNotExist()
        composeRule.onNodeWithText("선 패턴").assertDoesNotExist()
        composeRule.onNodeWithText("채우기").assertDoesNotExist()

        // 직교 액션·도구 진입 잔존
        composeRule.onNodeWithText("새 페이지 삽입").assertExists()
        composeRule.onNodeWithText("갤러리에서 선택").assertExists()
        composeRule.onNodeWithContentDescription("사각형").assertExists()
    }

    /**
     * T6(a) — 테두리 없음 base 에서는 토글만 노출되고 색상/두께/패턴 컨트롤은
     * 표시되지 않는다 (FillType.SOLID 시 팔레트 표시 선례 동형).
     */
    @Test
    fun `borderless image style hides border controls behind toggle`() {
        setInsertTab(imageStyleProvider = { ImageStyle(border = null, crop = null) })

        composeRule.onNodeWithText("테두리").assertExists()
        composeRule.onNodeWithText("테두리 색상").assertDoesNotExist()
        composeRule.onNodeWithText("테두리 두께").assertDoesNotExist()
        composeRule.onNodeWithText("테두리 패턴").assertDoesNotExist()
    }

    /**
     * T6(b) — 테두리 없음 base 에서 "있음" 토글 click 시 검정 2pt 실선 기본 테두리가
     * 정확히 1회 emit 된다.
     */
    @Test
    fun `border toggle on emits default border once`() {
        val emitted = mutableListOf<ImageStyle>()
        setInsertTab(imageStyleProvider = { ImageStyle(border = null, crop = null) }) {
            emitted += it
        }

        // 광폭 SegmentedButton 은 Robolectric 터치 주입 미도달 — semantics OnClick 발화
        composeRule.onNodeWithText("있음")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // 독립 리터럴 기대값: 검정 2pt 실선 기본 테두리 활성
        val expected = ImageStyle(
            border = LineStyle(
                color = 0xFF000000.toInt(),
                width = 2f,
                dashPattern = LineDash.SOLID,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            ),
            crop = null
        )
        assertThat(emitted).containsExactly(expected)
    }

    /**
     * T6(b) — 테두리 보유 base 에서 "없음" 토글 click 시 border = null 이
     * 정확히 1회 emit 된다.
     */
    @Test
    fun `border toggle off emits null border once`() {
        val emitted = mutableListOf<ImageStyle>()
        setInsertTab(imageStyleProvider = { borderedBase }) { emitted += it }

        // 광폭 SegmentedButton 은 Robolectric 터치 주입 미도달 — semantics OnClick 발화
        composeRule.onNodeWithText("없음")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertThat(emitted).containsExactly(ImageStyle(border = null, crop = null))
    }

    /**
     * T6(b) — 테두리 보유 base (빨강 파선 3pt) 에서 "있음" 재탭 시 기존 테두리가
     * 보존된 내용-동일 값이 emit 된다 — 재탭으로 기본 테두리(검정 2pt 실선)로
     * 초기화되는 파괴적 재설정 회귀를 봉인한다 (내용-동일 emit 자체는 ViewModel
     * dirty-guard 가 dispatch 0 으로 차단).
     */
    @Test
    fun `border toggle on retap preserves existing border`() {
        val emitted = mutableListOf<ImageStyle>()
        setInsertTab(imageStyleProvider = { borderedBase }) { emitted += it }

        // 광폭 SegmentedButton 은 Robolectric 터치 주입 미도달 — semantics OnClick 발화
        composeRule.onNodeWithText("있음")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // 독립 리터럴 기대값: 주입 base 와 내용 동일 — 빨강 파선 3pt 그대로
        val expected = ImageStyle(
            border = LineStyle(
                color = 0xFFD32F2F.toInt(),
                width = 3f,
                dashPattern = LineDash.DASH,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            ),
            crop = null
        )
        assertThat(emitted).containsExactly(expected)
    }

    /**
     * T6(c) — 두께 Slider 정상 drag 1회에서 `onImageStyleChanged` 가 release 시점에
     * 정확히 1회 emit 된다. release 직전 emit 0 을 중간 단언해 "drag-중 emit 0" 과
     * "release 시점 emit" 을 직접 관측한다. 최종 move 는 thumb 를 우측 경계 밖으로
     * 이동시켜 두께를 10pt 로 고정한다 (위치 의존 없는 결정적 oracle).
     */
    @Test
    fun `border width drag emits exactly once at release`() {
        val emitted = mutableListOf<ImageStyle>()
        setInsertTab(imageStyleProvider = { borderedBase }) { emitted += it }

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.waitForIdle()

        // release 전 — drag 중 emit 0
        assertThat(emitted).isEmpty()

        sliderNode().performTouchInput {
            // 우측 경계 밖으로 이동 — thumb 반폭 패딩과 무관하게 max(10pt) 로 coerce 보장
            moveTo(Offset(width + 100f, height / 2f))
            up()
        }
        composeRule.waitForIdle()

        // 독립 리터럴 기대값: 빨강 파선 base 의 두께만 10pt 로 교체 — 색/패턴 보존
        val expected = ImageStyle(
            border = LineStyle(
                color = 0xFFD32F2F.toInt(),
                width = 10f,
                dashPattern = LineDash.DASH,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            ),
            crop = null
        )
        assertThat(emitted).containsExactly(expected)
    }

    /**
     * 테두리 두께 슬라이더를 끄는 도중 시스템이 터치를 취소하면 커밋하지 않고, 표시값은 끌기 전 두께(base
     * 3pt)로 돌아온다 — 선택 이미지의 스타일을 시스템 취소가 바꾸지 않는다.
     */
    @Test
    fun `border width drag cancelled by the system commits nothing and restores the pre-drag width`() {
        val emitted = mutableListOf<ImageStyle>()
        setInsertTab(imageStyleProvider = { borderedBase }) { emitted += it }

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

    /** 테두리 두께 슬라이더의 현재 표시값(진행 semantics). */
    private fun sliderProgress(): Float =
        sliderNode().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    /**
     * T6(d) — drag 중 외부에서 selectedImageStyle 이 내용 상이 값으로 교체되면
     * (선택 해제/전환·외부 스타일 변경 모사) 추가 move 없는 release 에서 emit 0 —
     * stale drag 드롭 (`remember(selectedImageStyle)` key race 가드).
     */
    @Test
    fun `base switch during drag drops stale border width commit`() {
        val emitted = mutableListOf<ImageStyle>()
        var base by mutableStateOf(borderedBase)
        setInsertTab(imageStyleProvider = { base }) { emitted += it }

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
     * T6(d) — 두께 Slider drag 중 선택이 해제되면 (base → null, 패널 Shape 모드 복귀)
     * Image 테두리 섹션이 composition 에서 이탈하며 진행 중 drag state 가 함께 소멸한다 —
     * release 시점 `onImageStyleChanged` emit 0 (deselect race 의 composition 이탈
     * 2차 방어 경로 직접 관측). up 은 root 주입 — Image Slider 노드가 이미 소멸한 상태.
     */
    @Test
    fun `deselect during drag drops border width commit via composition exit`() {
        val emitted = mutableListOf<ImageStyle>()
        var base by mutableStateOf<ImageStyle?>(borderedBase)
        setInsertTab(imageStyleProvider = { base }) { emitted += it }

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.runOnIdle { base = null }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
    }

    /**
     * T6(d) 역방향 — Shape 선 두께 Slider drag 중 Image 선택 전환 (selectedImageStyle
     * null → non-null) 시 Shape 스타일 그룹이 composition 에서 이탈하며 진행 중 drag 가
     * 소멸한다 — release 시점 `onShapeStyleChanged` late commit 0 (패널 전환의 동적
     * 회귀 방어). Image 측 spurious emit 0 도 함께 단언한다.
     */
    @Test
    fun `panel switch during shape drag drops stale shape width commit`() {
        val shapeEmitted = mutableListOf<ShapeStyle>()
        val imageEmitted = mutableListOf<ImageStyle>()
        var base by mutableStateOf<ImageStyle?>(null)
        setInsertTab(
            imageStyleProvider = { base },
            onShapeStyleChanged = { shapeEmitted += it }
        ) { imageEmitted += it }

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.runOnIdle { base = borderedBase }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(shapeEmitted).isEmpty()
        assertThat(imageEmitted).isEmpty()
    }

    /**
     * T6(e) — 테두리 색 버튼 (파랑) 실 노드 click 시 즉시 정확히 1회 emit 되고,
     * 캡처값은 주입 base 의 테두리 색만 파랑으로 교체된 값이다 — 두께/패턴 보존.
     */
    @Test
    fun `border color tap commits once on injected base`() {
        val emitted = mutableListOf<ImageStyle>()
        setInsertTab(imageStyleProvider = { borderedBase }) { emitted += it }

        composeRule.onNodeWithTag("colorButton-FF1976D2").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 독립 리터럴 기대값: 빨강 파선 3pt base 에서 색만 파랑 — width 3f / DASH 보존
        val expected = ImageStyle(
            border = LineStyle(
                color = 0xFF1976D2.toInt(),
                width = 3f,
                dashPattern = LineDash.DASH,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            ),
            crop = null
        )
        assertThat(emitted).containsExactly(expected)
    }

    /**
     * T6(e) — 테두리 패턴 SegmentedButton ("점선") 실 노드 click 시 즉시 정확히 1회
     * emit 되고, 캡처값은 주입 base 의 패턴만 점선으로 교체된 값이다 — 색/두께 보존.
     */
    @Test
    fun `border pattern tap commits once on injected base`() {
        val emitted = mutableListOf<ImageStyle>()
        setInsertTab(imageStyleProvider = { borderedBase }) { emitted += it }

        composeRule.onNodeWithText("점선").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 독립 리터럴 기대값: 빨강 파선 3pt base 에서 패턴만 점선 — 색/두께 보존
        val expected = ImageStyle(
            border = LineStyle(
                color = 0xFFD32F2F.toInt(),
                width = 3f,
                dashPattern = LineDash.DOT,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            ),
            crop = null
        )
        assertThat(emitted).containsExactly(expected)
    }

    // ==================== crop 토글 (진입 트리거 UI) ====================

    /**
     * crop 토글 — Image 선택 중이면 "자르기" 토글이 테두리 섹션 아래 노출된다 (Image 비선택엔 부재).
     */
    @Test
    fun `crop toggle shows when image selected and hides when not`() {
        setInsertTab(imageStyleProvider = { borderedBase })
        composeRule.onNodeWithText("자르기").assertExists()
    }

    /**
     * crop 토글 — Image 비선택(Shape 그룹)에서는 "자르기" 토글이 존재하지 않는다.
     */
    @Test
    fun `crop toggle absent when image not selected`() {
        setInsertTab(imageStyleProvider = { null })
        composeRule.onNodeWithText("자르기").assertDoesNotExist()
    }

    /**
     * crop 토글 off (cropActive=false) 에서 tap 시 crop 편집 진입(`onEnterCrop`) 이 정확히 1회
     * 발화하고 종료(`onCommitCrop`) 는 발화하지 않는다.
     */
    @Test
    fun `crop toggle tap when inactive enters crop once`() {
        var enterCount = 0
        var commitCount = 0
        setInsertTab(
            imageStyleProvider = { borderedBase },
            cropActive = false,
            onEnterCrop = { enterCount++ },
            onCommitCrop = { commitCount++ }
        )

        composeRule.onNodeWithText("자르기")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertThat(enterCount).isEqualTo(1)
        assertThat(commitCount).isEqualTo(0)
    }

    /**
     * crop 토글 on (cropActive=true) 에서 tap 시 crop 종료·커밋(`onCommitCrop`) 이 정확히 1회
     * 발화하고 진입(`onEnterCrop`) 은 발화하지 않는다 (토글 자체가 종료 트리거).
     */
    @Test
    fun `crop toggle tap when active commits crop once`() {
        var enterCount = 0
        var commitCount = 0
        setInsertTab(
            imageStyleProvider = { borderedBase },
            cropActive = true,
            onEnterCrop = { enterCount++ },
            onCommitCrop = { commitCount++ }
        )

        composeRule.onNodeWithText("자르기")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertThat(commitCount).isEqualTo(1)
        assertThat(enterCount).isEqualTo(0)
    }
}
