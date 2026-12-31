package com.starpiece.typen.core.layout.crop

import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.geometry.Vec2
import com.starpiece.typen.core.document.image.ImageCrop
import com.starpiece.typen.core.layout.ConvexRegion
import com.starpiece.typen.core.layout.model.HandlePosition

/**
 * 이미지 crop geometry 산식의 단일 권위(SSoT) — 순수 Kotlin (Android 무의존).
 *
 * crop 편집은 **세 좌표공간**을 동시에 다룹니다:
 * - ① source 분율 (이미지 원본을 0..1 로 정규화) — [ImageCrop] (도메인 값 — crop rect 를 이 공간으로 옮긴 평행사변형).
 * - ② element 로컬 page-local EMU — crop rect(`bounds`) · source rect 배치([SourcePlacement]) — [RectEMU] · [Vec2].
 * - ③ bitmap 소스 픽셀 — 렌더러 (본 클래스 미관여).
 *
 * 이 인터페이스 는 ①↔② 브릿지([sourcePlacement] · [cropFor])와 crop 모드 조작의 crop rect 산식(crop 마크
 * [adjustCropRect] · crop rect 이동 [translateCropRect] · crop rect 회전 [sourceForCropRectRotation] · 회전 뒤 맞춤
 * [fitCropRect])을 전담합니다 (③ 은 이미지
 * 렌더러 담당). 산식이 여기 한 곳에 모여 있어(SRP) EMU↔분율 이중 정의를 제거합니다(DRY/SSoT).
 *
 * **경계**: crop 판정은 제스처 엔진, crop **산식은 이 인터페이스**.
 *
 * **좌표 순수성**: crop 산식은 [com.starpiece.typen.core.document.geometry.CoordinateSystem](EMU↔pixel DPI
 * 변환)을 우회하는 순수 Float/Long 연산이므로 도메인 순수성을 보존합니다.
 */
interface ImageCropGeometry {

    // ==================== source 배치 산식 (crop 평행사변형 — ImageCrop 의 4.0 표현) ====================
    //
    // crop rect = element 로컬(element transform 적용 전) 축 정렬 사각형 `bounds`. source rect = 이미지 원본 전체가 놓인
    // 사각형 — [SourcePlacement] 의 affine 이 source 분율을 element 로컬 EMU 로 보낸다. [ImageCrop] 은 crop rect 의
    // TL · TR · BL 꼭짓점이 놓인 source 분율이다. crop 모드의 조작(crop 마크 · crop rect 이동 · crop rect 회전)은 모두
    // "이미지를 화면에 둔 채 crop rect 를 바꾼다" 이므로 [sourcePlacement] → (회전이면 [sourceForCropRectRotation]) →
    // crop rect 조정 → [cropFor] 왕복 하나로 푼다.

    /**
     * crop rect [bounds] 와 [crop] 으로부터 source rect 의 element 로컬 배치를 구한다.
     *
     * crop rect 의 TL · TR · BL 이 [crop] 의 TL · TR · BL 분율에 대응하는 affine 의 역에서 얻는다. `crop == null` 이면
     * source 가 crop rect 그대로(축 정렬 배치)다. 두 오프셋이 0 이면 축 정렬 사각형 배치다.
     *
     * [crop] 의 두 변이 퇴화(넓이 0)이거나 값이 유한하지 않으면 non-throw 로 crop 없는 배치를 돌려준다 — 계약 밖 값이 로드돼
     * 들어와도 산식이 무한값을 퍼뜨리지 않게.
     *
     * @param bounds crop rect (element 로컬 page-local EMU).
     * @param crop crop 평행사변형(source 분율). null = crop 없음.
     * @return source rect 배치(element 로컬 EMU).
     */
    fun sourcePlacement(bounds: RectEMU, crop: ImageCrop?): SourcePlacement

