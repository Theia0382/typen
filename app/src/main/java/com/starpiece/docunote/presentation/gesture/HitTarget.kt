package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.document.model.ElementId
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
 * 항상 [Element.grabbedHandle] = null (body grab) 이다.
 */
sealed interface HitTarget {

    /**
     * element(도형 / 이미지) 위 hit.
     *
     * @property elementId hit 된 element 식별자
     * @property grabbedHandle null = body grab, non-null = (선택된 element 의) handle grab
     * @property grabBase down 시점 page-local 좌표 (PageId + PointEMU)
     */
    data class Element(
        val elementId: ElementId,
        val grabbedHandle: HandlePosition?,
        val grabBase: GrabBase
    ) : HitTarget

    /** 텍스트 영역(cursor 배치 가능) 위 hit. */
    data object Text : HitTarget

    /** 빈 영역(element·텍스트 모두 miss) hit. */
    data object Empty : HitTarget
}
