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
     * Y 축 평행 이동된 새 [ShapeElement] 반환 ([PageElement.translatedY] override).
     *
     * **평행 이동 대상 좌표** (Page-local 절대 EMU 좌표 보유):
     * - [bounds] 의 `top` / `bottom` 만 [deltaY] 만큼 이동.
     * - [geometry] 의 `vertices` / `controlPoints` 모든 점의 `y` 좌표를 [deltaY] 만큼 이동
     *   ([ShapeGeometry.calculateBounds] 가 vertices 로 bounds 를 산출하는 구조에서
     *   vertices 가 Page-local 절대 좌표임이 입증). [ShapeGeometry.translatedY] helper 사용.
     *
     * **bounds-geometry 동기화**: bounds 와 geometry 에 동일한 [deltaY] 를 병행 적용하므로
     * I-SE1 invariant (bounds ≈ geometry.calculateBounds()) 가 자동 보존됩니다.
     *
     * **transform 보존 근거**: [transform] ([com.starpiece.docunote.domain.layout.model.ElementTransform])
     * 은 base geometry 위에 적용되는 보조 affine 변환 (Scale → Rotate → Translate). offsetX /
     * offsetY 는 base 좌표 위 추가 이동량이므로 base geometry / bounds 가 Y 평행 이동된
     * 상태에서도 그대로 적용 가능 (transform 자체는 평행 이동 보조량을 변경하지 않음).
     *
     * **inline 필드 보존**: [id] / [zOrder] / [shapeType] / [style] / [transform] 모두 보존.
     *
     * [bounds] (RectEMU, Long) 및 [geometry] ([ShapeGeometry.translatedY] Long 시그니처)
     * 모두 Long 자연 처리.
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로.
     * @return 좌표가 평행 이동된 새 [ShapeElement] (id / zOrder / shape 속성 보존).
     */
    override fun translatedY(deltaY: Long): ShapeElement {
        // bounds / geometry 모두 Long 자연 처리.
        val translatedBounds = bounds.copy(
            top = bounds.top + deltaY,
            bottom = bounds.bottom + deltaY
        )
        val translatedGeometry = geometry.translatedY(deltaY)
        return ShapeElement(
            id = id,
            bounds = translatedBounds,
            zOrder = zOrder,
            shapeType = shapeType,
            geometry = translatedGeometry,
            style = style,
            transform = transform
        )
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
     * 모두 보존한다. [bounds]·[geometry] 자체를 옮기는 [translatedY](페이지 분할·결합의 좌표계 변환)와
     * 달리 이동의 표현이며, 조작 중 이동(application rebuilder)과 용지 변경 · 도형 그리기 확정의 페이지 안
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
}
