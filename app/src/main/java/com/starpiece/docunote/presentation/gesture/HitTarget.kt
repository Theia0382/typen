package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.model.HandlePosition

/**
 * down 시점 hit 판정 결과.
 *
 * 참조 투명성을 위해 식별 키와 grab base 만 보유한다. element 의 controller·select 람다는
 * 구조 비교 시 동등성을 깨뜨리므로 보유하지 않는다. 어댑터가 [Element.grabBase] 의
 * `(pageId, point)` 로 controller 를 조회·실행한다.
 *
 * [Element.grabbedHandle] 이 null 이 아닌 값은 **선택된 element 의 핸들 grab** 일 때만 가능하다.
 * 핸들 판정은 현재 선택된 element 가 있을 때만 핸들을 반환하므로, 미선택 element 위 down 은
 * 항상 [Element.grabbedHandle] = null (body grab) 이다. 선택 여부는 [Element.selected] 가 싣는다.
 */
sealed interface HitTarget {

    /**
     * element(도형 / 이미지) 위 hit.
     *
     * @property elementId hit 된 element 식별자
     * @property grabbedHandle null = body grab, non-null = (선택된 element 의) handle grab
     * @property grabBase down 시점 page-local 좌표 (PageId + PointEMU — pageId 와 point 는 같은
     *   좌표계 쌍이다: 선택 element 재-grab(핸들·본체 공통)은 owner 쌍, first-select 는 band 쌍)
     * @property selected hit 된 element 가 이미 선택돼 있었는지 — 선택된 element 의 핸들 · 본체면 `true`, 미선택 element 의
     *   첫 선택이면 `false`. 기본값은 핸들 여부다(핸들은 선택된 element 에만 있다). 손가락 펜 켬의 손가락이 판정 없이
     *   엔진 경로로 가는지([FingerPenTouch.routesToEngine])를 가른다 — 엔진의 의도 판정은 이 값을 읽지 않는다.
     * @throws IllegalArgumentException 핸들 grab 인데 [selected] 가 `false` 일 때
     */
    data class Element(
        val elementId: ElementId,
        val grabbedHandle: HandlePosition?,
        val grabBase: GrabBase,
        val selected: Boolean = grabbedHandle != null
    ) : HitTarget {
        init {
            require(grabbedHandle == null || selected) { "핸들 grab 은 선택된 element 에만 있다" }
        }
    }

    /**
     * 올가미 묶음 선택의 경계(합집합 잉크 경계를 화면 dp 여유만큼 넓힌 사각형) 안 hit — 올가미 모드의 손가락만 만든다.
     *
     * @property grabBase grab 기준점 — 묶음 소유 페이지와 그 페이지 기준 점(EMU).
     */
    data class Bundle(val grabBase: GrabBase) : HitTarget

    /** 텍스트 영역(cursor 배치 가능) 위 hit. */
    data object Text : HitTarget

    /**
     * 텍스트 영역 hit — 단, 선택된 element 가 존재하는 상태(page hit 성공 + element miss).
     * long-press 는 element 해제 뒤 텍스트 처분, tap 은 해제 + 커서 이동([GestureAction.Deselect]),
     * 이동은 pan — 처분은 엔진이 정한다(어댑터는 이 변이를 재해석하지 않는다).
     */
    data object TextWithElementSelected : HitTarget

    /** page hit 실패(문서 여백) 또는 hit 판정이 무의미한 2-finger 진입. */
    data object Empty : HitTarget

    /**
     * 텍스트 선택 핸들(잡은 끝) 위 hit.
     *
     * down 시점 핸들 중심 px 는 싣지 않는다 — grab 오프셋은 grab 시점에 기하 provider 를 재질의해
     * focus 기준점으로 계산하므로, 여기서는 어느 끝을 잡았는지 식별 키([edge])만 필요하다.
     *
     * @property edge 잡은 선택 끝
     */
    data class SelectionHandle(val edge: SelectionEdge) : HitTarget
}
