package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mozilla.javascript.Context

/**
 * 세션 선행 유닛 게이트 (2) — RV-8′ 임계 분류 함수(`classifyRv8Over`)를 스니펫 원문에서
 * 그대로 잘라 Rhino 로 실행하고, 합성 입력(1.5px / 0.4px / 0.0px)으로 분류 결과를 대조한다.
 *
 * 기대값을 이 테스트가 다시 산식으로 유도하지 않는다 — 스니펫 텍스트 자체를 평가하므로, 분류
 * 함수 본문이 바뀌면(threshold 이동·부호 반전 등) 이 테스트가 그 변경을 직접 검출한다(replica
 * 오라클이 아니다).
 */
class RvCaptureSnippetRv8ThresholdGateTest {

    private fun evalClassify(overUnion: String, eps: String = "0.05"): String {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            context.evaluateString(scope, RvCaptureSnippetSource.extractPureFunctionsBlock(), "rv-pure-block", 1, null)
            val result = context.evaluateString(
                scope, "classifyRv8Over($overUnion, $eps);", "rv-classify-call", 1, null
            )
            return result as? String
                ?: error("classifyRv8Over 반환값이 String 이 아니다: $result (${result?.let { it::class.java.name }})")
        } finally {
            Context.exit()
        }
    }

    @Test
    fun `overUnion 1_5px 는 violation 이다`() {
        assertThat(evalClassify("1.5")).isEqualTo("violation")
    }

    @Test
    fun `overUnion 0_4px 는 informational 이다`() {
        assertThat(evalClassify("0.4")).isEqualTo("informational")
    }

    @Test
    fun `overUnion 0_0px 는 ok 이다`() {
        assertThat(evalClassify("0.0")).isEqualTo("ok")
    }

    @Test
    fun `경계값 1_0px 는 violation 이다(이상 기호)`() {
        assertThat(evalClassify("1.0")).isEqualTo("violation")
    }

    @Test
    fun `경계값 eps 자신은 ok 이다(초과 기호이지 이상 기호가 아니다)`() {
        assertThat(evalClassify("0.05")).isEqualTo("ok")
    }
}
