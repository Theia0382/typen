package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * element-고유 변환 산술 전략. [ElementTransformController] 가 공통 라이프사이클 안에서 호출.
 *
 * **element 산출 산술의 단일 권위** — [PageElement] sealed interface 는 `id` / `bounds` /
 * `zOrder` / `translatedY()` 만 노출하고 `transform` 속성을 갖지 않으며, 자식 구체 타입
 * ([com.starpiece.docunote.domain.document.model.ShapeElement] /
 * [com.starpiece.docunote.domain.document.model.ImageElement]) 은 `data class` 가 아닌 일반
 * `class` 라 auto `copy()` 가 없고 생성자도 상이합니다. 따라서 `E : PageElement` 로 bound 된
 * 제네릭 controller 는 generic 하게 element 를 재구성할 수 없으므로, move / resize / rotate
 * 산출 전부를 본 전략 구현이 책임집니다. 자식별 필드 보존(Shape = geometry / style /
 * shapeType / Image = referenceKey / mimeType)도 각 구현이 책임집니다.
 *
 * @param E 변환 대상 element 타입 ([com.starpiece.docunote.domain.document.model.ShapeElement] /
 *          [com.starpiece.docunote.domain.document.model.ImageElement]).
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
     * **grab-base total-delta**(증분 누적 아님): Image resize 는 종횡비 스케일이 fixed bounds
     * 기준으로 산출되고 [com.starpiece.docunote.domain.layout.model.ElementTransform.combine]
     * 이 scale 을 곱산하므로, frame-증분 스케일을 매 프레임 곱하면 누적 drift 가 발생합니다.
     * 이를 차단하기 위해 grab 시점 스냅샷을 base 로 누적 total-delta 를 매 프레임 재적용합니다.
     * Shape resize(geometry additive)도 동일 grab-base total-delta 시그니처로 통일합니다.
     *
     * @param grabSnapshot grab 시점(onDragStart) element 스냅샷 — 누적 base.
     * @param handle 드래그 중인 핸들 ([HandlePosition]).
     * @param totalDeltaX grab 이후 누적 X 변위 (EMU).
     * @param totalDeltaY grab 이후 누적 Y 변위 (EMU).
     * @return 크기 조절된 새 element (자식 필드 보존).
     */
    fun rebuildResized(grabSnapshot: E, handle: HandlePosition, totalDeltaX: Long, totalDeltaY: Long): E

    /**
     * 회전(rotate) — rotation frame-증분을 [element] 에 결합한 새 element 를 산출합니다.
     *
     * rotation 합산은 additive 이므로 frame-증분을 직전 ephemeral 에 누적해도 동일 총회전 단일
     * call 과 동치입니다 (controller 의 rotate 흐름은 frame-증분 누적).
     *
     * @param element 직전 ephemeral element (drag-중 미리보기 base).
     * @param angleDelta frame-증분 회전 각도 (도 단위, 시계 방향).
     * @return rotation 이 결합된 새 element (자식 필드 보존).
     */
    fun rebuildRotated(element: E, angleDelta: Float): E

    /**
     * 회전/리사이즈 pivot — handle grab 역변환·회전 보정용 중심점 (일반적으로 bounds 중심).
     *
     * @param element pivot 산출 대상 element.
     * @return pivot 좌표 (Page-local EMU).
     */
    fun rotationCenter(element: E): PointEMU

    /**
     * 화면 공간 좌표를 element 의 원본 geometry 공간으로 역변환합니다(handle grab 판정용).
     *
     * `E : PageElement` 는 `transform` 속성을 갖지 않으므로(자식 구체 타입에만 존재) controller
     * 가 generic 하게 역변환을 수행할 수 없습니다. transform 의존 산술의 단일 권위 규약에 따라
     * 본 전략 구현이 책임집니다 — 회전된 element 의 핸들 grab 을 원본 bounds 좌표계의 핸들
     * 좌표와 비교 가능하도록 환산합니다.
     *
     * @param element 역변환 기준 element.
     * @param point 역변환할 점 (Page-local EMU, 화면 공간).
     * @return 원본 geometry 공간으로 역변환된 점 (identity transform 이면 [point] 그대로).
     */
    fun inverseTransformPoint(element: E, point: PointEMU): PointEMU
}
