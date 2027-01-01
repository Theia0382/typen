package com.starpiece.typen.document

import kotlinx.serialization.Serializable
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.abs
import kotlin.math.round

/**
 * 요소에 적용되는 아핀 변환
 *
 * ISO/IEC 29500의 a:xfrm (CT_Transform2D)에 대응합니다.
 * 변환 순서: Scale -> Rotate -> Translate
 *
 * 불변 데이터 클래스로 설계되어 스레드 안전성을 보장합니다.
 * 변환을 결합하려면 [combine] 메서드를 사용합니다.
 *
 * Shape/Image 등 다양한 요소 타입에서 공통으로 사용하는 변환 데이터입니다.
 *
 * @property offsetX X 이동량 (EMU)
 * @property offsetY Y 이동량 (EMU)
 * @property rotation 회전 각도 (도 단위, 시계 방향)
 * @property scaleX X 스케일 (1.0 = 원본)
 * @property scaleY Y 스케일 (1.0 = 원본)
 *
 * @see com.starpiece.typen.document.model.ShapeElement
 */
@Serializable
data class ElementTransform(
    val offsetX: Emu = Emu.ZERO,
    val offsetY: Emu = Emu.ZERO,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f
) {
    /**
     * 항등 변환인지 확인 (변환 없음)
     *
     * @return 이동, 회전, 스케일 모두 기본값이면 true
     */
    fun isIdentity(): Boolean =
        offsetX.value == 0L && offsetY.value == 0L && rotation == 0f && scaleX == 1f && scaleY == 1f

    /**
     * 점에 변환 적용
     *
     * 변환 순서: Scale -> Rotate -> Translate
     * 회전과 스케일은 pivot 기준으로 적용됩니다.
     *
     * pivot은 회전/스케일의 중심점이며, 호출자는 반드시 적절한 값을 명시적으로 전달해야 합니다.
     * 일반적으로 element.bounds의 중심(centerX, centerY)을 사용합니다.
     *
     * 기본값 제거 — 호출자가 pivot을 의식적으로 결정하도록 강제.
     * 기존 `= 0L` 기본값은 원점 기준 변환을 암묵적으로 허용하여 element.bounds 중심과
     * 불일치하는 버그를 유발할 수 있었음.
     *
     * @param point 변환할 점
     * @param pivotX 회전/스케일 중심 X (EMU). element.bounds.centerX 권장
     * @param pivotY 회전/스케일 중심 Y (EMU). element.bounds.centerY 권장
     * @return 변환된 점
     */
    fun apply(point: PointEMU, pivotX: Emu, pivotY: Emu): PointEMU {
        // offsetX/Y / pivotX/Y 와 point.x/y 의 정수 EMU 로 정수 산술을 하고, 회전·스케일 산술은
        // Float · Double 경유 후 .toLong() 으로 되돌린다.
        // 1. Scale (중심 기준)
        var x = ((point.x - pivotX).value * scaleX + pivotX.value).toLong()
        var y = ((point.y - pivotY).value * scaleY + pivotY.value).toLong()

        // 2. Rotate (중심 기준)
        if (rotation != 0f) {
            val rad = Math.toRadians(rotation.toDouble())
            val cosR = cos(rad)
            val sinR = sin(rad)
            val dx = x - pivotX.value
            val dy = y - pivotY.value
            x = (dx * cosR - dy * sinR + pivotX.value).toLong()
            y = (dx * sinR + dy * cosR + pivotY.value).toLong()
        }

        // 3. Translate
        return PointEMU(Emu(x) + offsetX, Emu(y) + offsetY)
    }

    /**
     * 점에 역변환 적용
     *
     * [apply]의 역순(Translate -> Rotate -> Scale)으로 적용하여
     * 변환된 좌표를 원본 좌표계로 되돌립니다.
     *
     * 히트 테스트에서 터치 좌표를 원본 geometry 공간으로 역변환할 때 사용합니다.
     * 기존 ShapeElement.inverseTransformPoint()에서 추출하여 재사용 가능하도록 했습니다.
     *
     * @param point 역변환할 점
     * @param pivotX 회전/스케일 중심 X (EMU)
     * @param pivotY 회전/스케일 중심 Y (EMU)
     * @return 역변환된 점
     */
    fun inverseApply(point: PointEMU, pivotX: Emu, pivotY: Emu): PointEMU {
        if (isIdentity()) return point

        val cx = pivotX.value.toDouble()
        val cy = pivotY.value.toDouble()

        // 역순: 1. offset 역변환
        // point.x/y 와 offsetX/Y 의 정수 EMU 로 Long 산술 후 .toDouble().
        var invX = (point.x - offsetX).value.toDouble()
        var invY = (point.y - offsetY).value.toDouble()

        // 2. rotation 역변환 (피벗 = geometry 중심)
        if (rotation != 0f) {
            val rad = -Math.toRadians(rotation.toDouble())
            val dx = invX - cx
            val dy = invY - cy
            invX = dx * cos(rad) - dy * sin(rad) + cx
            invY = dx * sin(rad) + dy * cos(rad) + cy
        }

        // 3. scale 역변환
        if (scaleX != 1f || scaleY != 1f) {
            invX = (invX - cx) / scaleX + cx
            invY = (invY - cy) / scaleY + cy
        }

        return PointEMU(Emu(invX.toLong()), Emu(invY.toLong()))
    }

    /**
     * 바운딩 박스 중심을 pivot으로 사용하는 역변환 편의 메서드
     *
     * ShapeElement, ImageElement 등에서 터치 좌표를 원본 geometry 공간으로
     * 역변환할 때 공통적으로 bounds 중심을 pivot으로 사용합니다.
     * 이 패턴을 1줄로 호출할 수 있도록 편의 메서드를 제공합니다.
     *
     * identity 변환인 경우 역변환 없이 원본 point를 그대로 반환합니다.
     *
     * 사용 예시:
     * ```kotlin
     * // 기존 패턴 (3줄):
     * // val bounds = geometry.calculateBounds()
     * // transform.inverseApply(point, bounds.centerX, bounds.centerY)
     *
     * // 새 패턴 (1줄):
     * transform.inverseApplyWithBounds(PointEMU(x, y), bounds)
     * ```
     *
     * @param point 역변환할 점 (EMU)
     * @param bounds pivot 계산에 사용할 바운딩 박스 (EMU). 중심점을 pivot으로 사용
     * @return 역변환된 점 (EMU)
     *
     * @see inverseApply
     * @see RectEMU.centerX
     * @see RectEMU.centerY
     */
    fun inverseApplyWithBounds(point: PointEMU, bounds: RectEMU): PointEMU {
        if (isIdentity()) return point
        return inverseApply(point, bounds.centerX, bounds.centerY)
    }

    /**
     * 화면(전역) delta 를 이 변환의 **회전만** 역적용해 로컬 geometry 공간의 delta 로 되돌립니다
     * (scale·offset 무관). resize 시 화면 드래그 delta 를 비회전 로컬 좌표계로 옮겨 핸들 정점을
     * 이동할 때 사용하며, image/shape resize 가 공유하는 회전 역변환 delta 의 단일 정의입니다
     * (SSoT/DRY). scale 을 배제하는 이유는 resize 가 bounds 를 크기 SSoT 로 두고 `scale` 을 identity
     * 로 리셋하기 때문입니다(로컬 delta 는 원본 scale 이 아닌 회전만 되돌린 좌표계에서 적용). 각도는
     * `−rotation` 을 사용해 [apply] 의 순방향 회전을 역회전합니다. `rotation == 0` 이면 원본 delta 를
     * 그대로 반환합니다(무변).
     *
     * @param deltaX 화면 X delta (EMU).
     * @param deltaY 화면 Y delta (EMU).
     * @return 로컬 geometry 공간의 delta (EMU).
     */
    fun inverseRotateDelta(deltaX: Emu, deltaY: Emu): PointEMU {
        if (rotation == 0f) return PointEMU(deltaX, deltaY)
        val rad = -Math.toRadians(rotation.toDouble())
        val cosR = cos(rad)
        val sinR = sin(rad)
        return PointEMU(
            Emu((deltaX.value * cosR - deltaY.value * sinR).toLong()),
            Emu((deltaX.value * sinR + deltaY.value * cosR).toLong())
        )
    }

    /**
     * 중심-이동 보상 병진 `(M − I)·v` — 선형부 `M = R_θ · S` 만 적용한 뒤 원본 벡터를 뺀 값입니다.
     *
     * pivot = `bounds.center` 규약의 변환에서, 회전/스케일 불변점(bounds 중심)이 [v] 만큼 이동할 때
     * 가시 내용을 화면상 고정(anchor)하려면 이 반환값을 `offset` 에 더합니다. 반환은 **보상량 그 자체**
     * (`M·v` 선형부 이미지가 아니라 `(M − I)·v`)이므로, 소비자가 별도로 `−v` 를 재차 처리할 필요가
     * 없습니다.
     *
     * 이미지 crop rect 중심 이동 보상과 회전 element resize 중심-이동 보정이 동일 형식을 사용하므로,
     * 단일 정의로 수렴시켜 이중 정의·부호 오차를 차단합니다(SSoT). [apply] 의 선형부(Scale → Rotate
     * 순서)와 동형이며 offset·pivot 은 관여하지 않습니다.
     *
     * @param v 중심 이동 벡터 (EMU) — 일반적으로 `새 중심 − 옛 중심`.
     * @return 보상 병진 `(M − I)·v` (EMU).
     */
    fun linearDelta(v: PointEMU): PointEMU {
        val mv = linear(Vec2(v.x.value.toDouble(), v.y.value.toDouble()))
        // (M − I)·v = M·v − v.
        return PointEMU(Emu((mv.x - v.x.value).toLong()), Emu((mv.y - v.y.value).toLong()))
    }

    /**
     * 선형부 `M = R_θ · S` 만 적용한 벡터 — offset · pivot 무관(Scale 먼저, Rotate 나중 — [apply] 순서와 동형).
     *
     * element 로컬 변위가 화면(page-local)에서 얼마만큼의 변위가 되는지를 Double 로 낸다 — pivot 을 지키는 재구성
     * (bounds 중심 이동분을 offset 에 굽는 [compensatedForCenterShift])에서 bounds 를 [v] 만큼 옮기면 가시 내용은 `M·v`
     * 만큼 옮겨진다. [linearDelta] 가 같은 연산 순서를 쓴다.
     *
     * @param v element 로컬 변위 (EMU).
     * @return 화면(page-local) 변위 `M·v` (EMU, Double).
     */
    fun linear(v: Vec2): Vec2 {
        var x = v.x * scaleX.toDouble()
        var y = v.y * scaleY.toDouble()
        if (rotation != 0f) {
            val rad = Math.toRadians(rotation.toDouble())
            val cosR = cos(rad)
            val sinR = sin(rad)
            val rx = x * cosR - y * sinR
            val ry = x * sinR + y * cosR
            x = rx
            y = ry
        }
        return Vec2(x, y)
    }

    /**
     * 중심-이동 보상이 반영된 변환 — pivot(`bounds.center`) 규약의 변환에서 회전/스케일 불변점이
     * [oldCenter]→[newCenter] 로 이동할 때 가시 내용을 화면상 고정(anchor)하기 위해, 보상 병진
     * `(M − I)·(newCenter − oldCenter)` 를 [offset] 에 더한 새 변환을 반환합니다.
     *
     * 이미지 resize 회전보정 · 이미지 crop rect 중심 이동 baking · 도형 resize 회전보정이 모두
     * 동일 orchestration(중심차 → [linearDelta] → offset 가산)을 공유하므로 단일 경로로 수렴시켜
     * 이중 정의를 차단합니다(SSoT). 보상량이 0(중심 불변 또는 선형부 항등)이면 원본 변환을 그대로
     * 반환합니다(무회귀).
     *
     * @param oldCenter 이동 전 중심 (EMU).
     * @param newCenter 이동 후 중심 (EMU).
     * @return 보상 병진이 offset 에 baking 된 변환. 보상 0 이면 [this].
     */
    fun compensatedForCenterShift(oldCenter: PointEMU, newCenter: PointEMU): ElementTransform {
        val comp = linearDelta(PointEMU(newCenter.x - oldCenter.x, newCenter.y - oldCenter.y))
        return if (comp.x != Emu.ZERO || comp.y != Emu.ZERO) {
            copy(offsetX = offsetX + comp.x, offsetY = offsetY + comp.y)
        } else {
            this
        }
    }

    /**
     * 두 변환 결합
     *
     * 이동량은 합산, 회전은 합산, 스케일은 곱산합니다.
     *
     * @param other 결합할 다른 변환
     * @return 결합된 새 ElementTransform
     */
    fun combine(other: ElementTransform): ElementTransform = ElementTransform(
        offsetX = offsetX + other.offsetX,
        offsetY = offsetY + other.offsetY,
        rotation = rotation + other.rotation,
        scaleX = scaleX * other.scaleX,
        scaleY = scaleY * other.scaleY
    )

    /**
     * [bounds] 4꼭짓점에 이 변환을 적용한 결과를 **둘레 순서**
     * (topLeft → topRight → bottomRight → bottomLeft)로 반환합니다.
     *
     * pivot 은 [bounds] 의 중심([RectEMU.centerX]/[RectEMU.centerY]) — [apply] 의 pivot 규약과
     * 동일하며, Canvas 렌더링에서 회전/스케일의 pivot 으로 같은 중심을 쓰는
     * `CanvasTransformHelper.withElementTransform`
     * 과도 일치합니다.
     *
     * 꼭짓점 변환의 **단일 소유 지점**입니다 — 축 정렬 경계 상자가 필요하면 [transformedAabb]
     * 를, 회전 사각형(quad) 자체가 필요하면(예: 이미지 표시 윤곽) 이 함수를 직접 씁니다. 둘레
     * 순서가 아니면 그 점들을 잇는 path 가 자기 교차하므로, 소비자는 반환 순서를 재배열하지
     * 않고 그대로 사용해야 합니다.
     *
     * @param bounds 변환 전 바운딩 박스 (Page-local EMU). 회전/스케일 pivot 은 이 중심.
     * @return 변환된 4꼭짓점, 둘레 순서(topLeft → topRight → bottomRight → bottomLeft).
     */
    fun transformedCorners(bounds: RectEMU): List<PointEMU> {
        val pivotX = bounds.centerX
        val pivotY = bounds.centerY
        return listOf(bounds.topLeft, bounds.topRight, bounds.bottomRight, bounds.bottomLeft)
            .map { apply(it, pivotX, pivotY) }
    }

    /**
     * [bounds] 에 이 변환을 적용한 뒤의 **축 정렬 경계 상자**(AABB) — [transformedCorners] 4점의
     * min/max 입니다.
     *
     * 두 번째 산식이 아니라 [transformedCorners] 를 유일한 재료로 삼는 파생값입니다 — min/max
     * 는 점 순서에 무관하므로 [transformedCorners] 의 둘레 순서를 그대로 넘겨도 결과가 바뀌지
     * 않습니다. min/max 로 구성하므로 `left ≤ right`·`top ≤ bottom` 이 항상 성립해 [RectEMU]
     * 의 좌표 순서 불변식을 별도 검사 없이 만족합니다(빈 rect·역전 rect 가 구조적으로 발생하지
     * 않음).
     *
     * element 가 화면에 실제로 보이는 표시 rect 의 SSoT 재료이며(종류 dispatch 는
     * [com.starpiece.typen.document.model.PageElement.displayBoundsEmu] 가 소유), 선택 메뉴
     * anchor·되돌림 강조 밴드·뷰포트 착지가 모두 이 함수를 통해서만 회전/스케일이 반영된 경계를
     * 얻습니다.
     *
     * @param bounds 변환 전 바운딩 박스 (Page-local EMU).
     * @return 변환된 축 정렬 경계 상자 (Page-local EMU).
     */
    fun transformedAabb(bounds: RectEMU): RectEMU {
        val corners = transformedCorners(bounds)
        return RectEMU(
            left = Emu(corners.minOf { it.x.value }),
            top = Emu(corners.minOf { it.y.value }),
            right = Emu(corners.maxOf { it.x.value }),
            bottom = Emu(corners.maxOf { it.y.value })
        )
    }

    companion object {
        /** 항등 변환 (변환 없음) */
        val IDENTITY = ElementTransform()

        // ── 회전 스냅 — 회전 조작 중 화면상 각도를 0 · 90 · 180 · 270° 에 붙이는 산식과 [0, 360) 정규화 (정본) ──

        /** 스냅 목표 간격(도) — 목표는 이 값의 배수(0 · 90 · 180 · 270). */
        const val SNAP_STEP_DEGREES: Double = 90.0

        /** 목표와의 차가 이 값(도) 이하이면 목표에 붙는다(경계 포함). */
        const val SNAP_TOLERANCE_DEGREES: Double = 5.0

        /**
         * 저장 회전 [rotationDegrees] 에 고유 축 [baseAxisDegrees] 를 더한 화면상 각도가 가까운 목표와 허용각 이하로
         * 떨어져 있으면 화면상 각도가 그 목표가 되는 저장 회전(목표 − 고유 축)을, 아니면 [rotationDegrees] 를 그대로
         * 돌려준다.
         *
         * 결과를 [0, 360) 으로 접지 않는다 — 접기는 [normalizeRotation] 의 일이다. 그래서 음수 · 360 이상 입력도 그대로 받고,
         * 목표 0° 에 붙은 결과는 `−0.0` 일 수 있다(부호는 [normalizeRotation] 가 흡수한다). 붙지 않은 경우 합성한 각도에서
         * 고유 축을 다시 빼지 않고 입력을 그대로 돌려줘, 스냅 없는 회전에 부동소수 반올림이 끼지 않는다.
         *
         * @param rotationDegrees 스냅 전 저장 회전(도).
         * @param baseAxisDegrees 회전을 얹기 전 element 고유 축의 화면상 각도(도) — 선 · 화살표는 그린 방향, 그 밖은 0.
         *   화면 축이 아닌 축(화면 각도 φ)의 90° 배수에 붙이려면 −φ 를 넘긴다 — 자르기 모드 회전은 이미지 축에 붙이려고 이미지
         *   위 변 화면 각도의 음수를 넘긴다.
         * @return 스냅을 적용한 저장 회전(도, 정규화 없음).
         */
        fun snappedRotation(rotationDegrees: Double, baseAxisDegrees: Double): Double {
            val visual = rotationDegrees + baseAxisDegrees
            val target = round(visual / SNAP_STEP_DEGREES) * SNAP_STEP_DEGREES
            return if (abs(visual - target) <= SNAP_TOLERANCE_DEGREES) target - baseAxisDegrees else rotationDegrees
        }

        /**
         * [degrees] 를 [0, 360) 의 Float 로 접는다 — 회전 조작 결과의 저장 값.
         *
         * Float 로 내리며 360 에 닿는 반올림(예: `−1e−12`)은 0 으로 접고, `−0` 은 `+0` 으로 바꾼다. `ElementTransform`
         * 은 data class 라 `rotation` 의 −0f 와 0f 를 다르게 비교하므로, 같은 각도가 언제나 같은 Float 로 저장되게 한다.
         *
         * @param degrees 접을 각도(도) — 범위 제한 없음.
         * @return [0, 360) 의 각도(도). `−0f` 는 나오지 않는다.
         */
        fun normalizeRotation(degrees: Double): Float {
            var folded = degrees % 360.0
            if (folded < 0.0) folded += 360.0
            val single = folded.toFloat()
            return if (single >= 360f) 0f else single + 0f
        }
    }
}
