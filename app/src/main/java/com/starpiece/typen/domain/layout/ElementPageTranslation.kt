package com.starpiece.typen.domain.layout

import com.starpiece.typen.domain.document.model.ImageElement
import com.starpiece.typen.domain.document.model.PageElement
import com.starpiece.typen.domain.document.model.ShapeElement
import com.starpiece.typen.domain.document.model.StrokeElement
import com.starpiece.typen.domain.document.model.inkBoundsEmu
import com.starpiece.typen.domain.layout.model.RectEMU

/**
 * 잉크 경계([inkBoundsEmu])를 [page] 사각형 안으로 축별 평행 이동한 element — 용지 크기·방향
 * 변경이 페이지 밖에 놓이게 된 도형·이미지를 같은 명령 안에서 페이지 안으로 들일 때, 그리고 도형 그리기
 * 확정이 시작점 쪽 잉크가 페이지 밖인 도형을 페이지 안으로 들여 추가할 때 쓴다.
 *
 * - [ShapeElement] / [ImageElement] — [ElementPagePlacement.translationInto] 만큼 [ShapeElement.translated]
 *   / [ImageElement.translated] 로 옮긴다. 이미 들어 있으면(이동량 0) **같은 인스턴스**를 돌려준다 —
 *   되돌림 지점 산출이 인스턴스 동일성으로 변경을 가리므로 불필요한 재생성을 하지 않는다.
 * - [StrokeElement] — 옮기지 않는다(같은 인스턴스). 손글씨는 페이지 밖으로 이어 그리는 것이 허용된
 *   element 이고, 획을 옮기면 필기한 자리의 의미가 사라진다.
 *
 * sealed `when` 으로 종류를 분기하며 `else` 가 없다 — 새 자식이 추가되면 이 함수가 그 종류의 처분을
 * 정하지 않는 한 컴파일이 실패한다.
 *
 * @param page 새 페이지 사각형 (page-local EMU).
 * @return 페이지 안으로 옮긴 element (옮길 필요가 없으면 this).
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
fun PageElement.translatedIntoPage(page: RectEMU): PageElement = when (this) {
    is StrokeElement -> this
    is ShapeElement -> {
        val shift = ElementPagePlacement.translationInto(inkBoundsEmu(), page)
        if (shift.x == 0L && shift.y == 0L) this else translated(shift.x, shift.y)
    }
    is ImageElement -> {
        val shift = ElementPagePlacement.translationInto(inkBoundsEmu(), page)
        if (shift.x == 0L && shift.y == 0L) this else translated(shift.x, shift.y)
    }
}
