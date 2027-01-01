package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ElementPagePlacement
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.layout.ElementPageTranslation
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement

/**
 * [ElementPageTranslation] 의 구현 — 이동량은 같은 레이아웃 안쪽의 [DefaultElementPagePlacement] 가 낸다.
 *
 * sealed `when` 으로 종류를 분기하며 `else` 가 없다 — 새 자식이 추가되면 이 함수가 그 종류의 처분을
 * 정하지 않는 한 컴파일이 실패한다.
 *
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
class DefaultElementPageTranslation : ElementPageTranslation {

    private val placement: ElementPagePlacement = DefaultElementPagePlacement()

    override fun translatedIntoPage(element: PageElement, page: RectEMU): PageElement = when (element) {
        is StrokeElement -> element
        is ShapeElement -> {
            val shift = placement.translationInto(element.inkBoundsEmu(), page)
            if (shift.x == Emu.ZERO && shift.y == Emu.ZERO) element else element.translated(shift.x, shift.y)
        }
        is ImageElement -> {
            val shift = placement.translationInto(element.inkBoundsEmu(), page)
            if (shift.x == Emu.ZERO && shift.y == Emu.ZERO) element else element.translated(shift.x, shift.y)
        }
    }
}
