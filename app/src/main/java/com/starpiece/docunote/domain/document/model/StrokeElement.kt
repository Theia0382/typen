package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.body.StrokeLod
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 손글씨 스트로크 element ([PageElement] 의 sealed 자식 1/3).
 *
 * element 는 늘 메모리에 있는 **머리**(식별자 · bounds · 겹침 층 · 펜 속성)와 원본 본문의 키 [body], 저용량 상세판
 * [lod] 를 가진다. 원본 점(본문)은 문서 값 밖, 본문 저장소([com.starpiece.docunote.domain.document.body.BodyStore])가
 * [body] 키로 쥔다.
 *
 * 좌표계: [bounds] 는 Page-local EMU 절대 좌표(Page 좌상단 = `(0, 0)`). 원본 점과 LOD 점은 [origin](bounds 좌상단)
 * 기준 element-local 상대 EMU 다 — 점의 절대 위치는 [origin] 과 상대 좌표를 `Long` 으로 더한 값이다.
 * 직렬화: 이 element 는 직렬화 어노테이션을 갖지 않는다 — `.dnote` wire(`"type": "stroke"`, 점은 절대 EMU)는 Data
 * 층의 overlay 직렬화기가 쓰고 읽는다.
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
 * @property body 원본 점의 키. 기본값이 없다.
 * @property lod 원본에서 만든 저용량 상세판 — 원본이 메모리에 없을 때 화면이 대신 그린다. 기본값이 없다.
 *
 * @see PageElement
 * @see PenType
 * @see StrokeBody
 * @see <a href="/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.9.1 / §5.8</a>
 */
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Float,
    val body: StrokeBodyKey,
    val lod: StrokeLod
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

    /** 원본 · LOD 점의 기준 원점 — [bounds] 좌상단(Page-local EMU, [originOf]). */
    val origin: PointEMU get() = originOf(bounds)

    /**
     * 겹침 층 값만 바꾼 [StrokeElement] 반환 ([PageElement.withZOrder] override).
     *
     * [zOrder] 가 현재 값과 같으면 this 를 반환한다. 아니면 나머지 필드를 모두 보존한다.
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
            body = body,
            lod = lod
        )
    }

    /**
     * [bounds] 만 ([deltaX], [deltaY]) 평행 이동한 [StrokeElement] — 원본 · LOD 점은 [origin](bounds 좌상단) 기준 상대
     * 좌표라 그대로 두면 모양이 같은 채로 옮겨진다.
     *
     * [body] 키와 [lod] 인스턴스를 **그대로 옮긴다** — 원본을 다시 쓰지 않으므로 저장 레코드 바이트가 바뀌지 않고, 같은 키를
     * 가진 두 element 가 생기지 않는다(새 element 가 아니라 같은 id 의 위치 교체). 묶음 이동(올가미)이 쓰는 단일 산출점이다.
     * 이동량이 0 이면 같은 인스턴스를 돌려준다.
     *
     * @param deltaX bounds 에 더할 이동량 (EMU).
     * @param deltaY bounds 에 더할 이동량 (EMU).
     * @return bounds 만 옮긴 [StrokeElement] (이동량 0 이면 this).
     */
    fun translated(deltaX: Long, deltaY: Long): StrokeElement {
        if (deltaX == 0L && deltaY == 0L) return this
        return StrokeElement(
            id = id,
            bounds = RectEMU(
                left = bounds.left + deltaX,
                top = bounds.top + deltaY,
                right = bounds.right + deltaX,
                bottom = bounds.bottom + deltaY
            ),
            zOrder = zOrder,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            body = body,
            lod = lod
        )
    }

    companion object {

        /**
         * [bounds] 를 가진 획의 원점 — bounds 좌상단. 원본 · LOD 점은 이 원점 기준 상대 좌표다. 원점은 필드로 두지 않는다 —
         * bounds 가 정본이라 둘이 어긋날 수 없다.
         */
        fun originOf(bounds: RectEMU): PointEMU = PointEMU(bounds.left, bounds.top)

        /**
         * 절대 EMU 점 목록 + 펜 속성으로 새 획을 만든다 — element 와 그 원본 본문을 함께 돌려준다.
         *
         * # bounds 산출 정책 (I-PE1 invariant 보장)
         *
         * 점의 (x, y) min/max 로부터 [RectEMU] 를 산출하며, 단일 점 / 정지 stroke 의 경우 [RectEMU.EPSILON] 만큼의
         * padding 을 자동 적용하여 I-PE1 (width > 0 && height > 0) invariant 를 보장합니다.
         *
         * 원본 본문은 점에서 bounds 좌상단을 뺀 상대 좌표다. 원본 키는 [BodyKeys.newStroke] 로 새로 발급하고, LOD 는
         * [LodFactory.strokeLod] 로 이 자리에서 만든다. [ElementId.generate] 로 신규 ID 발급, [StackingTier.HANDWRITING]
         * 의 zOrder 값으로 손글씨 겹침 층에 배정한다.
         *
         * 호출자는 돌려받은 [NewStroke.body] 를 element 의 [StrokeElement.body] 키로 본문 저장소에 고정한 뒤 element 를
         * 문서에 넣는다.
         *
         * @param points 스트로크 점 sequence (page-local 절대 EMU 좌표 + 필압). 비어있으면 안 됩니다.
         * @param penType 펜 타입 ([PenType]).
         * @param color ARGB Int 색상.
         * @param baseWidth 기본 선 굵기 (Points 단위).
         * @return 새 element 와 그 원본 본문.
         * @throws IllegalArgumentException [points] 가 비어있거나, 점 범위가 너무 넓어 상대 좌표가 `Int` 를 넘는 경우.
         */
        fun create(
            points: List<StrokePoint>,
            penType: PenType,
            color: Int,
            baseWidth: Float
        ): NewStroke {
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

            val body = try {
                StrokeBody.fromAbsolute(points, originOf(bounds))
            } catch (e: ArithmeticException) {
                throw IllegalArgumentException("StrokeElement.create: 점 범위가 너무 넓어 상대 좌표가 Long 을 넘습니다", e)
            }
            val element = StrokeElement(
                id = ElementId.generate(),
                bounds = bounds,
                zOrder = StackingTier.HANDWRITING.zOrder,
                penType = penType,
                color = color,
                baseWidth = baseWidth,
                body = BodyKeys.newStroke(),
                lod = LodFactory.strokeLod(body)
            )
            return NewStroke(element, body)
        }
    }
}

/**
 * [StrokeElement.create] 의 결과 — 새 element 와 그 원본 본문. 본문은 element 의 [StrokeElement.body] 키로 본문 저장소에
 * 고정해야 한다.
 *
 * @property element 새 획 element.
 * @property body element 의 원본 점(상대 EMU).
 */
class NewStroke(val element: StrokeElement, val body: StrokeBody)