    /**
     * crop rect [cropRect] 를 [source] 위의 crop 평행사변형(source 분율)으로 바꾼다 — [sourcePlacement] 의 역.
     *
     * crop rect 의 TL · TR · BL 을 [SourcePlacement.inverse] 로 분율화한다. 이 세 꼭짓점의 성분이 `[0, 1]` 밖으로
     * [FOLD_EPSILON] 이내만큼 나간 값(부동소수 잡음 — 90° 배수 회전 · source 끝에 붙은 crop rect)은 경계값으로 붙인다. BR 은
     * 저장하지 않고 `TR + BL − TL` 로 파생되므로 이 붙임을 받지 않는다. 순서를 바로잡지 않는다 — 꼭짓점이 방향을 담는다
     * (source 가 180° 돌면 `left = 1 · right = 0`).
     *
     * **fold**: 세 꼭짓점이 항등 (0,0) · (1,0) · (0,1) 에서 [FOLD_EPSILON] 이내일 때만 null(crop 없음)로 접는다 — 방향만 다른
     * 전체 crop(예: 180°)은 접지 않는다.
     *
     * @param cropRect crop rect (element 로컬 EMU).
     * @param source source rect 배치.
     * @return crop 평행사변형. 항등이면 null.
     */
    fun cropFor(cropRect: RectEMU, source: SourcePlacement): ImageCrop?

    /**
     * 이미지 축에 붙인 회전 뒤의 [cropFor] — crop rect 위 변 · 왼 변이 source 축에 나란해야 하는 자리에서 부동소수 잡음만큼
     * 기운 것을 정확히 나란하게 접는다.
     *
     * 이미지 축 목표는 Float 로 저장된 crop 에서 다시 구한 source 각도라 잡음이 남고, 그 각도에 붙인 결과의 crop 평행사변형은
     * 축 정렬(0° · 180° 면 두 오프셋 0, 90° · 270° 면 `left == right` · `top == bottom`)에서 그 잡음만큼 비켜 있다. 분율
     * 공간에서 TL → TR · TL → BL 변 벡터의 작은 성분이 큰 성분의 [AXIS_ALIGN_FOLD] 배 이하이면 그 성분을 0 으로 접는다(TR · BL
     * 의 그 성분을 TL 과 같게). 접는 양은 잡음 규모라 source 의 화면 자리는 EMU 반올림 수준으로만 바뀐다. 접힌 crop 을 다시
     * 잡으면 source 각도가 정확히 90° 배수라 같은 축에 다시 붙인 회전이 grab 회전과 같아진다(세션 변경 없음).
     *
     * 구 문서 비균일 scale 로 source 가 평행사변형이면 위 변만 source x축에 나란해지고 왼 변은 source y축과 각을 이룬다 —
     * 그 변은 작은 성분이 비율 안에 들지 않아 접히지 않는다.
     *
     * @param cropRect crop rect (element 로컬 EMU).
     * @param source crop rect 회전 뒤의 source rect 배치.
     * @return 접은 crop 평행사변형. 항등이면 null.
     */
    fun cropForImageAxis(cropRect: RectEMU, source: SourcePlacement): ImageCrop?

    /**
     * crop 마크 drag — grab 시점 crop rect [base] 에서 [handle] 쪽 꼭짓점 · 변을 grab-base total-delta 만큼 옮기되, 허용
     * 영역의 가장 가까운 자리에 둔다.
     *
     * 허용 영역(변위 공간): 움직이는 꼭짓점이 모두 [source] 안(분율 `[0, 1]²`) + crop rect 변 길이가 최소 크기 이상(변
     * 벡터의 분율 길이 ≥ [MIN_CROP_FRACTION]). 변 중점 핸들은 그 축 변위만, 꼭짓점 핸들은 두 축 변위를 함께 푼다. source 가
     * 축 정렬이면 영역이 축 정렬 상자라 결과가 변 · 꼭짓점마다 source 끝과 최소 크기로 축별 clamp 한 자리다(최소 크기의 EMU
     * 소수부는 반올림). 기울었으면 움직이는 꼭짓점이
     * 기운 source 변에 닿는 자리에서 멈추고(source rect 끝 포화의 일반화 — ADR-0171 · ADR-0277), 닿은 변을 따라 다른 성분은
     * 포인터를 따른다.
     *
     * 허용 영역이 비면(계약 밖으로 저장된 crop — 움직이는 꼭짓점이 이미 source 밖이고 들어올 수 없음) [base] 를 그대로 돌려준다.
     *
     * @param base grab 시점 crop rect (element 로컬 EMU).
     * @param handle drag 중인 crop 핸들 (부호로 움직이는 변 결정).
     * @param totalDx grab 이후 누적 X 변위 (element 로컬 EMU).
     * @param totalDy grab 이후 누적 Y 변위 (element 로컬 EMU).
     * @param source source rect 배치 — 움직이는 꼭짓점의 한계.
     * @return 조정된 crop rect (element 로컬 EMU).
     */
    fun adjustCropRect(
        base: RectEMU,
        handle: HandlePosition,
        totalDx: Long,
        totalDy: Long,
        source: SourcePlacement
    ): RectEMU

