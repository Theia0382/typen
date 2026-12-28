package com.starpiece.typen.architecture

/**
 * 구조 검사가 빈 범위로 통과하지 않는지 — 아무것도 읽지 않았거나 일부를 놓치면 규칙은 위반 없이 통과한다.
 *
 * - 읽은 소스 파일이 있다
 * - 모든 소스 파일이 배치된다
 * - 선언이 있는 소스 파일마다 클래스가 있다 — 클래스 경로에서 모듈 하나가 빠지면 여기서 드러난다
 * - 의존 표의 모듈마다 클래스가 있는 파일이 있다
 * - 옮기지 않은 패키지의 줄마다 맞는 파일이 있다 — 옮긴 뒤 남은 줄이 없다
 * - 앱 패키지 안을 가리키는 참조가 모두 선언으로 풀렸다
 */
internal class ScanCompleteness(private val code: CodeModel, private val layout: ModuleLayout) {

    /** 빈 통과의 조짐 — 비어 있어야 한다. */
    fun problems(): List<String> {
        if (code.files.isEmpty()) return listOf("읽은 소스 파일이 없다")
        val places = code.files.associateWith { layout.placeOf(it.path) }
        val unplaced = places.filterValues { it == null }.keys.map { "배치되지 않은 파일: ${it.path}" }
        val classless = code.files.filter { it.declaresCode && !it.hasClasses }.map { "클래스가 없는 소스: ${it.path}" }
        val withClasses = places.filter { (file, place) -> file.hasClasses && place != null && !place.isEntry }.values
            .flatMap { listOf(it!!.module, it.unit) }.toSet()
        val emptyModules = layout.dependencies.keys.filter { it !in withClasses }.sorted().map { "클래스가 없는 모듈: $it" }
        val unusedPlacements = layout.placements.filter { placement -> code.files.none { placement.covers(it.path) } }
            .map { "맞는 파일이 없는 배치: ${it.prefix}" }
        val unresolved = code.unresolved.sorted().map { "풀지 못한 참조: $it" }
        return unplaced + classless + emptyModules + unusedPlacements + unresolved
    }
}
