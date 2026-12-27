package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.image.ImageCrop
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.layout.crop.ImageCropGeometry
import com.starpiece.typen.core.layout.model.HandlePosition

/**
 * element-고유 변환 산술 전략. [ElementTransformController] 가 공통 라이프사이클 안에서 호출.
 *
 * **element 산출 산술의 단일 권위** — [PageElement] sealed interface 는 `id` / `bounds` /
 * `zOrder` 만 노출하고 `transform` 속성을 갖지 않으며, 자식 구체 타입
 * ([com.starpiece.typen.core.document.model.ShapeElement] /
 * [com.starpiece.typen.core.document.model.ImageElement]) 은 `data class` 가 아닌 일반
 * `class` 라 auto `copy()` 가 없고 생성자도 상이합니다. 따라서 `E : PageElement` 로 bound 된
 * 제네릭 controller 는 generic 하게 element 를 재구성할 수 없으므로, move / resize / rotate
 * 산출 전부를 본 전략 구현이 책임집니다. 자식별 필드 보존(Shape = geometry / style /
 * shapeType / Image = 원본 키 / mimeType / LOD)도 각 구현이 책임집니다.
 *
 * @param E 변환 대상 element 타입 ([com.starpiece.typen.core.document.model.ShapeElement] /
 *          [com.starpiece.typen.core.document.model.ImageElement]).
 */
interface ElementRebuilder<E : PageElement> {

    /**
     * 이동(move) — offset frame-증분을 [element] 에 결합한 새 element 를 산출합니다.
     *
     * offset 합산은 additive 이므로 frame-증분을 직전 ephemeral 에 누적해도 동일 총변위 단일
     * call 과 동치입니다 (controller 의 move 흐름은 frame-증분 누적).
     *
     * @param element 직전 ephemeral element (drag-중 미리보기 base).
     * @param deltaX X 방향 frame-증분 이동량 (EMU).
     * @param deltaY Y 방향 frame-증분 이동량 (EMU).
     * @return offset 이 결합된 새 element (자식 필드 보존).
     */
    fun rebuildMoved(element: E, deltaX: Long, deltaY: Long): E

    /**
     * 크기 조절(resize) — grab 시점 [grabSnapshot] + grab 이후 누적 total-delta 로 새 element
     * 를 산출합니다.
     *
     * **grab-base total-delta**(증분 누적 아님): Image resize 는 잡은 핸들 정점만 이동시켜 bounds
     * 모서리를 재산출하고(반대편 정점 고정) `transform.scale` 을 identity 로 유지하므로(bounds 가
     * 크기 SSoT) 산술이 가법이라 곱산 drift 가 구조적으로 부재합니다. grab 시점 스냅샷을 base 로
     * 누적 total-delta 를 매 프레임 재적용하는 것은 drift 차단이 아니라 Shape resize(geometry
     * additive)와 시그니처 규약을 통일하기 위함입니다.
     *
     * @param grabSnapshot grab 시점(onDragStart) element 스냅샷 — 누적 base.
     * @param handle 드래그 중인 핸들 ([HandlePosition]).
     * @param totalDeltaX grab 이후 누적 X 변위 (EMU).
     * @param totalDeltaY grab 이후 누적 Y 변위 (EMU).
     * @return 크기 조절된 새 element (자식 필드 보존).
     */
    fun rebuildResized(grabSnapshot: E, handle: HandlePosition, totalDeltaX: Long, totalDeltaY: Long): E

    /**
     * 회전(rotate) — [element] 의 회전을 [rotationDegrees] **로 둔** 새 element 를 산출합니다(결합이 아니라 값
     * 지정). offset · scale · bounds 와 자식 필드는 그대로입니다.
     *
     * controller 는 grab 시점 element 와 grab 이후 포인터가 쓸고 간 각도로 매 프레임 결과 회전을 다시 계산해
     * 이 함수에 넘깁니다 — 스냅 · 정규화가 끝난 값이라 이 함수는 산술을 하지 않습니다.
     *
     * @param element 회전을 바꿀 element (grab 시점 스냅샷).
     * @param rotationDegrees 결과 회전 (도 단위, 시계 방향, [0, 360)).
     * @return 회전만 바뀐 새 element (자식 필드 보존).
     */
    fun rebuildRotated(element: E, rotationDegrees: Float): E

    /**
     * [element] 의 변환(offset · 회전 · scale). [PageElement] 가 `transform` 을 노출하지 않아 제네릭 controller 는 이
     * 함수로 변환을 읽습니다 — 회전([rotationDegrees])과 element 로컬 변위의 화면 변위([ElementTransform.linear])가 여기서
     * 나옵니다.
     *
     * @param element 변환을 읽을 element.
     * @return 저장된 변환.
     */
    fun transform(element: E): ElementTransform

