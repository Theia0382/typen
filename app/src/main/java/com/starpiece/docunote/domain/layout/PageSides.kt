package com.starpiece.docunote.domain.layout

/** 페이지 사각형의 변. */
enum class PageSide { LEFT, TOP, RIGHT, BOTTOM }

/**
 * 페이지 사각형의 변 집합 — 경계 막힘 판정의 결과(포인터를 그대로 따른 후보, 즉 벽 적용 전 후보가 넘는 벽의 변).
 *
 * 넘은 양이 아니라 변의 집합이다 — 넘은 양은 [ElementPagePlacement.Overflow] 다. 둘은 서로 파생하지 않는다: grab
 * 시점에 이미 페이지 밖에 걸친 변은 넘은 양이 0 보다 크지만, 손가락이 그 변 너머로 더 가자고 하지 않으면 막힌 변이 아니다.
 *
 * @property left 왼쪽 변.
 * @property top 위 변.
 * @property right 오른쪽 변.
 * @property bottom 아래 변.
 */
data class PageSides(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {

    /** 막힌 변이 하나도 없다. */
    val isEmpty: Boolean get() = !(left || top || right || bottom)

    /** [side] 가 이 집합에 드는가. */
    operator fun contains(side: PageSide): Boolean = when (side) {
        PageSide.LEFT -> left
        PageSide.TOP -> top
        PageSide.RIGHT -> right
        PageSide.BOTTOM -> bottom
    }

    companion object {
        /** 막힌 변 없음. */
        val NONE = PageSides(left = false, top = false, right = false, bottom = false)
    }
}
