package com.starpiece.typen.core.layout

import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.model.PageElement

/**
 * 용지 변경 · 도형 그리기 확정이 element 를 페이지 안으로 들이는 연산.
 *
 * 편집 엔진의 용지 변경 명령과 도형 그리기 확정이 DI 로 받는다. 산식은 [ElementPagePlacement.translationInto] 다.
 */
interface ElementPageTranslation {

    /**
     * 잉크 경계([PageElement.inkBoundsEmu])를 [page] 사각형 안으로 축별 평행 이동한 element — 용지 크기·방향
     * 변경이 페이지 밖에 놓이게 된 도형·이미지를 같은 명령 안에서 페이지 안으로 들일 때, 그리고 도형 그리기
     * 확정이 시작점 쪽 잉크가 페이지 밖인 도형을 페이지 안으로 들여 추가할 때 쓴다.
     *
     * - [ShapeElement] / [ImageElement] — [ElementPagePlacement.translationInto] 만큼 [ShapeElement.translated]
     *   / [ImageElement.translated] 로 옮긴다. 이미 들어 있으면(이동량 0) **같은 인스턴스**를 돌려준다 —
     *   되돌림 지점 산출이 인스턴스 동일성으로 변경을 가리므로 불필요한 재생성을 하지 않는다.
     * - [StrokeElement] — 옮기지 않는다(같은 인스턴스). 손글씨는 페이지 밖으로 이어 그리는 것이 허용된
     *   element 이고, 획을 옮기면 필기한 자리의 의미가 사라진다.
     *
     * 종류별 처분은 구현([DefaultElementPageTranslation])의 망라 `when` 이 정한다.
     *
     * @param element 옮길 element.
     * @param page 새 페이지 사각형 (page-local EMU).
     * @return 페이지 안으로 옮긴 element (옮길 필요가 없으면 [element]).
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    fun translatedIntoPage(element: PageElement, page: RectEMU): PageElement
}