    /**
     * crop rect 이동 — grab 시점 crop rect [base] 를 크기 그대로 grab-base total-delta 만큼 옮기되, 허용 영역의 가장
     * 가까운 자리에 둔다.
     *
     * 허용 영역(변위 공간): 네 꼭짓점이 모두 [source] 안 ∩ [extra](호출자가 주는 추가 제약 — 페이지 안). 교집합이 비면
     * source 제약만 쓰고(페이지 안은 세션 커밋의 평행 이동이 들인다), 그것도 비면 움직이지 않는다. 가장 가까운 자리라
     * 경로와 무관하고, 닿은 변(source 변 · 페이지 변)을 따라 다른 성분은 포인터를 따른다.
     *
     * @param base grab 시점 crop rect (element 로컬 EMU).
     * @param totalDx grab 이후 누적 X 변위 (element 로컬 EMU).
     * @param totalDy grab 이후 누적 Y 변위 (element 로컬 EMU).
     * @param source source rect 배치.
     * @param extra 변위 공간의 추가 허용 영역(element 로컬 EMU 변위). null 이면 없음.
     * @return 옮긴 crop rect (element 로컬 EMU, 크기 불변).
     */
    fun translateCropRect(
        base: RectEMU,
        totalDx: Long,
        totalDy: Long,
        source: SourcePlacement,
        extra: ConvexRegion?
    ): RectEMU

    /**
     * crop rect [cropRect] 를 중심 · 종횡비 그대로 배율 k 로 바꿀 때 네 꼭짓점이 [source] 안에 드는 최대 k.
     *
     * 꼭짓점 `c + k·(±a, ±b)` 의 분율 좌표는 k 에 선형이라, 꼭짓점 · 성분마다 `0 ≤ 분율 ≤ 1` 이 주는 상한 중 최소다.
     * 분율에 행렬식을 곱한 외적 꼴(`s·|det| = ±(p − origin) × yAxis`, `t·|det| = ±xAxis × (p − origin)`)로 풀어 행렬식으로
     * 나누지 않는다 — 90° 배수 회전에서 배율이 정확값(예: 4:3 의 0.75)으로 나와, 안쪽 반올림이 1 EMU 를 더 깎지 않는다.
     * 중심이 source 안이면 0 보다 크다. 1 이상이면 지금 크기로 이미 덮인다. 크기가 0 인 crop rect 는 제약이 없어
     * [Double.POSITIVE_INFINITY], source 가 퇴화(행렬식 0)면 0.
     *
     * @param cropRect crop rect (element 로컬 EMU).
     * @param source source rect 배치.
     * @return 최대 배율 k (0 이상).
     */
    fun fitScale(cropRect: RectEMU, source: SourcePlacement): Double

    /**
     * source x축(이미지 원본 위 변 방향)의 화면 각도(도) — 화면 y 아래 좌표에서 시계 방향 양수.
     *
     * 로컬 xAxis 를 element 선형부([ElementTransform.linear] — Scale → Rotate)로 사상한 방향이라 element 회전을 포함하고,
     * 구 문서의 비균일 scale 이면 그 scale 이 바꾼 방향까지 담는다(로컬 각도에 회전을 더한 값은 scale 이 균일할 때만 같다).
     * 자르기 모드 회전의 스냅이 이미지 축(이 각도의 90° 배수)을 구할 때 쓴다 — crop rect 위 변의 화면 각도는 element
     * 회전이다.
     *
     * @param source source 배치 (element 로컬 EMU).
     * @param transform 그 배치가 놓인 element 의 변환 — 선형부만 쓴다.
     */
    fun sourceScreenAngleDegrees(source: SourcePlacement, transform: ElementTransform): Double

