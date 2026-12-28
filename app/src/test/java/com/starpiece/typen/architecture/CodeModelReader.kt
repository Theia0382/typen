package com.starpiece.typen.architecture

import kotlin.metadata.Visibility
import kotlin.metadata.visibility

/**
 * 클래스 파일과 소스에서 [CodeModel] 을 만든다.
 *
 * 1. 소스 파일마다 경로를 정한다([ProductSources])
 * 2. 클래스마다 나온 소스 파일을 찾는다 — 패키지와 클래스 파일이 적은 소스 파일 이름으로. 중첩 클래스는 바깥 클래스의
 *    파일에 붙인다. 소스 목록에 없는 파일에서 나온 클래스(테스트 · test fixtures)는 버린다
 * 3. 파일마다 최상위 선언과 그 종류를 Kotlin 메타데이터로 만든다([KotlinKinds])
 * 4. 클래스가 쓰는 클래스 · 멤버를 최상위 선언으로 바꾼다. 중첩 타입 · 동반 객체 · 람다는 바깥 선언이고, 파일 클래스의
 *    메서드는 그 최상위 함수 · 속성이다(기본 인자의 `$default` 는 떼고 찾는다). 같은 파일 안의 참조는 버린다
 * 5. import 줄도 같은 방법으로 바꾼다. 멤버를 import 하면 그 멤버를 가진 선언이다
 *
 * 앱 패키지 안을 가리키는데 선언으로 바꾸지 못한 참조는 [CodeModel.unresolved] 에 모은다. 빌드가 만든 `BuildConfig` · `R` 은
 * 소스가 없으므로 바깥 이름으로 둔다.
 */
