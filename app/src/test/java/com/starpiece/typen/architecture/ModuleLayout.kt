package com.starpiece.typen.architecture

/** 모듈 안의 층 — 안쪽부터. 의존은 안쪽으로만 흐른다. 모듈의 `di/` 는 그 모듈을 조립하는 자리라 가장 바깥이다. */
internal enum class Layer(val folder: String) {
    DOMAIN("domain"), APPLICATION("application"), ADAPTER("adapter"), DI("di");

    companion object {
        /** 폴더 이름의 층. 층 폴더가 아니면 `null`. */
        fun ofFolder(folder: String): Layer? = entries.firstOrNull { it.folder == folder }
    }
}

/**
 * 파일 하나의 자리.
 *
 * @property module 앱 패키지 바로 아래의 모듈. 진입점이면 빈 문자열
 * @property submodule 하위 모듈. 없으면 `null`
 * @property layer 층. 모듈이나 하위 모듈의 루트에 있으면 `null`
 * @property adapter 어댑터의 이름 — `adapter/` 바로 아래의 폴더. 어댑터 층이 아니면 `null`
 * @property isRoot 모듈이나 하위 모듈의 루트(폴더 바로 아래)에 있는가
 * @property isEntry 진입점 파일이나 앱의 `di` 에 있는가 — 모듈의 구현을 엮는 자리다
 */
internal data class Place(
    val module: String,
    val submodule: String? = null,
    val layer: Layer? = null,
    val adapter: String? = null,
    val isRoot: Boolean = false,
    val isEntry: Boolean = false,
) {
    /** 의존 표의 단위 — 하위 모듈이면 `모듈/하위 모듈`. */
    val unit: String get() = if (submodule == null) module else "$module/$submodule"

    companion object {
        /** 진입점 파일과 앱의 `di`. */
        val ENTRY = Place(module = "", isEntry = true)
    }
}

/**
 * 옮기지 않은 패키지의 자리 — [prefix] 로 시작하고 [matches] 가 받아들이는 파일이 [place] 에 있다.
 *
 * @property prefix 앱 패키지 아래 경로의 머리(`core/document/`)
 * @property matches 파일 이름으로 더 가르는 조건
 */
internal class Placement(val prefix: String, val place: Place, val matches: (String) -> Boolean = { true }) {
    /** [path] 가 이 줄에 맞는가. */
    fun covers(path: String): Boolean = path.startsWith(prefix) && matches(path.substringAfterLast('/'))
}

/**
 * 모듈 `module` 의 루트로 갈 이름 하나. 모듈을 새 틀로 옮기기 전에 다른 모듈이 써도 되는 데이터 · 인터페이스를 적는다.
 *
 * @property module 루트의 주인 — 최상위 모듈이면 다른 모듈이, 하위 모듈(`document/layout`)이면 형제 하위 모듈이 쓴다
 * @property name 선언의 이름
 */
internal data class RootName(val module: String, val name: String)

/**
 * 모듈의 배치와 의존 표.
 *
 * 파일의 자리는 두 가지로 정한다.
 *
 * - **옮기지 않은 패키지** — [placements] 의 줄 가운데 위에서부터 처음 맞는 것
 * - **새 틀의 폴더** — 경로의 첫 폴더가 모듈이다. 그 아래 첫 폴더가 층 이름이면 층이고, 하위 모듈이면 하위 모듈의 틀을 같은
 *   방법으로 읽는다. 폴더 바로 아래의 파일은 루트다. `adapter/` 바로 아래의 폴더가 어댑터의 이름이다. 하위 모듈을 가진 모듈은
 *   루트와 하위 모듈만 두므로, 그 모듈 바로 아래의 층 폴더는 배치되지 않은 것이다
 *
 * 앱 패키지 바로 아래의 파일은 [entryPoints] 에 있으면 진입점이고, 앱의 `di` 폴더도 진입점과 같이 본다. 그 밖에 어느 쪽에도
 * 맞지 않는 파일(표에 없는 모듈, 층도 하위 모듈도 아닌 폴더, 목록에 없는 바로 아래 파일)은 배치되지 않은 것이다. 옮기지 않은
 * 패키지의 줄이 맞아도 그 자리의 모듈(하위 모듈이면 하위 모듈)이 의존 표에 없거나, 그 자리가 하위 모듈을 가진 모듈의 층이면
 * 배치되지 않은 것이다.
 *
 * @property basePackage 앱 패키지
 * @property placements 옮기지 않은 패키지의 자리
 * @property dependencies 모듈(하위 모듈 포함) → 쓸 수 있는 모듈. 열쇠가 곧 모듈의 목록이다
 * @property rootNames 루트로 갈 이름
 * @property entityModule 문서 엔티티를 가진 모듈
 * @property entities 문서 엔티티의 이름
 * @property rootClasses 일반 `class` 이지만 루트에 둘 수 있는 것(원본 키와 원본)
 * @property entryPoints 앱 패키지 바로 아래에 둘 수 있는 파일
 */
internal class ModuleLayout(
    val basePackage: String,
    val placements: List<Placement>,
    val dependencies: Map<String, Set<String>>,
    val rootNames: Set<RootName>,
    val entityModule: String,
    val entities: Set<String>,
    val rootClasses: Set<String>,
    val entryPoints: Set<String>,
) {

    /** [path] 의 자리. 배치되지 않은 파일이면 `null`. */
    fun placeOf(path: String): Place? {
        placements.firstOrNull { it.covers(path) }?.let { line -> return line.place.takeIf { it.isEntry || (it.unit in dependencies && !isParentLayer(it)) } }
        val parts = path.split('/')
        if (parts.size == 1) return if (parts[0] in entryPoints) Place.ENTRY else null
        if (parts[0] == APP_DI) return Place.ENTRY
        val module = parts[0]
        if (module !in dependencies) return null
        return within(module, null, parts.drop(1))
    }

    private fun within(module: String, submodule: String?, rest: List<String>): Place? {
        if (rest.size == 1) return Place(module, submodule, isRoot = true)
        // 하위 모듈을 가진 모듈은 루트와 하위 모듈만 둔다 — 그 바로 아래의 층 폴더는 배치되지 않은 것이다
        if (submodule == null && hasSubmodules(module) && Layer.ofFolder(rest[0]) != null) return null
        Layer.ofFolder(rest[0])?.let { layer ->
            val adapter = if (layer == Layer.ADAPTER) rest.getOrNull(1)?.takeIf { rest.size > 2 } ?: "" else null
            return Place(module, submodule, layer, adapter)
        }
        if (submodule != null || "$module/${rest[0]}" !in dependencies) return null
        return within(module, rest[0], rest.drop(1))
    }

    private fun hasSubmodules(module: String): Boolean = dependencies.keys.any { it.startsWith("$module/") }

    /** 하위 모듈을 가진 모듈 바로 아래의 층 — 그 모듈에는 루트와 하위 모듈만 둔다. */
    private fun isParentLayer(place: Place): Boolean = place.submodule == null && place.layer != null && hasSubmodules(place.module)

    private companion object {
        const val APP_DI = "di"
    }
}
