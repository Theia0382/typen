package com.starpiece.typen.architecture

/**
 * 규칙 하나의 예외 목록 — 아직 고치지 못한 위반을 한 줄에 하나씩(`쓰는 파일 -> 쓰이는 이름`) 적는다.
 *
 * 목록은 줄어들기만 한다. 목록에 없는 위반이 생겨도, 고친 위반의 줄이 목록에 남아도 실패한다. 줄은 정렬되어 있고 겹치지 않는다
 * — 병행하는 작업이 같은 목록을 고쳐도 충돌이 난 줄만 다시 맞추면 된다.
 *
 * @param lines 목록 파일의 줄(빈 줄은 뺀다)
 */
internal class ExceptionList(lines: List<String>) {

    private val lines: List<String> = lines.filter { it.isNotBlank() }

    /** 꼴의 결함 — `파일 -> 이름` 꼴이 아닌 줄, 정렬되지 않았거나 겹친 줄. */
    fun formatProblems(): List<String> {
        val malformed = lines.filterNot { LINE.matches(it) }.map { "꼴이 다르다: $it" }
        val unordered = lines.zipWithNext().filter { (a, b) -> a >= b }.map { (a, b) -> "정렬되지 않았거나 겹친다: $a / $b" }
        return malformed + unordered
    }

    /** [actual] 가운데 목록에 없는 위반 — 고치거나 목록에 더해야 한다. */
    fun missing(actual: Set<Violation>): List<String> {
        val listed = lines.toSet()
        return actual.map { it.line }.filter { it !in listed }.sorted()
    }

    /** 목록에 있지만 [actual] 에 없는 줄 — 고쳤으니 지워야 한다. */
    fun stale(actual: Set<Violation>): List<String> {
        val current = actual.map { it.line }.toSet()
        return lines.filter { it !in current }
    }

    private companion object {
        val LINE = Regex("""\S+ -> \S+""")
    }
}
