package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 이 저장소의 구조 규칙 — 규칙마다 지금의 위반이 예외 목록(`architecture/exceptions/{규칙}.txt`)과 같아야 한다.
 *
 * 목록에 없는 위반이 생기면 실패한다 — 고치거나, 고칠 수 없는 이유가 있으면 목록에 더한다. 고친 위반의 줄이 목록에 남아도
 * 실패한다 — 지운다. 규칙마다 지금의 위반 전부를 `app/build/reports/architecture/{규칙}.txt` 에 쓴다. 파일을 옮긴 뒤 줄을
 * 맞출 때 본다. 목록을 자동으로 덮어쓰는 길은 두지 않는다 — 위반을 더하는 일이 손쉬워진다.
 */
class ArchitectureRulesTest {

    private val code = ProductCode.model
    private val layout = ProductCode.layout

    @Test
    fun `규칙마다 위반이 예외 목록과 같다`() {
        ProductCode.reportDir.mkdirs()
        val messages = ArchitectureRules().all.mapNotNull { rule ->
            val actual = rule.violations(code, layout)
            ProductCode.reportDir.resolve("${rule.id}.txt").writeText(actual.joinToString("") { it.line + "\n" })
            val list = ExceptionList(ProductCode.exceptionLines(rule.id))
            val missing = list.missing(actual)
            val stale = list.stale(actual)
            if (missing.isEmpty() && stale.isEmpty()) {
                null
            } else {
                buildString {
                    appendLine("[${rule.id}]")
                    missing.forEach { appendLine("  목록에 없는 위반 — 고치거나 목록에 더한다: $it") }
                    stale.forEach { appendLine("  고친 위반 — 목록에서 지운다: $it") }
                }
            }
        }
        assertWithMessage("구조 규칙의 위반이 예외 목록과 다르다\n${messages.joinToString("")}").that(messages).isEmpty()
    }

    @Test
    fun `예외 목록은 꼴을 지킨다`() {
        val problems = ArchitectureRules().all.flatMap { rule ->
            ExceptionList(ProductCode.exceptionLines(rule.id)).formatProblems().map { "[${rule.id}] $it" }
        }
        assertThat(problems).isEmpty()
    }

    @Test
    fun `루트로 갈 이름의 목록이 맞다`() {
        val check = RootNameCheck(code, layout)
        ProductCode.reportDir.mkdirs()
        ProductCode.reportDir.resolve("root-names-candidates.txt").writeText(check.candidates().joinToString("") { "$it\n" })
        assertThat(check.problems(ProductCode.rootNameLines)).isEmpty()
    }

    @Test
    fun `의존 표에 순환과 쓰지 않는 줄이 없다`() {
        assertThat(ModuleDependencyRule().tableProblems(code, layout)).isEmpty()
    }
}
