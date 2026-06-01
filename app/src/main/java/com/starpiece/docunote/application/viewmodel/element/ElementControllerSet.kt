package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * element 조작 controller 묶음 + hit 판정 단일 권위.
 *
 * 두 type-고정 [ElementTransformController] (Shape / Image) 와 도메인 `hitTestOverlay` 콜백을
 * 보유하고, 입력 레이어에 **type-무관 단일 진입점**을 제공합니다. 입력 레이어는 controller 를
 * 개별로 알 필요 없이 본 set 1개만 받습니다([com.starpiece.docunote] 입력 helper 의
 * VM-당-파라미터 비대칭 제거).
 *
 * # hit 단일 권위 (per-type narrowing 폐기)
 *
 * [resolve] 는 [hitTestOverlay] 콜백을 **단 1회** 호출하여 zOrder 최상위 [PageElement] 1개를
 * 받고, 그 type([ShapeElement] / [ImageElement])으로 controller 를 선택합니다. controller 별
 * narrowing hit test 를 시도하면, 예컨대 Image 가 Shape 위(높은 zOrder)에 겹친 지점에서
 * ShapeController 가 hit 을 가로채(또는 영구 miss) zOrder 정합이 깨지므로, 본 set 1곳에 type
 * 판정을 캡슐화합니다(SRP).
 *
 * # hit 콜백 wiring
 *
 * [hitTestOverlay] = EditorScreen 합성 site 에서 `editorDependencies.layoutEngine::hitTestOverlay`
 * 를 현재 document 와 결합하여 주입한 `(PageId, PointEMU) -> PageElement?` 람다입니다. document
 * 인자를 콜백 내부에 캡슐화하여 controller / set 의 domain 의존을 hit 콜백 1개로 좁힙니다(DIP,
 * EditorViewModel / Koin 무변경).
 *
 * @property shapeController Shape 조작 controller.
 * @property imageController Image 조작 controller.
 * @property hitTestOverlay 도메인 hit 위임 콜백 — `(pageId, pointPageLocal) -> 최상위 PageElement?`.
 *           default 는 항상 null(미배선) — 합성 site 주입 전 안전 no-hit.
 */
class ElementControllerSet(
    val shapeController: ElementTransformController<ShapeElement>,
    val imageController: ElementTransformController<ImageElement>,
    private val hitTestOverlay: (pageId: PageId, point: PointEMU) -> PageElement? = { _, _ -> null }
) {

    /**
     * hit 판정 결과 — 선택된 controller + hit element.
     *
     * @property controller hit element type 에 정합하는 [ElementTransformController].
     * @property element hit 된 [PageElement] (zOrder 최상위 1개).
     */
    data class Resolution(
        val controller: ElementTransformController<out PageElement>,
        val element: PageElement
    )

    /**
     * body hit 판정 — 단일 [hitTestOverlay] 호출 + type-dispatch.
     *
     * [hitTestOverlay] 가 zOrder 최상위 element 1개만 반환하므로 cross-type 겹침이 zOrder 로
     * 정확히 해소됩니다. hit element type 으로 controller 를 선택해 반환합니다(호출자는
     * `controller.select(element.id)` 로 선택 진입).
     *
     * @param pageId hit 대상 Page 의 [PageId].
     * @param point Page-local EMU 좌표.
     * @return hit 결과([Resolution]), miss(또는 미배선)면 null.
     */
    fun resolve(pageId: PageId, point: PointEMU): Resolution? {
        val element = hitTestOverlay(pageId, point) ?: return null
        return when (element) {
            is ShapeElement -> Resolution(shapeController, element)
            is ImageElement -> Resolution(imageController, element)
            else -> null
        }
    }

    /** 두 controller 의 선택을 모두 해제 (빈영역 tap 등). */
    fun deselectAll() {
        shapeController.deselect()
        imageController.deselect()
    }
}
