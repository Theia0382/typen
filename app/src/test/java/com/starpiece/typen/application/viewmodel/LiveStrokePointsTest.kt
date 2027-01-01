package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 단위 테스트 — [LiveStrokePoints] 의 덧붙이기 전용 목록.
 *
 * - 가지치기: 같은 목록에서 두 번 덧붙이면 두 결과가 서로의 점을 보지 않는다.
 * - 용량 증가: 초기 용량(64)을 넘겨도 앞서 내보낸 목록의 원소가 그대로다.
 * - 같음: [List] 같음 계약 — 같은 원소의 일반 목록과 같다.
 */
class LiveStrokePointsTest {

    private fun point(x: Long): StrokePoint = StrokePoint(x = Emu(x), y = Emu(x), pressure = 0.5f, timestamp = 0L)

    @Test
    fun `두 번 덧붙인 결과는 서로의 점을 보지 않는다`() {
        val p0 = point(0L)
        val p1 = point(1L)
        val p2 = point(2L)
        val p3 = point(3L)
        val a = LiveStrokePoints.of(p0) + p1

        val b = a + p2
        val c = a + p3

        assertEquals(listOf(p0, p1, p2), b)
        assertEquals(listOf(p0, p1, p3), c)
        assertEquals(2, a.size)
        assertEquals(listOf(p0, p1), a)
    }

    @Test
    fun `초기 용량을 넘겨도 앞서 내보낸 목록은 그대로다`() {
        var list = LiveStrokePoints.of(point(0L))
        for (x in 1L until 64L) list += point(x)
        val full = list
        assertEquals(64, full.size)

        for (x in 64L until 129L) list += point(x)

        assertEquals(64, full.size)
        assertEquals((0L until 64L).map { point(it) }, full)
        assertEquals(129, list.size)
        assertEquals((0L until 129L).map { point(it) }, list)
    }

    @Test
    fun `같은 원소의 일반 목록과 같다`() {
        assertEquals(listOf(point(0L), point(1L)), LiveStrokePoints.of(point(0L)) + point(1L))
    }

    @Test
    fun `범위 밖 인덱스는 IndexOutOfBoundsException`() {
        val list = LiveStrokePoints.of(point(0L))
        assertThrows(IndexOutOfBoundsException::class.java) { list[1] }
    }

    @Test
    fun `확정 목록은 같은 원소의 별개 목록이다`() {
        val list = LiveStrokePoints.of(point(0L)) + point(1L)

        val committed = list.toCommittedList()

        assertEquals(listOf(point(0L), point(1L)), committed)
        assertEquals(false, committed is LiveStrokePoints)
    }
}
