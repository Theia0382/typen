package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.RectPx
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [computeComposingUnderlineSegments] 의 선 기하 가드 — 조합 구간 표지(밑줄)가 어디에 그어지는가.
 *
 * 표지는 조합 중인 글자의 줄 사각형(content px)마다 선 하나다. 선은 사각형의 왼쪽 끝부터 오른쪽
 * 끝까지 가로로 긋고, 세로 위치는 선의 아래 끝이 줄 박스 아래 끝에 닿도록 선 중심을
 * `bottom − 두께 / 2` 에 둔다 — 다음 줄 박스로 번지지 않는다. 폭이 0 인 사각형에는 선을 긋지 않는다.
 *
 * Robolectric 에서는 Compose `Canvas` 의 draw 람다가 실행되지 않으므로, 선 좌표는 이 순수 함수
 * 계층에서 리터럴로 단언한다. 오라클은 두께 2 px 기준 수기 리터럴이다.
 */
class ComposingUnderlineGeometryTest {

    private val strokeWidthPx = 2f

    @Test
    fun `S-1 줄 사각형 하나는 아래 끝 안쪽 선 하나다`() {
        val segments = computeComposingUnderlineSegments(
            listOf(RectPx(left = Px(10f), top = Px(20f), right = Px(50f), bottom = Px(44f))),
            Px(strokeWidthPx)
        )

        assertEquals(listOf(UnderlineSegment(startX = Px(10f), endX = Px(50f), y = Px(43f))), segments)
    }

    @Test
    fun `S-2 줄을 넘긴 범위는 줄마다 선 하나다`() {
        val segments = computeComposingUnderlineSegments(
            listOf(
                RectPx(left = Px(300f), top = Px(0f), right = Px(320f), bottom = Px(30f)),
                RectPx(left = Px(0f), top = Px(30f), right = Px(15f), bottom = Px(60f)),
            ),
            Px(strokeWidthPx)
        )

        assertEquals(
            listOf(
                UnderlineSegment(startX = Px(300f), endX = Px(320f), y = Px(29f)),
                UnderlineSegment(startX = Px(0f), endX = Px(15f), y = Px(59f)),
            ),
            segments
        )
    }

    @Test
    fun `L-1 폭이 0 인 사각형에는 선이 없다`() {
        val segments = computeComposingUnderlineSegments(
            listOf(RectPx(left = Px(5f), top = Px(0f), right = Px(5f), bottom = Px(30f))),
            Px(strokeWidthPx)
        )

        assertEquals(emptyList<UnderlineSegment>(), segments)
    }

    @Test
    fun `L-2 사각형이 없으면 선이 없다`() {
        assertEquals(emptyList<UnderlineSegment>(), computeComposingUnderlineSegments(emptyList(), Px(strokeWidthPx)))
    }
}
