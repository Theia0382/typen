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
 * Page-First Domain Model 에서 손글씨 스트로크는 [PageElement] 자식으로 직접 정의됩니다.
 *
 * `Stroke` 클래스 (handwriting/model/Stroke.kt) 는 사용하지 않습니다. 손글씨 고유 속성
 * ([penType] / [color] / [baseWidth] / [points]) 을 본 element 의 inline 필드로 직접 보유합니다.
 *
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
 * @property zOrder 겹침 층 값(합성 1차 키, [StackingTier] 배정 — 작을수록 아래)
 * @property penType 펜 타입 (PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER)
 * @property color 펜 색상 (ARGB Int)
 * @property baseWidth 펜 기본 굵기 (Points 단위, [PenType.getDefaultWidth] 등 참고)
 * @property points 스트로크 점 sequence (EMU 좌표 + 필압 + 시각)
 *
 * @see PageElement
 * @see PenType
 * @see StrokePoint
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.9.1 / §5.8</a>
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
     * [bounds] (RectEMU, Long) 와 [points] 안 [StrokePoint] 의 `y` (Long) 모두 Long 자연
     * 산술로 [deltaY] (Long) 와 직접 결합. narrow conversion 없이 Long 자연 처리.
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로.
     * @return 좌표가 평행 이동된 새 [StrokeElement] (id / zOrder / pen 속성 / point 부속 정보 보존).
     */
    override fun translatedY(deltaY: Long): StrokeElement {
        val translatedBounds = bounds.copy(
            top = bounds.top + deltaY,
            bottom = bounds.bottom + deltaY
        )
        val translatedPoints = points.map { strokePoint ->
            strokePoint.copy(y = strokePoint.y + deltaY)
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

    /**
     * 겹침 층 값만 바꾼 [StrokeElement] 반환 ([PageElement.withZOrder] override).
     *
     * [zOrder] 가 현재 값과 같으면 this 를 반환한다. 아니면 [id] / [bounds] / [penType] /
     * [color] / [baseWidth] 를 보존하고 [points] 는 리스트 **참조를 그대로** 옮긴다.
     *
     * @param zOrder 새로 배정할 겹침 층 값.
     * @return [zOrder] 를 가진 [StrokeElement] (값이 같으면 this).
     */
    override fun withZOrder(zOrder: Int): StrokeElement {
        if (zOrder == this.zOrder) return this
        return StrokeElement(
            id = id,
            bounds = bounds,
            zOrder = zOrder,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            points = points
        )
    }

    companion object {

        /**
         * [StrokePoint] list + 펜 속성으로부터 immutable [StrokeElement] 를 산출하는 factory.
         *
         * # bounds 산출 정책 (I-PE1 invariant 보장)
         *
         * 누적된 point 의 (x, y) min/max 로부터 [RectEMU] 를 산출하며, 단일 점 / 정지 stroke
         * 의 경우 [RectEMU.EPSILON] 만큼의 padding 을 자동 적용하여 I-PE1 (width > 0 && height > 0)
         * invariant 를 보장합니다.
         *
         * [ElementId.generate] 로 신규 ID 발급, [StackingTier.HANDWRITING] 의 zOrder 값으로
         * 손글씨 겹침 층에 배정한다.
         *
         * @param points 스트로크 점 sequence (page-local EMU 좌표 + 필압). 비어있으면 안 됩니다.
         * @param penType 펜 타입 ([PenType]).
         * @param color ARGB Int 색상.
         * @param baseWidth 기본 선 굵기 (Points 단위).
         * @return 산출된 [StrokeElement].
         * @throws IllegalArgumentException [points] 가 비어있는 경우.
         */
        fun create(
            points: List<StrokePoint>,
            penType: PenType,
            color: Int,
            baseWidth: Float
        ): StrokeElement {
            require(points.isNotEmpty()) {
                "StrokeElement.create: points must not be empty"
            }

            var minX = Long.MAX_VALUE
            var maxX = Long.MIN_VALUE
            var minY = Long.MAX_VALUE
            var maxY = Long.MIN_VALUE
            for (point in points) {
                if (point.x < minX) minX = point.x
                if (point.x > maxX) maxX = point.x
                if (point.y < minY) minY = point.y
                if (point.y > maxY) maxY = point.y
            }

            val bounds = RectEMU(
                left = minX,
                top = minY,
                right = if (maxX > minX) maxX else minX + RectEMU.EPSILON,
                bottom = if (maxY > minY) maxY else minY + RectEMU.EPSILON
            )

            return StrokeElement(
                id = ElementId.generate(),
                bounds = bounds,
                zOrder = StackingTier.HANDWRITING.zOrder,
                penType = penType,
                color = color,
                baseWidth = baseWidth,
                points = points
            )
        }
    }
}
