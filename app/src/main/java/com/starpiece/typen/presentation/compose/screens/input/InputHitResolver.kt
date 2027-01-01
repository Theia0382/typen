package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.geometry.Offset
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.compose.screens.model.selectionHandleCircleCenter
import com.starpiece.typen.presentation.gesture.GrabBase
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px

/**
 * hit 판정에 쓰는 화면 px 크기 — 입력 레이어가 dp 규격을 한 번 환산해 넘긴다. 같은 [Px] 넷이라 맞바꿔도 컴파일되므로 이름으로
 * 넘긴다. 기본값을 두지 않는다 — 배선을 잊어 반경이 조용히 사라지는 것을 컴파일로 막는다.
 *
 * @property elementHandleHitRadiusPx element(도형 · 이미지) 핸들의 hit 반경 (24 dp 상당).
 * @property elementRotationHandleOffsetPx element 회전 핸들이 bounds 상단에서 떨어지는 거리 (40 dp 상당).
 * @property selectionHandleSizePx 텍스트 선택 핸들 원의 지름.
 * @property selectionHandleHitRadiusPx 텍스트 선택 핸들의 hit 반경.
 */
internal class HitMetricsPx(
    elementHandleHitRadiusPx: Float,
    elementRotationHandleOffsetPx: Float,
    selectionHandleSizePx: Float,
    selectionHandleHitRadiusPx: Float
) {
    // 입력 레이어가 Compose `Density` 로 환산한 원시 px 수를 받아 여기서 [Px] 로 담는다.
    val elementHandleHitRadiusPx: Px = Px(elementHandleHitRadiusPx)
    val elementRotationHandleOffsetPx: Px = Px(elementRotationHandleOffsetPx)
    val selectionHandleSizePx: Px = Px(selectionHandleSizePx)
    val selectionHandleHitRadiusPx: Px = Px(selectionHandleHitRadiusPx)
}

/**
 * 첫 down 이 무엇을 눌렀는지 — element · 텍스트 선택 핸들 · 올가미 묶음을 정해진 우선순위로 가른다. 부작용이 없다.
 *
 * 우선순위가 계약이라 책임별로 나누지 않고 한 곳에 둔다. 실제 선택(`select`)은 액션을 실행할 때 한다.
 *
 * @param elementControllers null(element 조작 미배선)이면 element 판정을 건너뛴다.
 * @param lasso 올가미 모드의 묶음 선택.
 * @param anchorsProvider 텍스트 선택 핸들의 기준점 — 부를 때마다 다시 읽는다. null 이면(핸들이 떠 있지 않다) 핸들 판정을 건너뛴다.
 */
