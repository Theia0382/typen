package com.starpiece.typen.architecture

/**
 * 손으로 고치는 목록 파일(예외 목록 · 루트로 갈 이름)의 꼴 — 줄마다 [line] 꼴이고, 정렬되어 있고 겹치지 않는다.
 *
 * 정렬해 두면 병행하는 작업이 같은 목록을 고쳐도 충돌이 난 줄만 다시 맞추면 된다.
 *
 * @param line 한 줄의 꼴
 */
internal class SortedLines(private val line: Regex) {

    /** [lines](빈 줄은 뺀 것)의 꼴의 결함 — 꼴이 다른 줄, 정렬되지 않았거나 겹친 줄. */
    fun problems(lines: List<String>): List<String> {
        val malformed = lines.filterNot { line.matches(it) }.map { "꼴이 다르다: $it" }
        val unordered = lines.zipWithNext().filter { (a, b) -> a >= b }.map { (a, b) -> "정렬되지 않았거나 겹친다: $a / $b" }
        return malformed + unordered
    }
}
