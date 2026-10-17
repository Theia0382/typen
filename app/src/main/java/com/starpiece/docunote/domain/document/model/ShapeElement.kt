package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineInkExtent
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.atan2

/**
 * 도형 element ([PageElement] 의 sealed 자식 2/3).
 *
 * Page-First Domain Model 의 `ShapeElement: PageElement` sealed 자식입니다.
 *
 * **구조**:
 * - 부모 sealed: [PageElement]
 * - 단방향 트리 (양방향 부모 참조 없음)
 * - `bounds` 는 `val` (immutable, [PageElement] 공통)
 * - `id` 타입: [ElementId]
 * - 선택/핸들 책임은 Application/Presentation 으로 분리 (모델은 데이터만 보유)
 *
 * **inline 필드**: [shapeType] / [geometry] / [style] / [transform] 4 필드를 보유한다.
 * 좌표계는 모두 Page-local EMU.
 *
 * 직렬화: 도형은 자기 serializer 그대로 쓴다. `document.json` 의 overlay 갈래 이름 `"shape"` 은 Data 의 overlay
 * 직렬화기가 붙인다(`@SerialName("shape")` 은 그 이름과 같은 값을 적어 둔 것).
 *
 * **SSoT 정책**:
 * - [geometry] (꼭짓점 / 제어점) 가 도형의 **단일 진실 공급원 (SSoT)**.
 * - [bounds] 는 [geometry] 에서 파생된 캐시 값 (`geometry.calculateBounds()` + epsilon padding).
 * - wire format (.dnote) 에는 두 필드 모두 저장 (역직렬화 호환).
 * - invariant **I-SE1** 이 bounds-geometry 정합을 보호.
 *
 * **invariant**:
 * - **I-PE1** ([PageElement] 공통): `bounds.width > 0 && bounds.height > 0` —
 *   init 블록에서 검증, 위반 시 [DomainInvariantViolation] throw.
 * - **I-SE1**: `bounds ≈ geometry.calculateBounds()` —
 *   bounds 의 각 값 (left/top/right/bottom) 이 geometry.calculateBounds() 의
 *   대응 값과 [RectEMU.EPSILON] 이내여야 함. 위반 시 [DomainInvariantViolation] throw.
 *
 *
 * @property id element 식별자 ([ElementId], Document 안 유일)
 * @property bounds Page-local EMU 바운딩 박스 — [geometry] 에서 파생된 캐시 값.
 *                  [geometry].calculateBounds() 와 정합 (I-SE1 invariant, epsilon [RectEMU.EPSILON] 허용).
 * @property zOrder 겹침 층 값(합성 1차 키, [StackingTier] 배정 — 작을수록 아래)
 * @property shapeType 도형 타입 (LINE / RECTANGLE / ELLIPSE / POLYGON / ARROW / TEXT_BOX)
 * @property geometry 꼭짓점 / 제어점 (EMU 좌표) — 도형의 **SSoT**.
 *                    [bounds] 는 본 필드에서 파생.
 * @property style 선 스타일 + 채우기 스타일
 * @property transform 변환 정보 (이동, 회전, 스케일)
 *
 * @see PageElement
 * @see ShapeType
 * @see ShapeGeometry
 * @see ShapeStyle
 * @see ElementTransform
 * @see RectEMU.EPSILON
 * @see <a href="/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.9.2 / §5.8</a>
 */
