package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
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
 *
 * 세 함수는 `selectedShapeElement` 단일 입력을 공유하므로 라우팅 판정 = 표시값 = builder base
 * 가 같은 snapshot 에서 파생된다 (동일-source 불변).
 */
class SelectedShapeStyleRouterTest : BaseTest() {

    /** element 고유 style — 다음-그리기 기본값과 상이한 값 (빨강 8pt). */
    private val elementStyle = ShapeStyle(
        lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f)
    )

    /** 다음-그리기 스타일 — element style 과 상이. */
    private val nextDrawStyle = ShapeStyle.DEFAULT

    /** ELLIPSE element fixture — 다음-그리기 도구 타입(RECTANGLE)과 상이한 타입. */
    private fun selectedElement(): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left = 0L, top = 0L, right = 1000L, bottom = 1000L),
        zOrder = 0,
        shapeType = ShapeType.ELLIPSE,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(0L, 0L), PointEMU(1000L, 1000L))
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
        val style = resolvePanelShapeStyle(
            selectedShapeElement = null,
            nextDrawStyle = nextDrawStyle
        )
        assertEquals(nextDrawStyle, style)
    }

    @Test
    fun `도형 선택 null 이면 패널 표시 type 은 다음-그리기 도구 타입 fallback`() {
        val type = resolvePanelShapeType(
            selectedShapeElement = null,
            nextDrawType = ShapeType.LINE
        )
        assertEquals(ShapeType.LINE, type)
    }
}