internal class CodeModelReader(
    private val basePackage: String,
    private val classes: ClassFiles,
    private val sources: ProductSources,
    private val kinds: KotlinKinds,
) {

    private val basePath = basePackage.replace('.', '/')

    /** 코드를 읽는다. */
    fun read(): CodeModel {
        val sourceFiles = sources.files().associateBy { it.path }
        val all = classes.read().map(BytecodeClass::parse).associateBy { it.name }
        val fileOfClass = HashMap<String, String?>()
        // 중첩 클래스는 바깥 클래스의 파일에 붙인다 — 인라인 함수의 본문을 옮겨 만든 클래스(`…$$inlined$map$1`)는 소스 파일
        // 이름으로 그 인라인 함수의 파일을 적는다. 바깥 클래스가 없는 클래스(`ComposableSingletons$XKt`)는 자기가 적은 이름을 쓴다
        fun fileOf(name: String): String? = fileOfClass.getOrPut(name) {
            val top = name.substringBeforeLast('/') + "/" + name.substringAfterLast('/').substringBefore('$')
            if (top != name && top in all) fileOf(top) else all[name]?.sourceFile?.let { packagePathOf(name) + it }
        }
        val product = all.values.filter { fileOf(it.name) in sourceFiles }
        val shapes = product.associate { it.name to kinds.shapeOf(it) }

        val topDeclarations = HashMap<String, String>()   // 최상위 클래스의 내부 이름 → 선언 이름
        val fileMembers = HashMap<String, Map<String, String>>()   // 파일 클래스 → (JVM 이름 → 선언 이름)
        val declarations = HashMap<String, MutableList<Declaration>>()
        for (type in product) {
            val shape = shapes.getValue(type.name)
            val file = fileOf(type.name)!!
            if (shape is KotlinKinds.Shape.File) {
                val members = HashMap<String, String>()
                for (member in shape.members) {
                    val name = declarationName(type.name, member.name)
                    member.jvmNames.forEach { members[it] = name }
                    declarations.getOrPut(file) { ArrayList() } += Declaration(name, member.kind, member.isPrivate, isInline = member.isInline)
                }
                fileMembers[type.name] = members
            }
        }
        for (type in product) {
            val shape = shapes.getValue(type.name) as? KotlinKinds.Shape.Type ?: continue
            if ('$' in type.name.substringAfterLast('/')) continue
            topDeclarations[type.name] = declarationName(type.name, type.name.substringAfterLast('/'))
        }

        val unresolved = LinkedHashSet<String>()

        fun resolve(fromFile: String, use: BytecodeClass.Use, source: ReferenceSource): Reference? {
            val owner = use.owner
            if (!owner.startsWith("$basePath/")) return Reference(externalName(owner), null, source, exact = true)
            val file = fileOf(owner)
            if (file == null || file !in sourceFiles) {
                val outer = owner.substringAfterLast('/').substringBefore('$')
                if (outer in GENERATED) return Reference(externalName(owner), null, source, exact = true)
                unresolved += "$fromFile -> $owner"
                return null
            }
            if (file == fromFile) return null
            val top = owner.substringBefore('$').let { if ('$' in owner.substringAfterLast('/')) it else owner }
            topDeclarations[top]?.let { return Reference(it, file, source, exact = owner == top) }
            val members = fileMembers[owner]
            if (members != null) {
                // 호출 가능 참조(`::foo`)는 파일 클래스를 리터럴로도 적는다 — 함수 호출은 따로 남으므로 멤버 없는 쪽은 버린다
                if (use.member == null) return null
                members[use.member.removeSuffix("\$default")]?.let { return Reference(it, file, source, exact = true) }
            }
            unresolved += "$fromFile -> $owner${use.member?.let { ".$it" }.orEmpty()}"
            return null
        }

        val references = HashMap<String, MutableSet<Reference>>()
        for (type in product) {
            val file = fileOf(type.name)!!
            val set = references.getOrPut(file) { LinkedHashSet() }
            type.uses.forEach { use -> resolve(file, use, ReferenceSource.CLASS_FILE)?.let { set += it } }
        }

        // 클래스의 종류와 공개 시그니처는 중첩 클래스까지 모은다
        val nested = product.groupBy { it.name.substringBefore('$') }
        for ((top, name) in topDeclarations) {
            val type = all.getValue(top)
            val km = (shapes.getValue(top) as KotlinKinds.Shape.Type).km
            val exposed = nested[top].orEmpty().filter { shapes[it.name] is KotlinKinds.Shape.Type }
                .flatMap { it.exposedTypes }
                .mapNotNull { exposedName -> exposedName.takeIf { it.startsWith("$basePath/") }?.let { topDeclarations[it.substringBefore('$')] } }
                .filter { it != name }
                .toSet()
            val kind = kinds.kindOf(km, isThrowable(type, all))
            declarations.getOrPut(fileOf(top)!!) { ArrayList() } +=
                Declaration(name, kind, km.visibility == Visibility.PRIVATE, exposed)
        }

        val declarationIndex = declarations.flatMap { (file, list) -> list.map { it.name to file } }.groupBy({ it.first }, { it.second })
        for ((path, source) in sourceFiles) {
            val set = references.getOrPut(path) { LinkedHashSet() }
            for (import in source.imports) importReference(path, import, declarationIndex, unresolved)?.let { set += it }
        }

        val filesWithClasses = product.mapTo(HashSet()) { fileOf(it.name) }
        val files = sourceFiles.values.map { source ->
            CodeFile(
                path = source.path,
                declarations = declarations[source.path].orEmpty().sortedBy { it.name },
                references = references[source.path].orEmpty(),
                hasClasses = source.path in filesWithClasses,
                declaresCode = source.declaresCode,
            )
        }
        return CodeModel(files, unresolved)
    }

    private fun importReference(
        path: String,
        import: String,
        declarationIndex: Map<String, List<String>>,
        unresolved: MutableSet<String>,
    ): Reference? {
        if (!import.startsWith("$basePackage.")) return Reference(import, null, ReferenceSource.IMPORT, exact = true)
        val relative = import.removePrefix("$basePackage.")
        var candidate = relative
        while (true) {
            val files = declarationIndex[candidate]
            if (files != null) {
                val file = files.first()
                return if (file == path) null else Reference(candidate, file, ReferenceSource.IMPORT, exact = candidate == relative)
            }
            if ('.' !in candidate) break
            candidate = candidate.substringBeforeLast('.')
        }
        if (relative.split('.').any { it in GENERATED }) {
            return Reference(import, null, ReferenceSource.IMPORT, exact = true)
        }
        unresolved += "$path -> $import"
        return null
    }

    private fun isThrowable(type: BytecodeClass, all: Map<String, BytecodeClass>): Boolean {
        var superName = type.superName
        while (superName != null) {
            val inApp = all[superName] ?: return runCatching {
                Throwable::class.java.isAssignableFrom(Class.forName(superName!!.replace('/', '.'), false, javaClass.classLoader))
            }.getOrDefault(false)
            superName = inApp.superName
        }
        return false
    }

    /** 앱 패키지 아래 경로의 폴더 부분(`core/document/model/`, 앱 패키지 바로 아래면 빈 문자열). */
    private fun packagePathOf(internalName: String): String {
        val folder = internalName.substringBeforeLast('/', "")
        return if (folder == basePath) "" else folder.removePrefix("$basePath/") + "/"
    }

    private fun declarationName(internalName: String, simpleName: String): String {
        val folder = packagePathOf(internalName).trimEnd('/')
        return if (folder.isEmpty()) simpleName else folder.replace('/', '.') + "." + simpleName
    }

    /** 바깥 클래스의 이름 — 중첩 타입은 바깥 클래스로 줄인다(`android/graphics/Paint$Style` → `android.graphics.Paint`). */
    private fun externalName(internalName: String): String {
        val folder = internalName.substringBeforeLast('/', "")
        val outer = internalName.substringAfterLast('/').substringBefore('$')
        return (if (folder.isEmpty()) outer else "$folder/$outer").replace('/', '.')
    }

    companion object {
        /** 빌드가 만들어 소스가 없는 클래스의 이름 — 참조에는 바깥 이름처럼 전체 이름으로 적힌다. */
        val GENERATED: Set<String> = setOf("BuildConfig", "R")
    }
}
