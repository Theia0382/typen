package com.starpiece.typen.architecture

/**
 * 모듈 사이의 의존이 의존 표와 같다.
 *
 * - 파일이 쓰는 다른 모듈이 표에 있어야 한다. 같은 모듈의 하위 모듈끼리는 하위 모듈의 줄을 본다. 부모와 하위 모듈 사이는
 *   표가 아니라 루트 규칙이 본다
 * - 진입점과 앱의 `di` 는 무엇이든 쓴다. 다른 파일이 이들을 쓰면 위반이다
 *
 * 표 자체의 결함 — 순환과, 아무도 쓰지 않는 줄 — 은 가리킬 파일이 없어 [tableProblems] 가 따로 낸다.
 */
internal class ModuleDependencyRule : ArchitectureRule {
    override val id = "module-dependency"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { site ->
            val target = site.targetPlace ?: return@filter false
            !site.place.isEntry && (target.isEntry || dependencyOf(site.place, target)?.let { (from, to) -> to !in layout.dependencies[from].orEmpty() } == true)
        }.mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, it.reference.target) }

    /** 의존 표의 결함 — 순환이 있는 줄, 아무 파일도 쓰지 않는 줄. */
    fun tableProblems(code: CodeModel, layout: ModuleLayout): List<String> {
        val used = ReferenceSites(code, layout).all()
            .filter { !it.place.isEntry && it.targetPlace?.isEntry == false }
            .mapNotNull { site -> dependencyOf(site.place, site.targetPlace!!) }
            .toSet()
        val unused = layout.dependencies.flatMap { (from, targets) -> targets.map { from to it } }
            .filter { it !in used }
            .map { (from, to) -> "쓰지 않는 의존: $from -> $to" }
        return cycles(layout.dependencies).map { "순환: ${it.joinToString(" -> ")}" } + unused
    }

    /** [from] 이 [to] 를 쓸 때 표에서 볼 줄. 같은 단위이거나 부모와 하위 모듈 사이면 `null`. */
    private fun dependencyOf(from: Place, to: Place): Pair<String, String>? = when {
        from.module != to.module -> from.module to to.module
        from.submodule != null && to.submodule != null && from.submodule != to.submodule -> from.unit to to.unit
        else -> null
    }

    private fun cycles(graph: Map<String, Set<String>>): List<List<String>> {
        val found = ArrayList<List<String>>()
        val done = HashSet<String>()
        fun visit(node: String, path: List<String>) {
            if (node in path) {
                found += path.drop(path.indexOf(node)) + node
                return
            }
            if (!done.add(node)) return
            graph[node].orEmpty().sorted().forEach { visit(it, path + node) }
        }
        graph.keys.sorted().forEach { visit(it, emptyList()) }
        return found
    }
}

/**
 * 다른 모듈은 모듈의 루트만 쓴다.
 *
 * - 다른 최상위 모듈의 것은 그 모듈의 루트(폴더 바로 아래의 파일, 또는 그 모듈의 [RootName])여야 한다. 다른 모듈의 하위
 *   모듈은 루트라도 쓰지 못한다
 * - 같은 모듈 안에서 하위 모듈의 것을 형제 하위 모듈이나 부모가 쓰면 그 하위 모듈의 루트여야 한다. 부모의 루트에 갈 이름이어도
 *   된다
 * - 하위 모듈이 부모의 것을 쓰면 부모의 루트여야 한다
 * - 문서 엔티티는 세지 않는다 — [EntityBoundaryRule] 이 본다
 * - 진입점과 앱의 `di` 는 보지 않는다. 모듈의 `di/` 는 본다 — 자기 모듈의 안쪽만 자유롭게 쓴다
 */
internal class ModuleRootRule : ArchitectureRule {
    override val id = "module-root"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { site ->
            val target = site.targetPlace ?: return@filter false
            val name = site.reference.target
            when {
                site.place.isEntry || target.isEntry || name in layout.entities -> false
                site.place.module != target.module ->
                    !(target.submodule == null && target.isRoot) && RootName(target.module, name) !in layout.rootNames
                target.submodule != null && target.submodule != site.place.submodule ->
                    !target.isRoot && RootName(target.unit, name) !in layout.rootNames && RootName(target.module, name) !in layout.rootNames
                site.place.submodule != null && target.submodule == null ->
                    !target.isRoot && RootName(target.module, name) !in layout.rootNames
                else -> false
            }
        }.mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, it.reference.target) }
}

/**
 * 루트에는 데이터와 인터페이스만 두고, 최상위 모듈의 루트는 문서 엔티티를 드러내지 않는다.
 *
 * 루트의 선언은 루트 폴더의 파일에 있는 공개 선언과 [RootName] 의 선언이다.
 *
 * - 데이터 · 인터페이스([DeclarationKind.isRootData])나 원본 키와 원본([ModuleLayout.rootClasses])이 아니면 위반이다. 문서
 *   엔티티는 엔티티를 가진 모듈의 하위 모듈 루트에 둘 수 있다 — 형제 하위 모듈이 쓴다
 * - 최상위 모듈의 루트에 있는 선언의 시그니처에 문서 엔티티가 있으면 위반이다. 하위 모듈의 루트는 형제끼리 엔티티를 주고받는다
 *
 * 위반은 선언한 파일과 선언의 이름으로 적는다.
 */
internal class RootContentRule : ArchitectureRule {
    override val id = "root-content"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> {
        val result = sortedSetOf<Violation>(compareBy { it.line })
        fun check(file: CodeFile, place: Place, declaration: Declaration, topLevel: Boolean) {
            val isEntityInSubmodule = declaration.name in layout.entities && place.module == layout.entityModule && place.submodule != null
            val kindAllowed = declaration.kind.isRootData || declaration.name in layout.rootClasses || isEntityInSubmodule
            val exposesEntity = topLevel && declaration.signatureTypes.any { it in layout.entities }
            if (!kindAllowed || exposesEntity) result += Violation(file.path, declaration.name)
        }
        for (file in code.files) {
            val place = layout.placeOf(file.path) ?: continue
            if (!place.isRoot) continue
            file.declarations.filterNot { it.isPrivate }.forEach { check(file, place, it, topLevel = place.submodule == null) }
        }
        for (rootName in layout.rootNames) {
            val file = code.fileOf(rootName.name) ?: continue
            val place = layout.placeOf(file.path) ?: continue
            check(file, place, code.declarationOf(rootName.name)!!, topLevel = '/' !in rootName.module)
        }
        return result
    }
}

/** 문서 엔티티는 엔티티를 가진 모듈 밖에서 쓰지 않는다. 진입점과 앱의 `di` 도 본다. */
internal class EntityBoundaryRule : ArchitectureRule {
    override val id = "entity-boundary"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all()
            .filter { it.place.module != layout.entityModule && it.reference.target in layout.entities }
            .mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, it.reference.target) }
}
