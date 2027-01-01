package com.starpiece.typen.presentation.compose.screens.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * insert 탭 스타일 패널 라우팅 / 표시값 derive 순수 helper 단위 테스트.
 *
 * # 검증 영역
 *
 * 1. [resolveShapeStyleTarget] 라우팅 판정 (Compose 무의존, JVM 직접 도달) — 도형 선택 유무에
 *    따른 SELECTED_ELEMENT / NEXT_DRAW 식별.
 * 2. [resolvePanelShapeStyle] / [resolvePanelShapeType] effective derive — 선택 중 = 선택
 *    element 값, 비선택 = 다음-그리기 값.
 * 3. predicate 의 Image-blind 구조 — Image 선택 상황(도형 선택 null)에서 NEXT_DRAW 라우팅 +
 *    다음-그리기 표시 유지 산식 고정 (패널 = Shape 전용, Image 분기 코드 0).
 * 4. EditorScreen `onShapeStyleChanged` hub 의 결선 동형 — helper 판정을 when 으로 소비해
 *    SELECTED_ELEMENT → [ShapeViewModel.updateSelectedStyle] / NEXT_DRAW →
 *    [ShapeViewModel.setStyle] 위임 (relaxed-mockk VM verify,
 *    SelectedElementDeleteRouterTest 의 hub 동형 패턴). 종착 dispatch 는 VM 내부 책임으로
 *    ShapeViewModelTest 가 별도 검증한다.
 *
 * 세 함수는 `selectedShapeElement` 단일 입력을 공유하므로 라우팅 판정 = 표시값 = builder base
 * 가 같은 snapshot 에서 파생된다 (동일-source 불변).
 */
class SelectedShapeStyleRouterTest : BaseTest() {

    /** element 고유 style — 다음-그리기 기본값과 상이한 값 (빨강 8pt). */
    private val elementStyle = ShapeStyle(
        lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = Pt(8.0f))
    )

    /** 다음-그리기 스타일 — element style 과 상이. */
    private val nextDrawStyle = ShapeStyle.DEFAULT

    /** ELLIPSE element fixture — 다음-그리기 도구 타입(RECTANGLE)과 상이한 타입. */
    private fun selectedElement(): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(1000L), bottom = Emu(1000L)),
        zOrder = 0,
        shapeType = ShapeType.ELLIPSE,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1000L), Emu(1000L)))
        ),
        style = elementStyle,
        transform = ElementTransform.IDENTITY
    )

    // ==================== T-A2-1: 라우팅 판정 ====================

    @Test
    fun `도형 선택 중이면 SELECTED_ELEMENT 로 라우팅`() {
        val target = resolveShapeStyleTarget(selectedShapeElement = selectedElement())
        assertEquals(ShapeStyleTarget.SELECTED_ELEMENT, target)
    }

    @Test
    fun `도형 선택 없음이면 NEXT_DRAW 로 라우팅`() {
        val target = resolveShapeStyleTarget(selectedShapeElement = null)
        assertEquals(ShapeStyleTarget.NEXT_DRAW, target)
    }

    // ==================== effective derive (선택 중) ====================

    @Test
    fun `선택 중 패널 표시 style 은 선택 element 의 style`() {
        val style = resolvePanelShapeStyle(
            selectedShapeElement = selectedElement(),
            nextDrawStyle = nextDrawStyle
        )
        assertEquals(elementStyle, style)
    }

    @Test
    fun `선택 중 패널 표시 type 은 선택 element 의 shapeType`() {
        val type = resolvePanelShapeType(
            selectedShapeElement = selectedElement(),
            nextDrawType = ShapeType.RECTANGLE
        )
        assertEquals(ShapeType.ELLIPSE, type)
    }

    // ==================== T-A3-1: Image-blind 라우팅 (Image 선택 상황) ====================

    /**
     * Image 선택 중의 Shape 측 상태는 `selectedShapeElement == null` (cross-type 단일 선택
     * 불변) — predicate 가 Image 신호를 입력으로 받지 않으므로 NEXT_DRAW 가 산식에서 자동
     * 도출된다 (Image 분기 코드 0 구조 고정).
     */
    @Test
    fun `Image 선택 상황(도형 선택 null)이면 NEXT_DRAW — predicate Image-blind 고정`() {
        val target = resolveShapeStyleTarget(selectedShapeElement = null)
        assertEquals(ShapeStyleTarget.NEXT_DRAW, target)
    }

    // ==================== T-A3-2: Image 선택 중 다음-그리기 표시 유지 산식 ====================

    @Test
    fun `도형 선택 null 이면 패널 표시 style 은 다음-그리기 값 fallback`() {
        // DEFAULT 와 상이한 독립 리터럴 — 구현이 파라미터를 무시하고 DEFAULT 를
        //   하드코딩 fallback 하는 회귀를 판별하는 passthrough oracle (초록 5pt).
        val nonDefaultNextDraw = ShapeStyle(
            lineStyle = LineStyle(color = 0xFF00FF00.toInt(), width = Pt(5.0f))
        )
        val style = resolvePanelShapeStyle(
            selectedShapeElement = null,
            nextDrawStyle = nonDefaultNextDraw
        )
        assertEquals(nonDefaultNextDraw, style)
    }

    @Test
    fun `도형 선택 null 이면 패널 표시 type 은 다음-그리기 도구 타입 fallback`() {
        val type = resolvePanelShapeType(
            selectedShapeElement = null,
            nextDrawType = ShapeType.LINE
        )
        assertEquals(ShapeType.LINE, type)
    }

    // ==================== T-A1-2 / T-A2-2: hub 결선 동형 ====================

    /**
     * EditorScreen `onShapeStyleChanged` hub 와 동형인 라우팅 로직 — helper 판정을
     * `val target` 1회 바인딩으로 산출하고 when 분기가 그대로 소비한다 (판정-소비 단일
     * snapshot).
     */
    private fun dispatchStyle(
        shapeVm: ShapeViewModel,
        selectedShapeElement: ShapeElement?,
        shapeStyle: ShapeStyle
    ) {
        val target = resolveShapeStyleTarget(selectedShapeElement)
        when (target) {
            ShapeStyleTarget.SELECTED_ELEMENT -> shapeVm.updateSelectedStyle(shapeStyle)
            ShapeStyleTarget.NEXT_DRAW -> shapeVm.setStyle(shapeStyle)
        }
    }

    @Test
    fun `도형 선택 중 emit 은 updateSelectedStyle 로만 위임 - setStyle 0회`() {
        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val emitted = elementStyle.withLineWidth(Pt(5.0f))

        dispatchStyle(shapeVm, selectedShapeElement = selectedElement(), shapeStyle = emitted)

        verify(exactly = 1) { shapeVm.updateSelectedStyle(emitted) }
        verify(exactly = 0) { shapeVm.setStyle(any()) }
    }

    @Test
    fun `도형 비선택 emit 은 setStyle 로만 위임 - updateSelectedStyle 0회`() {
        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val emitted = nextDrawStyle.withLineWidth(Pt(5.0f))

        dispatchStyle(shapeVm, selectedShapeElement = null, shapeStyle = emitted)

        verify(exactly = 1) { shapeVm.setStyle(emitted) }
        verify(exactly = 0) { shapeVm.updateSelectedStyle(any()) }
    }
}
