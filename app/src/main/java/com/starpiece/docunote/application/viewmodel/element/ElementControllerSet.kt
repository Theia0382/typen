package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * element 조작 controller 묶음 + hit 판정 단일 권위.
 *
 * 두 type-고정 [ElementTransformController] (Shape / Image) 와 도메인 `hitTestOverlay` 콜백을
 * 보유하고, 입력 레이어에 **type-무관 단일 진입점**을 제공합니다. 입력 레이어는 controller 를
 * 개별로 알 필요 없이 본 set 1개만 받습니다(입력 helper 의 VM-당-파라미터 비대칭 제거 — 한쪽
 * 누락이 구조적으로 불가능).
 *
 * # hit 단일 권위 (per-type narrowing 폐기)
 *
 * [resolve] 는 [hitTestOverlay] 콜백을 **단 1회** 호출하여 합성 순서 최상위 후보 [PageElement]
 * 1개를 받고, 그 type([ShapeElement] / [ImageElement])으로 controller 를 선택합니다. 후보
 * 술어는 [controllerFor] 가 null 이 아닌 type 이면서 그 controller 가 지금 선택 중이 아닌 element —
 * controller 가 없는 type(Stroke)은 hit 후보가 아니므로 그 아래(합성 순서상 더 낮은) 후보의 hit 를
 * 막지 않습니다. 선택 중인 element 는 [resolve] 의 후보가 아닙니다 — 그 hit 는 입력 레이어가 라이브
 * 기하(controller 의 `findHandleAt` · `containsBody`)로 먼저 판정하고, 커밋된 문서의 기하는 자르기
 * 세션처럼 커밋을 미루는 동안 라이브 기하와 갈라지기 때문입니다. controller 별 narrowing
 * hit test 를 시도하면, 예컨대 Image 가 Shape 위(더 높은 합성 순서)에 겹친 지점에서
 * ShapeController 가 hit 을 가로채(또는 영구 miss) 합성 순서 정합이 깨지므로, 본 set 1곳에
 * type 판정을 캡슐화합니다(SRP).
 *
 * # select / deselect 진입점 (VM 고유 hook 보존)
 *
 * 선택([Resolution.select]) / 전체 해제([deselectAll]) 는 [onSelectShape] / [onSelectImage] /
 * [onDeselectShape] / [onDeselectImage] 콜백을 경유합니다. Shape 의 선택은 스타일 백업, 해제는
 * 스타일 복원이라는 type-고유 hook 을 ViewModel(`selectShape` / `deselectShape`) 이 wrap 하므로,
 * controller 의 raw `select` / `deselect` 를 직접 호출하면 이 hook 이 누락됩니다. 따라서 합성
 * site 가 ViewModel 의 wrap 된 메서드를 콜백으로 주입하고, 본 set 은 그 콜백을 경유합니다(Image
 * 는 hook 이 없어 raw forward — LSP/ISP 무손상). 콜백 미주입 default 는 raw controller 메서드라
 * 콜백 없는 호출자(테스트 등)도 안전합니다.
 *
 * # 단일 선택 보장 (cross-type mutual exclusion)
 *
 * [resolve] 가 단일 [Resolution] 만 반환하고 [hitTestOverlay] 가 합성 순서 최상위 후보 1개만
 * 식별하므로 본 set 의 선택 모델은 전역 단일 선택입니다. [Resolution.select] 는 대상 type 을 선택하기 직전에
 * **반대 type 의 선택을 해제**합니다(Shape 선택 시 Image deselect, Image 선택 시 Shape deselect).
 * 이를 누락하면 두 controller 의 선택 StateFlow 가 독립적이라 Shape·Image 가 동시 선택 상태로
 * 남아 두 element 핸들이 동시에 렌더되고, handle grab 단계의 controller 우선순위가 마지막 선택과
 * 무관하게 동작하는 비결정적 UX 가 발생합니다. cross-type deselect 를 본 set 1곳에 캡슐화하여
 * 입력 레이어가 단일 선택 정합을 신경 쓰지 않도록 합니다(SRP).
 *
 * # hit 콜백 wiring
 *
 * [hitTestOverlay] = 편집 세션 조립(`rememberEditorSessionParts`)에서 `editorDependencies.layoutEngine::hitTestOverlay`
 * 를 현재 document 와 결합하여 주입한 `(PageId, PointEMU, (PageElement) -> Boolean) -> PageElement?`
 * 람다입니다. document 인자를 콜백 내부에 캡슐화하여 controller / set 의 domain 의존을 hit 콜백
 * 1개로 좁힙니다(DIP, EditorViewModel / Koin 무변경). 세 번째 인자(후보 술어)는 [resolve] 가
 * [controllerFor] 와 그 controller 의 선택 id 로 만들어 넘깁니다(선택 중인 element 제외).
 *
 * @property shapeController Shape 조작 controller (조작 라이프사이클 — 입력 레이어가 직접 호출).
 * @property imageController Image 조작 controller (조작 라이프사이클 — 입력 레이어가 직접 호출).
 * @property hitTestOverlay 도메인 hit 위임 콜백 — `(pageId, pointPageLocal, isCandidate) ->
 *           합성 순서 최상위 후보 PageElement?`. default 는 항상 null(미배선) — 합성 site 주입
 *           전 안전 no-hit.
 * @property onSelectShape Shape 선택 진입점 (ViewModel `selectShape` wrap — 스타일 백업 포함).
 *           default 는 raw `shapeController.select`.
 * @property onSelectImage Image 선택 진입점 (ViewModel `selectImage` thin forward).
 *           default 는 raw `imageController.select`.
 * @property onDeselectShape Shape 선택 해제 진입점 (ViewModel `deselectShape` wrap — 스타일 복원).
 *           default 는 raw `shapeController.deselect`.
 * @property onDeselectImage Image 선택 해제 진입점 (ViewModel `deselectImage` thin forward).
 *           default 는 raw `imageController.deselect`.
 */
