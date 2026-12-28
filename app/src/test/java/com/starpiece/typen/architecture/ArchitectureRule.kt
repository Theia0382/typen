package com.starpiece.typen.architecture

/**
 * 구조 규칙 위반 하나 — 파일 [file] 이 [target] 을 써서(또는 [target] 을 선언해서) 규칙을 어긴다.
 *
 * 예외 목록의 한 줄([line])과 같은 꼴이다.
 */
internal data class Violation(val file: String, val target: String) {
    val line: String get() = "$file -> $target"
}

/**
 * 구조 규칙 하나.
 *
 * 규칙은 서로 모른다. 한 참조가 두 규칙을 어기면 두 규칙이 저마다 위반을 낸다 — 규칙 하나씩 예외 목록을 비워 갈 수 있다.
 */
internal interface ArchitectureRule {
    /** 예외 목록 파일의 이름이 되는 규칙의 이름. */
    val id: String

    /** [code] 를 [layout] 으로 배치했을 때의 위반. 배치되지 않은 파일은 보지 않는다(빈 통과는 [ScanCompleteness] 가 막는다). */
    fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation>
}

/**
 * 참조 하나와 양쪽의 자리.
 *
 * @property declaration 대상이 앱 선언이면 그 선언, 바깥이면 `null`
 * @property targetPlace 대상이 앱 선언이면 그 파일의 자리, 바깥이거나 대상 파일이 배치되지 않았으면 `null`
 */
internal class ReferenceSite(
    val file: CodeFile,
    val place: Place,
    val reference: Reference,
    val declaration: Declaration?,
    val targetPlace: Place?,
)

/** 배치된 파일의 참조마다 양쪽의 자리를 붙인다 — 규칙이 같은 방법으로 참조를 읽게 한다. */
internal class ReferenceSites(private val code: CodeModel, private val layout: ModuleLayout) {

    /** 배치된 파일의 모든 참조. */
    fun all(): List<ReferenceSite> = code.files.flatMap { file ->
        val place = layout.placeOf(file.path) ?: return@flatMap emptyList()
        file.references.map { reference ->
            val targetFile = reference.targetFile
            ReferenceSite(
                file = file,
                place = place,
                reference = reference,
                declaration = targetFile?.let { code.declarationIn(it, reference.target) },
                targetPlace = targetFile?.let { layout.placeOf(it) },
            )
        }
    }
}

/** 이 저장소가 지키는 구조 규칙 전부. */
internal class ArchitectureRules {
    val all: List<ArchitectureRule> = listOf(
        ModuleDependencyRule(),
        ModuleRootRule(),
        RootContentRule(),
        EntityBoundaryRule(),
        LayerDirectionRule(),
        AdapterIsolationRule(),
        GlobalObjectRule(),
        FreeFunctionRule(),
        DiContainerRule(),
        PreviewPlacementRule(),
    )
}