    /**
     * [element] 의 저장 회전(도, 시계 방향) — `transform.rotation` 그대로(접지 않은 값).
     *
     * @param element 회전을 읽을 element.
     * @return 저장 회전(도).
     */
    fun rotationDegrees(element: E): Float = transform(element).rotation

    /**
     * 회전을 얹기 전 [element] 고유 축의 화면상 각도(도, 시계 방향) — 화면상 기울기 = 이 값 + 저장 회전. 회전
     * 스냅이 화면상 각도를 목표에 붙일 때 쓴다. 선 · 화살표는 그린 방향이고, 그 밖의 도형과 이미지는 0 입니다.
     *
     * @param element 고유 축을 볼 element.
     * @return 고유 축 각도(도).
     */
    fun baseAxisDegrees(element: E): Double

    /**
     * 회전/리사이즈 pivot — handle grab 역변환·회전 보정용 중심점. 도형·이미지 공히(crop 유무 무관)
     * crop rect 중심(`bounds.center`)에 `transform.offset` 을 더한 좌표를 반환합니다. crop
     * 이미지도 동일 규약이며, 무-crop 이면 crop rect 가 곧 source rect 라 자연 환원됩니다.
     *
     * @param element pivot 산출 대상 element.
     * @return pivot 좌표 (Page-local EMU).
     */
    fun rotationCenter(element: E): PointEMU

    /**
     * 화면 공간 좌표를 element 의 원본 geometry 공간으로 역변환합니다. handle grab hit-test 와 crop
     * 편집 delta 산출이 공유하는 **단일 inverse 규약**입니다 — 두 점을 각각 역변환해 차분하면 offset·
     * pivot 병진이 상쇄되어 선형부 `S⁻¹·R⁻¹` 만 남으므로 pivot 규약과 무관하게 crop delta 를 로컬
     * 공간으로 정확히 사상합니다.
     *
     * `E : PageElement` 는 `transform` 속성을 갖지 않으므로(자식 구체 타입에만 존재) controller
     * 가 generic 하게 역변환을 수행할 수 없습니다. transform 의존 산술의 단일 권위 규약에 따라
     * 본 전략 구현이 책임집니다 — 회전된 element 의 핸들 grab 을 원본 bounds 좌표계의 핸들
     * 좌표와 비교 가능하도록 환산합니다.
     *
     * 역변환 pivot 은 element 의 편집 프리뷰·committed 본체·핸들 렌더가 공유하는 transform pivot
     * 과 동일해야 핸들 마커·본체·hit 판정이 정합합니다. 도형·이미지 공히 crop rect 중심
     * (`bounds.center`)을 pivot 으로 쓰며, 무-crop 이면 crop rect 가 곧 source rect 입니다.
     *
     * @param element 역변환 기준 element.
     * @param point 역변환할 점 (Page-local EMU, 화면 공간).
     * @return 원본 geometry 공간으로 역변환된 점 (identity transform 이면 [point] 그대로).
     */
    fun inverseTransformPoint(element: E, point: PointEMU): PointEMU

    /**
     * 현재 crop 분율을 반환합니다 — crop 편집 산식(source 배치 · dirty-guard)의 base 입력.
     *
     * crop 은 이미지 전용 시각 속성이므로 이미지 rebuilder 만 실제 값(`style.crop`)을 반환하고,
     * crop 을 지원하지 않는 element(도형 등)는 null(무-crop)을 반환합니다. `E : PageElement` 는
     * `style` 속성을 갖지 않으므로 controller 가 generic 하게 접근할 수 없어 본 전략이 위임받습니다.
     *
     * @param element crop 분율 조회 대상 element.
     * @return crop 평행사변형(source 분율). crop 미설정/미지원이면 null.
     */
    fun currentCrop(element: E): ImageCrop?

    /**
     * crop 편집 rebuild — 새 crop rect [newBounds] + 새 crop 분율 [newCrop] 로 committed-form
     * element 를 재구성합니다 (crop 편집은 `bounds` 를 crop rect 로, `style.crop` 을 소스 분율로
     * 동시 재산출하므로 move/resize/rotate 재구성과 분리된 별도 경로입니다).
     *
     * crop 을 지원하지 않는 element(도형 등)에서는 호출되지 않으며(입력 라우팅이 이미지 element 의
     * crop 핸들에서만 crop 을 유발), 미지원 구현은 오사용을 조용히 흡수하지 않고 예외로 크게
     * 실패시킵니다.
     *
     * @param base crop 세션 grab 시점 스냅샷 (crop 편집 외 필드 보존의 기준).
     * @param newBounds 새 crop rect (page-local EMU) — committed-form 의 새 bounds.
     * @param newCrop 새 crop 평행사변형 (항등 접기 완료 — [ImageCropGeometry.cropFor]). null = 무-crop.
     * @return crop 이 반영된 committed-form 새 element ([base] 의 crop 외 필드 전부 보존).
     */
    fun rebuildCropped(base: E, newBounds: RectEMU, newCrop: ImageCrop?): E
}