class ElementControllerSet(
    val shapeController: ElementTransformController<ShapeElement>,
    val imageController: ElementTransformController<ImageElement>,
    private val hitTestOverlay:
        (pageId: PageId, point: PointEMU, isCandidate: (PageElement) -> Boolean) -> PageElement? =
        { _, _, _ -> null },
    private val onSelectShape: (ElementId) -> Unit = { shapeController.select(it) },
    private val onSelectImage: (ElementId) -> Unit = { imageController.select(it) },
    private val onDeselectShape: () -> Unit = { shapeController.deselect() },
    private val onDeselectImage: () -> Unit = { imageController.deselect() }
) {

    /**
     * hit 판정 결과 — 선택된 controller + hit element + 선택 진입 action.
     *
     * 입력 레이어는 [controller] 로 조작 라이프사이클(begin/move/resize/rotate/finish/cancel/
     * findHandleAt/requestContextMenu)을 직접 구동하고, [select] 로 선택 진입(VM 고유 hook 경유)을
     * 수행합니다.
     *
     * @property controller hit element type 에 정합하는 [ElementTransformController] (조작
     *           라이프사이클용).
     * @property element hit 된 [PageElement] (합성 순서 최상위 후보 1개).
     * @property select 선택 진입 action — 반대 type 선택 해제(cross-type 단일 선택 보장) 후 VM
     *           고유 select hook(Shape 스타일 백업 등) 경유.
     */
    class Resolution(
        val controller: ElementTransformController<out PageElement>,
        val element: PageElement,
        val select: () -> Unit
    )

    /**
     * hit 후보 판정의 type 갈래 — controller 가 있는 type(Shape / Image) 만 hit 후보로 삼는다. Stroke 는
     * controller 가 없어 후보가 아니다 — 손글씨가 그 아래 도형·이미지의 첫 선택을 가리지
     * 않도록 [resolve] 가 이 술어를 [hitTestOverlay] 에 넘긴다. [resolve] 는 여기에 "그 controller 가
     * 선택 중이 아님" 을 더한다. 새 [PageElement] 종류는 이
     * 분기에서 조작 controller 보유 여부(선택·변형 대상인지)를 정해야 컴파일된다.
     *
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    private fun controllerFor(element: PageElement): ElementTransformController<out PageElement>? =
        when (element) {
            is ShapeElement -> shapeController
            is ImageElement -> imageController
            is StrokeElement -> null
        }

    /**
     * body hit 판정 — 단일 [hitTestOverlay] 호출 + type-dispatch.
     *
     * [hitTestOverlay] 에 [controllerFor] 기반 후보 술어를 넘겨 controller 가 있는 type 이면서 선택 중이
     * 아닌 element 만 합성 순서 최상위 후보로 받으므로 cross-type 겹침이 합성 순서로 정확히 해소되고, 손글씨가
     * 그 아래 도형·이미지의 hit 를 가리지 않습니다. hit element type 으로 controller 를 선택해
     * 반환합니다(호출자는 [Resolution.select] 로 VM 고유 hook 경유 선택 진입).
     * [Resolution.select] 는 [select] 로 반대 type 의 선택을 먼저 해제하여 전역 단일 선택을 보장합니다.
     * 종류 분기는 [controllerFor](hit 후보 · controller) 와 [select](선택 진입)가 가진다 — 새 [PageElement] 종류는
     * 그 두 분기에서 정해야 컴파일됩니다.
     *
     * @param pageId hit 대상 Page 의 [PageId].
     * @param point Page-local EMU 좌표.
     * @return hit 결과([Resolution]), miss(또는 미배선)면 null.
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    fun resolve(pageId: PageId, point: PointEMU): Resolution? {
        val element = hitTestOverlay(pageId, point) { candidate ->
            // 선택 중인 element 는 후보가 아니다 — 그 hit 는 라이브 기하가 정한다(클래스 KDoc "hit 단일 권위").
            val controller = controllerFor(candidate)
            controller != null && controller.selectedId.value != candidate.id
        } ?: return null
        val controller = controllerFor(element) ?: return null
        return Resolution(controller, element) { select(element) }
    }

    /**
     * [element] 를 단일 선택한다 — 반대 type 의 선택을 먼저 해제하고 VM 고유 select hook 을 거친다(cross-type 단일 선택).
     * hit 판정의 선택 진입([Resolution.select])과 올가미 결과의 단일 선택 넘김(도형 · 이미지 하나)이 함께 쓰는 진입점이다.
     *
     * 조작 controller 가 없는 종류(획)는 아무것도 하지 않는다 — 획은 단일 선택이 없다(올가미 묶음 선택만).
     *
     * @param element 선택할 element.
     * @return 선택한 element 의 조작 controller(메뉴 요청 등 후속 호출용), 획이면 null.
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    fun select(element: PageElement): ElementTransformController<out PageElement>? = when (element) {
        is ShapeElement -> {
            onDeselectImage()
            onSelectShape(element.id)
            shapeController
        }
        is ImageElement -> {
            onDeselectShape()
            onSelectImage(element.id)
            imageController
        }
        is StrokeElement -> null
    }

    /** 두 controller 의 선택을 모두 해제 (빈영역 tap 등) — VM 고유 deselect hook 경유. */
    fun deselectAll() {
        onDeselectShape()
        onDeselectImage()
    }
}
