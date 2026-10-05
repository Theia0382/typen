package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.domain.layout.model.RectPx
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
            listOf(RectPx(left = 10f, top = 20f, right = 50f, bottom = 44f)),
            strokeWidthPx
        )

        assertEquals(listOf(UnderlineSegment(startX = 10f, endX = 50f, y = 43f)), segments)
    }

    @Test
    fun `S-2 줄을 넘긴 범위는 줄마다 선 하나다`() {
        val segments = computeComposingUnderlineSegments(
            listOf(
                RectPx(left = 300f, top = 0f, right = 320f, bottom = 30f),
                RectPx(left = 0f, top = 30f, right = 15f, bottom = 60f),
            ),
            strokeWidthPx
        )

        assertEquals(
            listOf(
                UnderlineSegment(startX = 300f, endX = 320f, y = 29f),
                UnderlineSegment(startX = 0f, endX = 15f, y = 59f),
            ),
            segments
        )
    }

    @Test
    fun `L-1 폭이 0 인 사각형에는 선이 없다`() {
        val segments = computeComposingUnderlineSegments(
            listOf(RectPx(left = 5f, top = 0f, right = 5f, bottom = 30f)),
            strokeWidthPx
        )

        assertEquals(emptyList<UnderlineSegment>(), segments)
    }

    @Test
    fun `L-2 사각형이 없으면 선이 없다`() {
        assertEquals(emptyList<UnderlineSegment>(), computeComposingUnderlineSegments(emptyList(), strokeWidthPx))
    }
}
