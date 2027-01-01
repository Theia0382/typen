package com.starpiece.typen.document.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeBodyKey
import com.starpiece.typen.document.StrokeLod
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.domain.stroke.StrokeCurveGeometry
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.StrokePointSource
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.domain.model.NewStroke

/**
 * 손글씨 스트로크 element ([PageElement] 의 sealed 자식 1/3).
 *
 * element 는 늘 메모리에 있는 **머리**(식별자 · bounds · 겹침 층 · 펜 속성)와 원본 본문의 키 [body], 저용량 상세판
 * [lod] 를 가진다. 원본 점(본문)은 문서 값 밖, 본문 저장소([com.starpiece.typen.document.BodyStore])가
 * [body] 키로 쥔다.
 *
 * 좌표계: [bounds] 는 Page-local EMU 절대 좌표(Page 좌상단 = `(0, 0)`). 원본 점과 LOD 점은 [origin](bounds 좌상단)
 * 기준 element-local 상대 EMU 다 — 점의 절대 위치는 [origin] 과 상대 좌표를 `Long` 으로 더한 값이다.
 * 직렬화: 이 element 는 직렬화 어노테이션을 갖지 않는다 — `.typen` wire(`"type": "stroke"`, 점은 절대 EMU)는 Data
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
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model spec §3.9.1 / §5.8</a>
 */
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Pt,
    val body: StrokeBodyKey,
    val lod: StrokeLod
) : PageElement {

    init {
        // I-PE1: bounds.width > 0 && bounds.height > 0
        if (bounds.width <= Emu.ZERO || bounds.height <= Emu.ZERO) {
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
    fun translated(deltaX: Emu, deltaY: Emu): StrokeElement {
        if (deltaX.value == 0L && deltaY.value == 0L) return this
        return StrokeElement(
            id = id,
            bounds = bounds.offset(deltaX, deltaY),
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
         * 원본 본문은 점에서 bounds 좌상단을 뺀 상대 좌표다. 원본 키는 [BodyKey.newStroke] 로 새로 발급하고, LOD 는
         * [ArrayStrokeLod.of] 로 이 자리에서 만든다. [ElementId.generate] 로 신규 ID 발급, [StackingTier.HANDWRITING]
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
            baseWidth: Pt
        ): NewStroke {
            require(points.isNotEmpty()) {
                "StrokeElement.create: points must not be empty"
            }

            var minX = Emu(Long.MAX_VALUE)
            var maxX = Emu(Long.MIN_VALUE)
            var minY = Emu(Long.MAX_VALUE)
            var maxY = Emu(Long.MIN_VALUE)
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
                body = BodyKey.newStroke(),
                lod = ArrayStrokeLod.of(body)
            )
            return NewStroke(element, body)
        }
    }

    /**
     * 획의 **잉크 경계**(page-local EMU) — LOD 로 그린 렌더 곡선 · 끝 캡 · 반폭이 넘지 않는 상한. element 만으로(점 범위 · LOD ·
     * 펜 종류 · 굵기) 산출해 원본 상주 여부와 무관하다(같은 element → 같은 경계). 결과는 점 범위를 반폭 상한만큼 넓힌 사각형을
     * 언제나 포함한다.
     *
     * 렌더는 점을 Catmull-Rom 곡선으로 잇고(점 범위 밖으로 휠 수 있다), 그 전에 가까운 점을 걸러내며, 필압 펜은 외곽선과 반폭보다
     * 둥근 끝 캡을 그린다([StrokeCurveGeometry]). 산식:
     *
     * - 반폭 상한 `h`([com.starpiece.typen.document.BrushProfile.maxHalfWidthEmu]), 장력 계수 `c = TENSION / 3`
     * - 펜 종류 배수 `W` — 펜 · 형광펜 1(중심선 둥근 끝 · 최대 굵기), 필압 펜 `max(1 + 2c, 1 + 2 × CAP_CONTROL_RATIO)`(외곽선 · 끝 캡).
     *   지우개는 그리지 않으므로 점 범위 + `h` 그대로
     * - 걸러내기 거리 상한 `δ` — 렌더 dpi 가 [Px.MIN_DPI] 이상일 때 px 최소 거리의 EMU 와 반폭 비례분 중 큰 값(1 %
     *   여유 — 렌더의 `Float` px 거리 반올림)
     * - 점 `i` 의 앞 이웃 집합 `F(i)` = `i` 다음 점부터 `i` 에서 `δ` 이상 떨어진 첫 점까지, 뒤 이웃 집합 `B(i)` = `i ∈ F(p)` 인 `p` —
     *   렌더가 점을 걸러내도 남은 점의 앞 · 뒤 이웃은 이 집합 안이다
     * - 곡선 상자 = 모든 LOD 점과, 내부 점마다 축별 `[Q_i − c·D(i), Q_i + c·D(i)]`(`D(i)` = F · B 의 점 짝이 그 축에서 벌어지는 최대) —
     *   Catmull-Rom 제어점이 그 구간 안이고, 곡선은 제어점 껍질 안이다
     * - 경계 = `bounds.expand(W·h)` ∪ 곡선 상자`.expand(W·h + T)` — `T` = LOD 허용 오차([ArrayStrokeLod.STROKE_TOLERANCE_EMU])
     *
     * 원본으로 그린 곡선은 산식 보장 밖이다 — LOD 는 원본 점을 직선까지의 거리로 솎아 버린 점이 만드는 돌출을 모른다. `T` 는 그
     * 몫의 여유일 뿐이다.
     *
     * @return 잉크 경계 (Page-local EMU).
     */
    internal fun strokeInkBoundsEmu(): RectEMU {
        val h = penType.profile.maxHalfWidthEmu(baseWidth)
        val c = StrokeCurveGeometry.TENSION.toDouble() / 3.0
        val widthFactor = when (penType) {
            PenType.PEN, PenType.HIGHLIGHTER -> 1.0
            PenType.PRESSURE_PEN -> max(1.0 + 2.0 * c, 1.0 + 2.0 * StrokeCurveGeometry.CAP_CONTROL_RATIO)
            PenType.ERASER -> return bounds.expand(h)
        }
        val inkMargin = Emu(ceil(widthFactor * h.value).toLong())
        val pointBounds = bounds.expand(inkMargin)
        val n = lod.size
        if (n == 0) return pointBounds

        val xs = LongArray(n) { (origin.x + lod.x(it)).value }
        val ys = LongArray(n) { (origin.y + lod.y(it)).value }
        val delta = ceil(
            1.01 * max(
                StrokeCurveGeometry.MIN_SEGMENT_DISTANCE_PX.toEmu(Px.MIN_DPI).value.toDouble(),
                StrokeCurveGeometry.HALF_WIDTH_DISTANCE_RATIO.toDouble() * h.value
            )
        )
        val deltaSquared = delta * delta

        // 앞 이웃 집합 F(i) = {i+1, …, forwardEnd[i]} — i 에서 δ 이상 떨어진 첫 점까지(없으면 마지막 점).
        val forwardEnd = IntArray(n) { i ->
            var j = i + 1
            while (j < n - 1) {
                val dx = (xs[j] - xs[i]).toDouble()
                val dy = (ys[j] - ys[i]).toDouble()
                if (dx * dx + dy * dy >= deltaSquared) break
                j++
            }
            minOf(j, n - 1)
        }
        // 뒤 이웃 집합 B(i) = {p < i : i ∈ F(p)} 의 축별 최소 · 최대.
        val backMinX = LongArray(n) { Long.MAX_VALUE }
        val backMaxX = LongArray(n) { Long.MIN_VALUE }
        val backMinY = LongArray(n) { Long.MAX_VALUE }
        val backMaxY = LongArray(n) { Long.MIN_VALUE }
        for (p in 0 until n - 1) {
            for (q in p + 1..forwardEnd[p]) {
                backMinX[q] = minOf(backMinX[q], xs[p])
                backMaxX[q] = maxOf(backMaxX[q], xs[p])
                backMinY[q] = minOf(backMinY[q], ys[p])
                backMaxY[q] = maxOf(backMaxY[q], ys[p])
            }
        }

        var left = xs.min()
        var top = ys.min()
        var right = xs.max()
        var bottom = ys.max()
        for (i in 1 until n - 1) {
            var forwardMinX = Long.MAX_VALUE
            var forwardMaxX = Long.MIN_VALUE
            var forwardMinY = Long.MAX_VALUE
            var forwardMaxY = Long.MIN_VALUE
            for (q in i + 1..forwardEnd[i]) {
                forwardMinX = minOf(forwardMinX, xs[q])
                forwardMaxX = maxOf(forwardMaxX, xs[q])
                forwardMinY = minOf(forwardMinY, ys[q])
                forwardMaxY = maxOf(forwardMaxY, ys[q])
            }
            val spreadX = max((forwardMaxX - backMinX[i]).toDouble(), (backMaxX[i] - forwardMinX).toDouble())
            val spreadY = max((forwardMaxY - backMinY[i]).toDouble(), (backMaxY[i] - forwardMinY).toDouble())
            left = minOf(left, floor(xs[i] - c * spreadX).toLong())
            right = maxOf(right, ceil(xs[i] + c * spreadX).toLong())
            top = minOf(top, floor(ys[i] - c * spreadY).toLong())
            bottom = maxOf(bottom, ceil(ys[i] + c * spreadY).toLong())
        }
        val curveBox = RectEMU(Emu(left), Emu(top), Emu(right), Emu(bottom))
        return pointBounds.union(curveBox.expand(inkMargin + ArrayStrokeLod.STROKE_TOLERANCE_EMU))
    }

    /**
     * 이 획의 점 열(page-local 절대 EMU) — 원본이 [bodies] 에 상주하면 원본, 아니면 LOD. 지우개 · 올가미 판정이 함께 쓰는 단일
     * 규칙이다(원본을 읽어 오지 않는다 — 판정은 상주 여부에 따라 원본 또는 저용량 상세판으로 한다).
     *
     * @param bodies 원본을 찾을 저장소.
     * @return 점 공급.
     */
    fun pointSource(bodies: BodyLookup): StrokePointSource =
        bodies.peek(body)?.pointSource(origin) ?: lod.pointSource(origin)
}
