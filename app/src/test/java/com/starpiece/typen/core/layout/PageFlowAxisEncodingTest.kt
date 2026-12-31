package com.starpiece.typen.core.layout

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [PageFlowAxis] 저장 문자열 사상(companion 의 `encode` · `decode`) 단위 테스트.
 *
 * 앱 기본값(사용자 설정 레코드)과 문서별 값(라이브러리 사이드카)이 이 문자열을 쓴다. 기대값은 저장 형식의
 * 문자열을 손으로 적은 리터럴이다 — 상수를 다시 읽지 않는다.
 */
class PageFlowAxisEncodingTest {

    @Test
    fun `encode writes the stored string of each axis`() {
        assertThat(PageFlowAxis.encode(PageFlowAxis.VERTICAL)).isEqualTo("vertical")
        assertThat(PageFlowAxis.encode(PageFlowAxis.HORIZONTAL)).isEqualTo("horizontal")
    }

    @Test
    fun `decode reads the stored string of each axis`() {
        assertThat(PageFlowAxis.decode("vertical")).isEqualTo(PageFlowAxis.VERTICAL)
        assertThat(PageFlowAxis.decode("horizontal")).isEqualTo(PageFlowAxis.HORIZONTAL)
    }

    @Test
    fun `decode returns null for a string it does not know`() {
        assertThat(PageFlowAxis.decode("diagonal")).isNull()
        assertThat(PageFlowAxis.decode("")).isNull()
        assertThat(PageFlowAxis.decode("VERTICAL")).isNull()
    }

    @Test
    fun `wire constants hold the stored strings`() {
        assertThat(PageFlowAxis.WIRE_VERTICAL).isEqualTo("vertical")
        assertThat(PageFlowAxis.WIRE_HORIZONTAL).isEqualTo("horizontal")
    }
}