internal class InputHitResolver(
    private val mapping: ScreenPageMapping,
    private val elementControllers: ElementControllerSet?,
    private val lasso: LassoSelectionController?,
    private val anchorsProvider: () -> SelectionHandleAnchors?,
    private val metrics: HitMetricsPx
) {
    /**
     * 편집 모드의 hit — 핸들 우선 → 본체 → 텍스트 순서로 판정한다.
     *
     * 1. **element 핸들** — 화면 → 페이지 변환보다 먼저, 선택된 element 의 owner page 기준 무절단 좌표([resolveSelfHandle])로
     *    [ElementTransformController.findHandleAt] 을 부른다. page-local 변환은 page 밖 좌표를 안으로 접어, owner page 밖
     *    (다른 band · 문서 주축 범위 밖 · 교차축 회색)으로 돌출한 핸들을 놓치기 때문이다. 페이지 안 핸들에서는 두 좌표가 같다
     *    (교차축은 정확, 주축은 절삭 순서 차로 수 EMU 이내). 도형 → 이미지 순서는 결과에 영향이 없다(선택은 전역에 하나).
     * 1.5. **텍스트 선택 핸들** — [resolveSelectionHandle]. tap 횟수로 건너뛰지 않는다 — 핸들 위에 떨어진 세 번째 tap 의 보호는 엔진의
     *    `PointerUp` 판정이 맡는다.
     * 2. 어느 페이지에도 닿지 않으면(문서 주축 범위 밖) [HitTarget.Empty].
     * 3. **선택된 element 의 본체** — [resolveSelfBody]. 페이지를 넘어선 돌출부도 실 기하 안이면 다시 잡힌다. 문서 밖으로 돌출한
     *    부분은 2 에서 이미 끝나 핸들만 잡힌다.
     * 4. **미선택 element 의 첫 선택** — [ElementControllerSet.resolve] 로 먼저 찾고, 찾은 경우에만 페이지 사각형 안인지 본다.
     *    사각형 밖 down 은 첫 선택을 일으키지 않는다. 이 순서라 선택이 없는 텍스트 tap 에는 owner-local 변환이 더해지지 않는다.
     * 5. element 가 아니고 선택된 element 가 있으면 [HitTarget.TextWithElementSelected] — 해제와 텍스트 처분이 둘 다 필요하다
     *    (엔진이 `Timeout` 에서 `[ElementDeselect, TextLongPress]`, `PointerUp` 에서 `Deselect` 를 낸다).
     * 6. 그 밖은 [HitTarget.Text].
     */
    fun resolveHit(pos: PointPx): HitTarget {
        if (elementControllers != null) {
            // 화면에서 늘 같은 크기로 잡히도록 화면 px 규격을 지금 배율로 EMU 화한다 — 저배율에서 커지고 고배율에서 작아진다.
            //   고배율 하한은 두지 않는다(화면 크기를 지키려면 EMU 반경이 작아지는 것이 옳다).
            val handleRadiusEmu = mapping.lengthToEmu(metrics.elementHandleHitRadiusPx)
            val rotationHandleOffsetEmu = mapping.lengthToEmu(metrics.elementRotationHandleOffsetPx)
            resolveSelfHandle(elementControllers.shapeController, pos, handleRadiusEmu, rotationHandleOffsetEmu)?.let { return it }
            resolveSelfHandle(elementControllers.imageController, pos, handleRadiusEmu, rotationHandleOffsetEmu)?.let { return it }
        }

        resolveSelectionHandle(pos)?.let { return it }

        val firstHit = mapping.pageLocalAt(pos) ?: return HitTarget.Empty

        if (elementControllers != null) {
            resolveSelfBody(elementControllers.shapeController, pos)?.let { return it }
            resolveSelfBody(elementControllers.imageController, pos)?.let { return it }

            val resolution = elementControllers.resolve(firstHit.pageId, firstHit.point)
            if (resolution != null && !mapping.isOutsidePageRect(pos, firstHit)) {
                return HitTarget.Element(resolution.element.id, null, firstHit.toGrabBase())
            }

            val hasSelection = elementControllers.shapeController.selectedElement.value != null ||
                elementControllers.imageController.selectedElement.value != null
            if (hasSelection) {
                return HitTarget.TextWithElementSelected
            }
        }

        return HitTarget.Text
    }

    /**
     * 올가미 모드의 손가락 down hit — 현재 선택만 본다(올가미 모드에는 탭 첫 선택 · 텍스트 처분이 없다).
     *
     * 1. 묶음 선택이 있고 down 이 묶음 경계(합집합 잉크 경계)를 화면 hit 반경(element 핸들 hit 반경과 같은 화면 dp 고정)만큼 넓힌
     *    사각형 안이면 [HitTarget.Bundle](소유 페이지 기준 점). 가로 한 획만 고른 묶음도 손가락으로 잡을 수 있게 넓힌다.
     * 2. 아니면 편집 모드의 hit([resolveHit]) 가운데 선택된 element(핸들 · 본체 — 올가미가 넘긴 단일 선택)만 그대로, 그 밖은
     *    [HitTarget.Empty].
     */
    fun resolveLassoModeHit(pos: PointPx): HitTarget {
        val owner = lasso?.selection?.value?.ownerPageId
        if (lasso != null && owner != null) {
            val ownerLocal = mapping.ownerLocalAt(pos, owner)
            val marginEmu = mapping.lengthToEmu(metrics.elementHandleHitRadiusPx)
            if (ownerLocal != null && lasso.contains(ownerLocal, marginEmu)) {
                return HitTarget.Bundle(GrabBase(owner, ownerLocal))
            }
        }
        val hit = resolveHit(pos)
        return if (hit is HitTarget.Element && hit.selected) hit else HitTarget.Empty
    }

    /**
     * 텍스트 선택 핸들 hit — 두 핸들의 기준점을 화면 px 로 옮겨 원 중심([selectionHandleCircleCenter])을 구하고, [pos] 와의 거리가
     * hit 반경 안인 것 중 가까운 쪽을 고른다. 화면 px 로 재므로 배율과 무관하게 같은 크기로 잡힌다. 거리가 같으면 먼저 검사한
     * [SelectionEdge.End] 다 — End 는 문서 순서의 끝이자 흔히 focus 라 뒤따르는 정렬 명령이 아무 일도 하지 않는다. owner page 를
     * 못 찾는 핸들은 건너뛴다.
     */
    private fun resolveSelectionHandle(pos: PointPx): HitTarget.SelectionHandle? {
        val anchors = anchorsProvider() ?: return null
        val downScreenPx = Offset(pos.x.value, pos.y.value)

        var bestEdge: SelectionEdge? = null
        var bestDistance = Float.MAX_VALUE
        for (edge in listOf(SelectionEdge.End, SelectionEdge.Start)) {
            val anchor = if (edge == SelectionEdge.Start) anchors.start else anchors.end
            val anchorPx = mapping.screenPxOf(anchor.pageId, anchor.point) ?: continue
            val center = selectionHandleCircleCenter(Offset(anchorPx.x.value, anchorPx.y.value), edge, metrics.selectionHandleSizePx)
            val distance = (downScreenPx - center).getDistance()
            if (distance <= metrics.selectionHandleHitRadiusPx.value && distance < bestDistance) {
                bestDistance = distance
                bestEdge = edge
            }
        }
        return bestEdge?.let { HitTarget.SelectionHandle(it) }
    }

    /**
     * 선택된 element 의 owner page 기준 무절단 down 점 — 핸들과 본체 판정이 함께 쓴다.
     *
     * owner 는 [ElementTransformController.ephemeralOwnerPageId](그리기와 같은 라이브 출처)로 정한다 — 좌표를 옮길 문서
     * ([ScreenPageMapping.documentProvider])와 owner 를 아는 곳이 나뉘어 있다(ADR-0024). `(pageId, point)` 가 같은 좌표계의
     * 쌍이라, 잡기 시작점을 content-global 로 올릴 때([InputCoordinateResolver.pageLocalToContentGlobalEMU]) 오차가 없다.
     *
     * 선택이 없거나 owner page 를 못 찾으면 null. down 이 문서 주축 범위 밖이어도 점을 낸다.
     */
    private fun resolveSelfOwnerLocal(controller: ElementTransformController<*>, pos: PointPx): GrabBase? {
        val ownerPageId = controller.ephemeralOwnerPageId.value ?: return null
        val ownerLocal = mapping.ownerLocalAt(pos, ownerPageId) ?: return null
        return GrabBase(ownerPageId, ownerLocal)
    }

    /**
     * 선택된 element 의 핸들 hit. `findHandleAt` 이 mode 로 자르기 · 크기 · 회전 핸들을 이미 고르므로 세 종류를 한 번에 본다. 문서 첫
     * 페이지 위로 돌출한 회전 핸들처럼 보이는 핸들은 문서 밖이어도 잡힌다.
     *
     * @param handleRadiusEmu 화면 규격을 지금 배율로 환산한 반경.
     * @param rotationHandleOffsetEmu 회전 핸들이 bounds 상단에서 떨어지는 거리.
     */
    private fun resolveSelfHandle(
        controller: ElementTransformController<*>,
        pos: PointPx,
        handleRadiusEmu: Emu,
        rotationHandleOffsetEmu: Emu
    ): HitTarget.Element? {
        val selectedId = controller.selectedId.value ?: return null
        val base = resolveSelfOwnerLocal(controller, pos) ?: return null
        val handle = controller.findHandleAt(base.point, handleRadiusEmu, rotationHandleOffsetEmu) ?: return null
        return HitTarget.Element(selectedId, handle, base)
    }

    /**
     * 선택된 element 의 본체 hit — 핸들과 같은 owner 기준 점을 [ElementTransformController.containsBody] 로 판정한다. 페이지로 찾는
     * 조회를 하지 않으므로, 다른 band 나 교차축 회색으로 돌출한 부분도 실 기하 안이면 잡힌다. 미선택 element 의 첫 선택은 이 함수를
     * 지나지 않는다.
     */
    private fun resolveSelfBody(controller: ElementTransformController<*>, pos: PointPx): HitTarget.Element? {
        val selectedId = controller.selectedId.value ?: return null
        val base = resolveSelfOwnerLocal(controller, pos) ?: return null
        if (!controller.containsBody(base.point)) return null
        return HitTarget.Element(selectedId, null, base, selected = true)
    }
}
