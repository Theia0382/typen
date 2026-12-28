package com.starpiece.typen.architecture

/**
 * Overview §4.4 "목표 모듈과 구조 검사" 에 적은 의존 표와 수를 읽는다 — 구조 검사가 문서와 배치표 · 목록을 대조하는 데 쓴다.
 *
 * - **의존 표**: `**의존 표**` 뒤의 첫 코드 블록. 한 줄에 `모듈 → 쓰는 모듈, …`(없으면 `없음`)
 * - **규칙별 예외 수**: 머리가 `| 규칙 | 지키는 것 | 예외 |` 인 표. 첫 칸의 역따옴표 이름과 마지막 칸의 수
 * - **루트로 갈 이름의 수**: 머리가 `| 목록 | 줄 |` 인 표의 `root-names` 행
 *
 * 절이나 표를 찾지 못하면 실패한다 — 문서의 꼴이 바뀌어 아무것도 읽지 못한 채 대조가 통과하지 않게 한다.
 *
 * @param overview Overview 문서의 전문
 */
internal class OverviewModuleMap(overview: String) {

    private val section: String = run {
        val start = overview.indexOf(SECTION)
        check(start >= 0) { "Overview 에 '$SECTION' 절이 없다" }
        val end = listOf("\n### ", "\n## ").map { overview.indexOf(it, start + SECTION.length) }.filter { it >= 0 }.minOrNull()
        overview.substring(start, end ?: overview.length)
    }

    /** 의존 표 — 모듈 → 쓰는 모듈. */
    fun dependencies(): Map<String, Set<String>> {
        val marker = section.indexOf(DEPENDENCY_MARKER)
        check(marker >= 0) { "§4.4 에 '$DEPENDENCY_MARKER' 가 없다" }
        val open = section.indexOf("```", marker)
        val bodyStart = section.indexOf('\n', open) + 1
        val close = section.indexOf("```", bodyStart)
        check(open >= 0 && close > bodyStart) { "의존 표의 코드 블록을 찾지 못했다" }
        return section.substring(bodyStart, close).lines().filter { it.isNotBlank() }.associate { line ->
            val match = checkNotNull(DEPENDENCY_LINE.matchEntire(line.trim())) { "의존 표의 줄 꼴이 다르다: $line" }
            val targets = match.groupValues[2].trim()
            match.groupValues[1] to if (targets == NONE) emptySet() else targets.split(',').map { it.trim() }.toSet()
        }
    }

    /** 규칙별 예외 수 — 규칙 이름 → 줄 수. */
    fun exceptionCounts(): Map<String, Int> = tableRows(RULE_TABLE_HEADER).associate { cells ->
        name(cells.first()) to count(cells.last())
    }

    /** 루트로 갈 이름의 줄 수. */
    fun rootNameCount(): Int {
        val row = tableRows(LIST_TABLE_HEADER).singleOrNull { name(it.first()) == ROOT_NAMES }
        return count(checkNotNull(row) { "'$LIST_TABLE_HEADER' 표에 $ROOT_NAMES 행이 없다" }.last())
    }

    private fun tableRows(header: String): List<List<String>> {
        val start = section.indexOf(header)
        check(start >= 0) { "§4.4 에 머리가 '$header' 인 표가 없다" }
        return section.substring(start).lines().drop(2).takeWhile { it.startsWith("|") }
            .map { row -> row.trim().trim('|').split('|').map { it.trim() } }
            .also { check(it.isNotEmpty()) { "'$header' 표에 행이 없다" } }
    }

    private fun name(cell: String): String =
        checkNotNull(BACKTICKED.matchEntire(cell)) { "표의 첫 칸이 역따옴표 이름이 아니다: $cell" }.groupValues[1]

    private fun count(cell: String): Int =
        checkNotNull(cell.replace(",", "").toIntOrNull()) { "표의 마지막 칸이 수가 아니다: $cell" }

    private companion object {
        const val SECTION = "### 4.4 목표 모듈과 구조 검사"
        const val DEPENDENCY_MARKER = "**의존 표**"
        const val RULE_TABLE_HEADER = "| 규칙 | 지키는 것 | 예외 |"
        const val LIST_TABLE_HEADER = "| 목록 | 줄 |"
        const val ROOT_NAMES = "root-names"
        const val NONE = "없음"
        val DEPENDENCY_LINE = Regex("""([\w/]+)\s+→\s+(.+)""")
        val BACKTICKED = Regex("""`([\w-]+)`""")
    }
}