@Serializable
@SerialName("shape")
class ShapeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val shapeType: ShapeType,
    val geometry: ShapeGeometry,
    val style: ShapeStyle = ShapeStyle.DEFAULT,
    val transform: ElementTransform = ElementTransform.IDENTITY
) : PageElement {

    init {
        // I-PE1: bounds.width > 0 && bounds.height > 0
        if (bounds.width <= 0 || bounds.height <= 0) {
            throw DomainInvariantViolation(
                message = "ShapeElement.bounds must have positive width and height " +
                        "(got width=${bounds.width}, height=${bounds.height})",
                invariantId = "I-PE1"
            )
        }

        // I-SE1: bounds ≈ geometry.calculateBounds() (epsilon 허용).
        // geometry 가 도형의 SSoT 이므로, bounds 는 geometry.calculateBounds() 와
        // RectEMU.EPSILON (1 EMU) 이내로 정합해야 한다.
        val geometryBounds = geometry.calculateBounds()
        val epsilon = RectEMU.EPSILON
        if (!(withinEpsilon(bounds.left, geometryBounds.left, epsilon) &&
                    withinEpsilon(bounds.top, geometryBounds.top, epsilon) &&
                    withinEpsilon(bounds.right, geometryBounds.right, epsilon) &&
                    withinEpsilon(bounds.bottom, geometryBounds.bottom, epsilon))
        ) {
            throw DomainInvariantViolation(
                message = "ShapeElement.bounds must match geometry.calculateBounds() " +
                        "within epsilon $epsilon EMU " +
                        "(bounds=$bounds, geometryBounds=$geometryBounds)",
                invariantId = "I-SE1"
            )
        }
    }

    companion object {
        /**
         * I-SE1 epsilon 비교 (bounds 와 geometry.calculateBounds() 정합 검증).
         *
         * @param actual bounds 필드 값
         * @param expected geometry.calculateBounds() 필드 값
         * @param epsilon 허용 오차 (EMU)
         * @return 오차 범위 내이면 true
         */
        private fun withinEpsilon(actual: Long, expected: Long, epsilon: Long): Boolean =
            kotlin.math.abs(actual - expected) <= epsilon
    }

    /**
     * 겹침 층 값만 바꾼 [ShapeElement] 반환 ([PageElement.withZOrder] override).
     *
     * [zOrder] 가 현재 값과 같으면 this 를 반환한다. 아니면 [id] / [bounds] / [shapeType] /
     * [geometry] / [style] / [transform] 을 모두 보존한다.
     *
     * @param zOrder 새로 배정할 겹침 층 값.
     * @return [zOrder] 를 가진 [ShapeElement] (값이 같으면 this).
     */
    override fun withZOrder(zOrder: Int): ShapeElement {
        if (zOrder == this.zOrder) return this
        return ShapeElement(
            id = id,
            bounds = bounds,
            zOrder = zOrder,
            shapeType = shapeType,
            geometry = geometry,
            style = style,
            transform = transform
        )
    }

    /**
     * 이동량 ([deltaX], [deltaY]) 을 [transform] 의 offset 에 더한 [ShapeElement] 반환 — 이동의 표현.
     *
     * [bounds]·[geometry] 는 그대로 두고 [transform] offset 에만 누적한다. offset 은 스케일·회전 뒤에
     * 더해지므로 표시 rect([displayBoundsEmu])가 정확히 ([deltaX], [deltaY]) 만큼 옮겨진다. 나머지 필드는
     * 모두 보존한다. 조작 중 이동(application rebuilder)과 용지 변경 · 도형 그리기 확정의 페이지 안
     * 밀어 넣기([translatedIntoPage])가 함께 쓰는 단일 산출점이다.
     *
     * @param deltaX offset X 에 더할 이동량 (EMU).
     * @param deltaY offset Y 에 더할 이동량 (EMU).
     * @return offset 이 이동된 새 [ShapeElement].
     */
    fun translated(deltaX: Long, deltaY: Long): ShapeElement = ShapeElement(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        shapeType = shapeType,
        geometry = geometry,
        style = style,
        transform = transform.combine(ElementTransform(offsetX = deltaX, offsetY = deltaY))
    )

    /**
     * 외곽선 잉크가 표시 rect([displayBoundsEmu]) 밖으로 나가는 축 방향 최대 돌출량 (EMU) — 잉크 경계
     * ([inkBoundsEmu])의 확장 폭.
     *
     * 산식은 [LineInkExtent.shapeOutsetEmu] 가 소유한다 — 종류([shapeType])·base 정점([geometry])·선 스타일
     * 과 레거시 배율(`max(|scaleX|, |scaleY|)`)을 넘긴다.
     */
    fun inkOutsetEmu(): Long = LineInkExtent.shapeOutsetEmu(
        shapeType = shapeType,
        vertices = geometry.vertices,
        line = style.lineStyle,
        scale = maxOf(abs(transform.scaleX), abs(transform.scaleY))
    )

    /**
     * 회전을 얹기 전 도형 고유 축의 화면상 각도(도, 시계 방향) — 화면상 기울기 = 이 값 + `transform.rotation`.
     *
     * 선([ShapeType.LINE]) · 화살표([ShapeType.ARROW])는 base 정점 0 → 1 방향이다 — 그린 방향 그대로 정점에 담기므로
     * `rotation` 이 0 이어도 화면에서 기울어 있다. `transform` 의 scale 을 반영한다([ElementTransform.apply] 는 Scale
     * 뒤 Rotate 라, 비균일 scale 이 남은 선은 정점 방향과 화면 방향이 다르다). 길이 0 선(과 정점이 둘 미만인 선)은
     * 방향이 없어 0 이다. 그 밖의 종류는 고유 축이 없거나(다각형) `rotation` 이 곧 화면상 기울기라(사각형 · 타원 ·
     * 텍스트 상자) 0 이다.
     *
     * 로컬 좌표는 Y 가 아래로 자라고 [ElementTransform.apply] 의 회전은 화면에서 시계 방향이 양수라, `atan2(dy, dx)`
     * 의 부호가 `rotation` 과 같다.
     *
     * @return 고유 축 각도(도, [−180, 180] — 음수 scaleY 가 수평 정점 차를 `−0.0` 으로 만들면 왼쪽 방향은 −180).
     */
    fun baseAxisDegrees(): Double = when (shapeType) {
        ShapeType.LINE, ShapeType.ARROW -> {
            val start = geometry.vertices.getOrNull(0)
            val end = geometry.vertices.getOrNull(1)
            if (start == null || end == null) {
                0.0
            } else {
                val dx = (end.x - start.x) * transform.scaleX.toDouble()
                val dy = (end.y - start.y) * transform.scaleY.toDouble()
                if (dx == 0.0 && dy == 0.0) 0.0 else Math.toDegrees(atan2(dy, dx))
            }
        }
        ShapeType.RECTANGLE, ShapeType.ELLIPSE, ShapeType.POLYGON, ShapeType.TEXT_BOX -> 0.0
    }
}
