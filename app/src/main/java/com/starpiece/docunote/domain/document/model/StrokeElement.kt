package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 손글씨 스트로크 element ([PageElement] 의 sealed 자식 1/3).
 *
 * Page-First Domain Model v2 에서 손글씨 스트로크는 [PageElement] 자식으로 직접 정의됩니다.
 *
 * **D4 결정** (Planning §결정 매트릭스): v1 의 `Stroke` 클래스 (handwriting/model/Stroke.kt) 는
 * 본 이슈 범위에서 폐기됩니다. v2 에서는 손글씨 고유 속성 ([penType] / [color] / [baseWidth] /
 * [points]) 을 본 element 의 inline 필드로 직접 보유합니다.
 *
 * Stroke 클래스 자체의 폐기는 Stage 8 (v1 폐기) 에서 수행됩니다. 본 Stage 에서는
 * Stroke 클래스를 import 하지 않고, [PenType] / [StrokePoint] 만 재사용합니다.
 *
 * 좌표계: 모든 좌표는 Page-local EMU. [bounds] 는 Page 좌상단 = `(0, 0)` 기준 절대 좌표.
 * 직렬화: `@SerialName("stroke")` 으로 [PageElement] sealed polymorphism discriminator 부여.
 *
 * **invariant**:
 * - **I-PE1** ([PageElement] 공통): `bounds.width > 0 && bounds.height > 0` —
 *   init 블록에서 검증, 위반 시 [DomainInvariantViolation] throw.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일)
 * @property bounds Page-local EMU 바운딩 박스
 * @property zOrder 같은 Page overlay 안 렌더 순서 (작을수록 아래)
 * @property penType 펜 타입 (PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER)
 * @property color 펜 색상 (ARGB Int)
 * @property baseWidth 펜 기본 굵기 (Points 단위, [PenType.getDefaultWidth] 등 참고)
 * @property points 스트로크 점 sequence (EMU 좌표 + 필압 + 시각)
 *
 * @see PageElement
 * @see PenType
 * @see StrokePoint
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.9.1 / §5.8</a>
 */
@Serializable
@SerialName("stroke")
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Float,
    val points: List<StrokePoint>
) : PageElement {

    init {
        // I-PE1: bounds.width > 0 && bounds.height > 0
        if (bounds.width <= 0 || bounds.height <= 0) {
            throw DomainInvariantViolation(
                message = "StrokeElement.bounds must have positive width and height " +
                        "(got width=${bounds.width}, height=${bounds.height})",
                invariantId = "I-PE1"
            )
        }
    }

    /**
     * Y 축 평행 이동된 새 [StrokeElement] 반환 ([PageElement.translatedY] override).
     *
     * **평행 이동 대상 좌표** (Page-local 절대 EMU 좌표 보유):
     * - [bounds] 의 `top` / `bottom` 만 [deltaY] 만큼 이동 (`left` / `right` 는 X 좌표이므로 보존).
     * - [points] 안 모든 [StrokePoint] 의 `y` 좌표를 [deltaY] 만큼 이동
     *   ([StrokePoint] 는 렌더링 단계에서 `CoordinateSystem.emuToPixel(point.y, dpi)` 로
     *   직접 변환되는 Page-local 절대 좌표 — bounds 와 동일 좌표계).
     *
     * **inline 필드 보존**: [id] / [zOrder] / [penType] / [color] / [baseWidth] 모두 보존.
     * [points] 리스트의 size / 각 [StrokePoint] 의 `pressure` / `timestamp` 도 보존.
     *
     * **타입 변환** (DOCUNOTE-163 Phase 1 Stage 3, D9 = A 정합):
     * [bounds] (RectEMU, Long) 의 산술은 Long 자연 처리. [points] 안 [StrokePoint] 의 `x` /
     * `y` 는 Int 시그니처이므로 (Phase 2/3 영역에서 후속 격상 예정) `deltaY.toInt()` narrow
     * conversion 영역만 유지한다. 단일 페이지 내 deltaY 는 Int 안전 영역
     * (PermanentPage height 최댓값 << Int.MAX_VALUE).
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로.
     * @return 좌표가 평행 이동된 새 [StrokeElement] (id / zOrder / pen 속성 / point 부속 정보 보존).
     */
    override fun translatedY(deltaY: Long): StrokeElement {
        // DOCUNOTE-163 Phase 1 Stage 3 (D9=A 정합): bounds 산술은 Long 자연 처리.
        val translatedBounds = bounds.copy(
            top = bounds.top + deltaY,
            bottom = bounds.bottom + deltaY
        )
        // NOTE: StrokePoint.x/y(Int) — Phase 2/3 영역에서 격상 예정. 현 Stage 영역은 Int narrow 유지.
        val deltaYInt: Int = deltaY.toInt()
        val translatedPoints = points.map { strokePoint ->
            strokePoint.copy(y = strokePoint.y + deltaYInt)
        }
        return StrokeElement(
            id = id,
            bounds = translatedBounds,
            zOrder = zOrder,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            points = translatedPoints
        )
    }
}
