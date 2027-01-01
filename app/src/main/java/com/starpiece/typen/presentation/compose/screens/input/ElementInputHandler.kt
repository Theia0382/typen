package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.gesture.HitTarget
import kotlin.math.atan2
import com.starpiece.typen.document.Emu

/**
 * 도형 · 이미지 조작의 실행 — 선택, 끌기(이동 · 크기 · 회전 · 자르기), 컨텍스트 메뉴, 해제.
 *
 * 변형 산식은 [ElementTransformController] 가 갖고, 이 처리기는 화면 좌표를 옮겨 넘긴다.
 *
 * @param onSelectionChanging element 선택이 텍스트 선택을 접기 직전 — 편집형 칸의 편집을 확정한다.
 */
internal class ElementInputHandler(
    private val mapping: ScreenPageMapping,
    private val controllers: ElementControllerSet,
    private val onSelectionChanging: () -> Unit
) {
    /**
     * 잡기 — 미선택이면 먼저 선택하고 변형을 시작한다.
     *
     * @return 끌고 있는 대상. 대상 element 의 controller 를 찾지 못하면 null.
     */
    fun grab(hit: HitTarget.Element): ElementDrag? {
        onSelectionChanging()
        val controller = resolveGrabController(hit)
        if (controller == null) {
            AndroidLogger.warning(INPUT_LOG_TAG, "executeElementGrab: controller 미식별 — ${hit.elementId.raw}")
            return null
        }

        // grabBase 는 점과 페이지가 같은 좌표계의 쌍이다 — 선택된 element 를 다시 잡으면 owner 쌍, 첫 선택이면 누른 페이지 쌍(사각형
        //   안이라 두 페이지가 같다). 그래서 이 페이지 기준으로 content-global 에 올리면 오차가 없다.
        val grabBase = hit.grabBase
        val grabGlobal = mapping.contentGlobalOf(grabBase.pageId, grabBase.point)
        val band = PageBandTracker(mapping, start = mapping.pageBandOf(grabGlobal))
        controller.beginTransform()
        val rotationCenter = controller.rotationCenter()?.let { mapping.contentGlobalOf(grabBase.pageId, it) }
        return ElementDrag(mapping, controller, hit.grabbedHandle, grabGlobal, rotationCenter, band)
    }

    /** tap — 선택만 한다. 잡기와 확정을 잇지만 이동이 없어 문서는 바뀌지 않는다. */
    fun tap(hit: HitTarget.Element) {
        grab(hit)?.release()
    }

    /**
     * long-press — 선택한 뒤 컨텍스트 메뉴를 요청한다. 신호는 element id 만 싣고, 메뉴 자리는 받는 쪽이 선택된 element 의 기하에서
     * 구한다.
     */
    fun contextMenu(hit: HitTarget.Element) {
        onSelectionChanging()
        resolveGrabController(hit)?.requestContextMenu(hit.elementId)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "ElementContextMenu: ${hit.elementId.raw}")
        }
    }

    /** 선택을 모두 푼다. 커서는 움직이지 않는다. controller 의 해제를 직접 부르지 않는다 — 자르기 확정 · 스타일 복원이 빠진다. */
    fun deselectAll() = controllers.deselectAll()

    /**
     * 대상 element 의 controller.
     *
     * 핸들을 잡았거나 이미 선택된 element 면 선택된 controller 를 바로 쓴다 — 핸들 자리의 페이지 조회는 다른 element 를 가리킬 수
     * 있고, 선택을 다시 실행할 필요도 없다. 미선택 element 의 첫 선택만 [ElementControllerSet.resolve] 로 찾고 선택한다(반대 종류
     * 해제와 ViewModel 고유 처리를 거친다).
     */
    fun resolveGrabController(hit: HitTarget.Element): ElementTransformController<*>? {
        val selectedShapeId = controllers.shapeController.selectedId.value
        val selectedImageId = controllers.imageController.selectedId.value
        if (hit.grabbedHandle != null || hit.elementId == selectedShapeId || hit.elementId == selectedImageId) {
            return when (hit.elementId) {
                selectedShapeId -> controllers.shapeController
                selectedImageId -> controllers.imageController
                else -> null
            }
        }
        val resolution = controllers.resolve(hit.grabBase.pageId, hit.grabBase.point)
        resolution?.select()
        return resolution?.controller
    }
}

