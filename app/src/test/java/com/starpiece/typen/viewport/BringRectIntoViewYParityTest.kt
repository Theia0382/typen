package com.starpiece.typen.viewport

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Px
import org.junit.Test

/**
 * [TransformState.bringRectIntoViewOffset] 의 **세로 성분** 이 축 하나만 다루던 세로 정렬과 비트 단위로
 * 같다는 봉인 — 커서 추종을 두 축으로 넓혀도 세로 결과는 한 비트도 바뀌지 않아야 한다.
 *
 * 오라클은 테스트 리소스 `transformstate/bring-band-y-v2-base.csv` 다 — 세로 정렬 함수가 아직 있던
 * commit `9521a1680` 에서 그 함수(`bringBandIntoViewOffsetY(top, bottom, vw, vh, vw/2, vh/2)`, 기본 여백
 * 비율)로 `kotlin.random.Random(217)` 1,000 조합의 결과를 float raw bits 로 뽑아 고정한 표다(파일 머리에
 * 생성 범위). 이 테스트는 산식을 다시 쓰지 않고, 같은 입력의 세로 성분 bits 를 표와 정확 대조한다
 * (`-1` = 이동 없음 null). 두 축은 독립으로 산출되므로 가로 성분은 대조하지 않는다(입력 사각형의 가로
 * 구간은 임의 값 — offsetX 한 점).
 */
class BringRectIntoViewYParityTest {

    @Test
    fun verticalComponent_matchesBaseTableBitForBit() {
        val lines = requireNotNull(javaClass.classLoader?.getResourceAsStream("transformstate/bring-band-y-v2-base.csv")) {
            "resource transformstate/bring-band-y-v2-base.csv missing"
        }.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }

        assertThat(lines).hasSize(1000)
        var nullCount = 0
        lines.forEachIndexed { index, line ->
            val cols = line.split(',')
            fun f(i: Int) = java.lang.Float.intBitsToFloat(java.lang.Long.parseLong(cols[i], 16).toInt())
            val scale = f(0)
            val vw = f(1)
            val vh = f(2)
            val state = TransformState(scale = scale, offsetX = Px(f(3)), offsetY = Px(f(4)))
            val follow = state.bringRectIntoViewOffset(
                rectLeftPx = state.offsetX,
                rectTopPx = Px(f(5)),
                rectRightPx = state.offsetX,
                rectBottomPx = Px(f(6)),
                viewportWidthPx = Px(vw),
                viewportHeightPx = Px(vh),
                transformOriginX = Px(vw / 2f),
                transformOriginY = Px(vh / 2f)
            )
            val y = if (follow.movesY) follow.offsetY else null
            val expected = cols[7]
            if (expected == "-1") {
                nullCount++
                assertWithMessage("row $index").that(y).isNull()
            } else {
                assertWithMessage("row $index").that(y).isNotNull()
                assertWithMessage("row $index bits").that(Integer.toHexString(java.lang.Float.floatToRawIntBits(y!!.value))).isEqualTo(expected)
            }
        }
        // 표가 두 갈래(이동 · 무이동)를 모두 담는지 — 한쪽만 있으면 판별력이 반쪽이다.
        assertThat(nullCount).isGreaterThan(0)
        assertThat(nullCount).isLessThan(1000)
    }
}
