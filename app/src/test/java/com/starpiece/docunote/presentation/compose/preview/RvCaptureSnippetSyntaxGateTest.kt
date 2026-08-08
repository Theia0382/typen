package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.mozilla.javascript.Context
import org.mozilla.javascript.EvaluatorException

/**
 * 세션 선행 유닛 게이트 (1) — `rv-capture-snippet.js` 전문의 구문 평가. 세션(브라우저 채록)은
 * 회수 비용이 크므로(세션 1회·재채록 1회 원칙), 브레이스·따옴표·쉼표 등의 오타를 세션 전에
 * [Context.compileString](파싱 전용, 미실행)으로 잡는다.
 *
 * Rhino 1.8.0 은 async/await·for-of 구문을 파싱하지 못한다(엔진 자체 제약 —
 * [RvCaptureSnippetSource] KDoc 참고). [RvCaptureSnippetSource.normalizedForRhinoParse] 가 그
 * 두 구문만 정규화하므로, 이 게이트는 정규화 후 소스가 파싱되는지만 확인한다 — 스니펫이 실제로
 * 실행 가능한지(브라우저 전용 DOM API 의존)는 이 게이트의 대상이 아니다.
 */
class RvCaptureSnippetSyntaxGateTest {

    private fun compileOrNull(source: String): EvaluatorException? {
        val context = Context.enter()
        return try {
            context.optimizationLevel = -1
            context.compileString(source, "rv-capture-snippet-syntax", 1, null)
            null
        } catch (e: EvaluatorException) {
            e
        } finally {
            Context.exit()
        }
    }

    @Test
    fun `rv-capture-snippet js 정규화 소스가 Rhino 로 파싱된다`() {
        val normalized = RvCaptureSnippetSource.normalizedForRhinoParse()
        val error = compileOrNull(normalized)
        assertWithMessage("rv-capture-snippet.js 정규화 소스 파싱 실패: ${error?.message}").that(error).isNull()
    }

    /**
     * 자기검증 — 정규화 소스에 의도적으로 구문 오류(짝이 맞지 않는 중괄호)를 주입하면 파싱이
     * 실제로 실패하는지 확인한다. 이 테스트가 없으면 위 GREEN 테스트가 애초에 무엇이든 통과시키는
     * 항진(vacuous) 게이트일 위험을 배제할 수 없다.
     */
    @Test
    fun `구문 오류를 주입하면 파싱이 실패한다`() {
        val normalized = RvCaptureSnippetSource.normalizedForRhinoParse()
        val target = "function classifyRv8Over(overUnion, eps) {"
        assertWithMessage("주입 대상 함수 시그니처를 정규화 소스에서 찾지 못했다").that(normalized).contains(target)
        val corrupted = normalized.replaceFirst(target, "$target {{{")
        assertThat(corrupted).isNotEqualTo(normalized)

        val error = compileOrNull(corrupted)
        assertWithMessage("주입한 구문 오류(불균형 중괄호)가 파싱 실패로 검출되지 않았다 — 게이트가 항진이다")
            .that(error).isNotNull()
    }
}