/**
 * element 하나를 끄는 중 — 잡은 핸들에 따라 이동 · 자르기 · 크기 · 회전을 [controller] 에 맡긴다.
 *
 * 모든 점은 content-global EMU 라 소유 페이지가 바뀌어도 그대로 쓴다.
 *
 * @param grabbedHandle null 이면 본체를 잡았다.
 * @param grabHit 잡은 지점. 크기 · 자르기 · 회전은 여기서부터의 변화로 계산한다.
 * @property rotationCenter 잡은 순간의 회전 중심. element 를 못 찾으면 null 이고, 회전하지 않는다.
 * @param band 포인터가 놓인 페이지의 추적.
 */
internal class ElementDrag(
    private val mapping: ScreenPageMapping,
    private val controller: ElementTransformController<*>,
    private val grabbedHandle: HandlePosition?,
    private val grabHit: PointEMU,
    val rotationCenter: PointEMU?,
    private val band: PageBandTracker
) : ManipulationTarget {
    /** 직전 프레임의 지점 — 이동은 프레임 사이의 차를 쌓는다. */
    private var previousHit: PointEMU = grabHit

    /**
     * 갈래의 순서가 계약이다.
     *
     * - **회전** — 잡은 뒤의 회전량(잡은 지점과 지금 지점이 회전 중심에서 이루는 각의 차)을 넘긴다. ±180° 경계를 넘으면 차가 ±360°
     *   로 꺾이지만 회전은 360° 주기라 결과가 같다.
     * - **자르기 핸들** — 크기보다 앞에 둔다. 자르기 핸들도 `grabbedHandle` 이 있어 뒤에 두면 크기 조절로 샌다. 두 지점을 그대로
     *   넘기고 역변환은 controller 가 한다.
     * - **크기** — 잡은 뒤의 누적 변화.
     * - **자르는 중 본체** — crop rect 를 옮긴다. 이동으로 새면 자르기 세션의 모드가 뒤집혀 세션이 깨지므로 이동보다 앞에 둔다.
     * - **이동** — 직전 프레임과의 차. 포인터가 다른 페이지로 넘어간 순간 소유 페이지를 옮긴다. 페이지를 옮기는 갈래는 이동뿐이다.
     *
     * 문서 밖의 지점도 그대로 넘긴다 — 페이지 변의 벽은 산식이 적용해 닿은 축만 멈춘다. 빈 문서면 건너뛴다.
     */
    override fun dragTo(pos: PointPx, rotationSnap: Boolean) {
        val curHit = mapping.contentGlobalAt(pos) ?: return
        when {
            grabbedHandle == HandlePosition.ROTATION -> rotateTo(curHit, rotationSnap)
            grabbedHandle != null && grabbedHandle.isCropHandle() -> controller.crop(grabbedHandle, grabHit, curHit)
            grabbedHandle != null -> controller.resize(grabbedHandle, curHit.x - grabHit.x, curHit.y - grabHit.y)
            controller.mode.value == ElementTransformMode.CROPPING -> controller.translateCrop(grabHit, curHit)
            else -> {
                controller.move(curHit.x - previousHit.x, curHit.y - previousHit.y)
                // 이동과 같은 프레임 안에서 옮긴다 — 다음 그리기는 옮겨진 소유 페이지로 그린다. 확정은 놓을 때다.
                band.switchedTo(curHit, controller.ephemeralOwnerPageId.value)?.let { (newOwner, delta) ->
                    controller.rebaseOwner(newOwner, delta.x, delta.y)
                }
            }
        }
        previousHit = curHit
    }

    override fun release() {
        controller.finishTransform()
    }

    override fun cancel() {
        controller.cancelTransform()
    }

    private fun rotateTo(curHit: PointEMU, rotationSnap: Boolean) {
        val center = rotationCenter ?: return
        val grabAngle = atan2((grabHit.y - center.y).value.toDouble(), (grabHit.x - center.x).value.toDouble())
        val curAngle = atan2((curHit.y - center.y).value.toDouble(), (curHit.x - center.x).value.toDouble())
        val sweepDeg = Math.toDegrees(curAngle - grabAngle)
        val rotation = controller.rotate(sweepDeg, rotationSnap)
        if (BuildConfig.DEBUG) {
            if (controller.mode.value == ElementTransformMode.CROPPING) {
                val bounds = controller.selectedElement.value?.bounds
                AndroidLogger.debug(
                    INPUT_LOG_TAG,
                    "CropRectRotate sweep=$sweepDeg snap=$rotationSnap rotation=$rotation " +
                        "cropW=${bounds?.let { it.width.value }} cropH=${bounds?.let { it.height.value }}"
                )
            } else {
                AndroidLogger.debug(INPUT_LOG_TAG, "ElementRotate sweep=$sweepDeg snap=$rotationSnap rotation=$rotation")
            }
        }
    }
}