    /**
     * 자르기 모드에서 crop rect 를 [appliedDegrees] 만큼 돌릴 때 이미지 내용을 화면에 고정하는 element 로컬 source 배치.
     *
     * element 화면 사상은 `c + o + M · (p − c)`(`M = R(θ) · S` — 선형부 정본 [ElementTransform.linear] 의 Scale → Rotate
     * 순서, `c` = crop rect 중심)다. 회전이 `θ + δ` 로 바뀌어도 source 의 화면 위치가 같으려면 로컬 배치가
     * `c + S⁻¹ · R(−δ) · S · (L − c)` 여야 한다 — scale 이 균일하면 `R(−δ)` 이고, 구 문서의 비균일 scale 이면 전단이다.
     *
     * [appliedDegrees] 가 90° 의 정수배이면 sin · cos 를 정확값(0 · ±1)으로 쓴다 — 스냅 목표가 정확히 그 각도라, 부동소수
     * 잡음이 덮는 배율(예: 4:3 의 90° 0.75)을 0.7499… 로 만들어 [fitCropRect] 의 안쪽 반올림이 1 EMU 더 줄이는 것을 막는다.
     *
     * @param source grab 시점 source 배치 (element 로컬 EMU).
     * @param center crop rect 중심 (element 로컬 EMU — 회전 pivot).
     * @param transform grab 시점 element 변환 — scale 만 쓴다.
     * @param appliedDegrees crop rect 에 적용한 회전 각도 δ(도, 시계 방향 양수).
     * @return 화면 위치가 같은 source 배치.
     */
    fun sourceForCropRectRotation(
        source: SourcePlacement,
        center: Vec2,
        transform: ElementTransform,
        appliedDegrees: Double
    ): SourcePlacement

    /**
     * 자르기 모드 회전에서 crop rect 를 [source] 안에 맞춘 crop rect — 중심 · 종횡비 그대로, [cropRect] 크기를 넘지 않는다.
     *
     * - [fitScale] 이 1 이상이면 [cropRect] 를 그대로 돌려준다(다시 계산하지 않는다 — 홀수 폭에서 반올림이 1 EMU 를 깎아
     *   grab 크기 상한과 "같은 상태면 같은 값" 이 깨지지 않게).
     * - 1 미만이면 네 변을 `ceil(폭 · (1 − k) / 2)` · `ceil(높이 · (1 − k) / 2)` 만큼 안쪽으로 들인다 — 중심이 정확히 남고
     *   결과 폭이 `k · 폭` 이하라 source 안에 든다.
     * - 그 크기가 최소 크기(변 벡터의 분율 길이 [MIN_CROP_FRACTION])보다 작으면 최소 크기까지만 줄이고, 그 crop rect 를
     *   [translateCropRect] 로 source 안 가장 가까운 자리로 옮긴다 — crop rect 가 source 끝에 붙은 채 크게 돌릴 때만 탄다.
     *
     * @param cropRect 회전 grab 시점 crop rect (element 로컬 EMU) — 결과 크기의 상한.
     * @param source crop rect 회전 뒤의 source rect 배치(element 로컬).
     * @return source 안에 맞춘 crop rect (element 로컬 EMU).
     */
    fun fitCropRect(cropRect: RectEMU, source: SourcePlacement): RectEMU

    companion object {
        /**
         * 최소 crop rect 크기 — crop rect 변 벡터의 source 분율 길이 하한, 단일 상수 SSoT.
         *
         * crop 마크 drag([adjustCropRect])와 crop rect 회전 뒤 맞춤([fitCropRect])의 최소 크기(EMU)가 모두 이 상수에서
         * 유도됩니다 — source 가 축 정렬이면 `MIN_CROP_FRACTION × source 폭 · 높이`.
         */
        const val MIN_CROP_FRACTION: Float = 0.05f

        /**
         * '전체 crop' 판정 및 분율 경계 비교 허용 오차.
         *
         * crop rect 를 source 끝까지 넓히면 꼭짓점 분율이 정확히 0 · 1 이 되나, 부동소수 여유를 위해 ε 을 둡니다.
         * [cropFor] 가 항등(세 꼭짓점이 (0,0) · (1,0) · (0,1) ± ε)을 무-crop(null)으로 접고, `[0, 1]` 밖 ε 이내 성분을 경계로
         * 붙입니다.
         */
        const val FOLD_EPSILON: Float = 1e-4f
    }
}
