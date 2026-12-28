package com.starpiece.typen.architecture

/**
 * 루트로 갈 이름의 목록(`모듈: 이름`)이 맞는지 본다.
 *
 * 목록의 줄마다 다음을 모두 채워야 한다. 하나라도 아니면 목록의 결함이다 — 옮긴 이름이나 쓰지 않게 된 이름이 목록에 남지 않는다.
 *
 * - 이름이 있는 선언이고, 그 모듈(하위 모듈이면 그 하위 모듈)에 있다
 * - 데이터 · 인터페이스이거나 원본 키와 원본이다
 * - 최상위 모듈의 줄이면 다른 모듈이, 하위 모듈의 줄이면 형제 하위 모듈이 실제로 쓴다(진입점 · 앱의 `di` 는 세지 않는다)
 * - 아직 루트 폴더에 있지 않다
 *
 * 목록은 정렬되어 있고 겹치지 않는다. 문서 엔티티는 올리지 않는다 — 다른 모듈은 쓰지 못하고, 형제 하위 모듈은 목록 없이 쓴다.
 */
internal class RootNameCheck(private val code: CodeModel, private val layout: ModuleLayout) {

    /** 목록 [lines] 의 결함. */
    fun problems(lines: List<String>): List<String> {
        val entries = lines.filter { it.isNotBlank() }
        val valid = candidates().toSet()
        val invalid = entries.filter { LINE.matches(it) && it !in valid }.map { "루트로 갈 이름이 아니다: $it" }
        return SortedLines(LINE).problems(entries) + invalid
    }

    /** 지금 코드에서 루트로 갈 수 있는 이름 전부 — 목록을 처음 만들거나 맞출 때 본다. */
    fun candidates(): List<String> {
        val used = sortedSetOf<String>()
        for (site in ReferenceSites(code, layout).all()) {
            val target = site.targetPlace ?: continue
            val declaration = site.declaration ?: continue
            if (site.place.isEntry || target.isEntry || target.isRoot) continue
            if (declaration.name in layout.entities) continue
            if (!declaration.kind.isRootData && declaration.name !in layout.rootClasses) continue
            when {
                site.place.module != target.module -> used += line(target.module, declaration.name)
                target.submodule != null && site.place.submodule != target.submodule -> used += line(target.unit, declaration.name)
            }
        }
        // 다른 모듈이 쓰는 이름은 최상위 모듈의 줄 하나로 — 형제 하위 모듈도 부모의 루트를 쓸 수 있다
        val topLevel = used.filter { '/' !in it.substringBefore(':') }.map { it.substringAfter(": ") }.toSet()
        return used.filter { '/' !in it.substringBefore(':') || it.substringAfter(": ") !in topLevel }
    }

    private fun line(module: String, name: String) = "$module: $name"

    private companion object {
        val LINE = Regex("""[\w/]+: [\w.]+""")
    }
}
