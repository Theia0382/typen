package com.starpiece.typen.architecture

/**
 * 구조 검사가 보는 앱 코드 — 소스 파일마다 무엇을 선언하고 무엇을 쓰는지.
 *
 * 파일은 앱 패키지 아래의 경로(`core/document/model/Document.kt`)로, 선언은 앱 패키지 아래의 이름
 * (`core.document.model.Document`)으로 가리킨다. Gradle 모듈의 자리가 들어가지 않으므로 모듈을 합치거나 옮겨도 이름이 그대로다.
 *
 * @property files 읽은 소스 파일 전부
 * @property unresolved 앱 패키지 안을 가리키지만 선언으로 풀지 못한 참조(`쓰는 파일 -> 대상`). 읽기가 온전하면 비어 있다
 */
internal class CodeModel(val files: List<CodeFile>, val unresolved: Set<String>) {

    private val byName: Map<String, List<Pair<Declaration, CodeFile>>> =
        files.flatMap { file -> file.declarations.map { it to file } }.groupBy { it.first.name }

    /** 이름이 [name] 인 선언. 같은 패키지의 여러 파일에 같은 이름(다른 파일의 오버로드)이 있으면 공개된 것을 먼저 고른다. */
    fun declarationOf(name: String): Declaration? = pick(name)?.first

    /** 이름이 [name] 인 선언이 있는 파일. 고르는 규칙은 [declarationOf] 와 같다. */
    fun fileOf(name: String): CodeFile? = pick(name)?.second

    /** 파일 [path] 에 있는 이름이 [name] 인 선언 — 참조가 대상의 파일을 알 때 같은 이름의 다른 파일 선언과 섞이지 않게 한다. */
    fun declarationIn(path: String, name: String): Declaration? = byName[name]?.firstOrNull { it.second.path == path }?.first

    private fun pick(name: String): Pair<Declaration, CodeFile>? =
        byName[name]?.let { candidates -> candidates.firstOrNull { !it.first.isPrivate } ?: candidates.first() }
}

/**
 * 앱 소스 파일 하나.
 *
 * @property path 앱 패키지 아래의 경로 — 선언한 패키지와 파일 이름으로 만든다
 * @property declarations 이 파일의 최상위 선언
 * @property references 이 파일이 다른 파일 · 바깥 라이브러리에서 쓰는 것
 * @property hasClasses 이 파일에서 나온 클래스 파일이 있는가
 * @property declaresCode 소스에 선언이 있는가(주석 · 패키지 문만 있는 파일은 아니다)
 */
internal class CodeFile(
    val path: String,
    val declarations: List<Declaration>,
    val references: Set<Reference>,
    val hasClasses: Boolean,
    val declaresCode: Boolean,
)

/**
 * 최상위 선언 하나. 중첩 타입 · 동반 객체 · 멤버는 바깥 선언으로 센다.
 *
 * @property name 앱 패키지 아래의 이름. 최상위 함수 · 속성은 파일 클래스(`FooKt`)가 아니라 함수 · 속성의 이름이다
 * @property signatureTypes 공개된 필드 · 메서드 · 상위 타입에 나오는 앱 선언의 이름 — 중첩 타입의 것도 든다
 * @property isInline 인라인 최상위 함수 · 속성인가 — 부르는 쪽 클래스에 호출이 남지 않는다
 */
internal data class Declaration(
    val name: String,
    val kind: DeclarationKind,
    val isPrivate: Boolean,
    val signatureTypes: Set<String> = emptySet(),
    val isInline: Boolean = false,
)

/** 선언의 종류 — Kotlin 메타데이터로 가린다. */
internal enum class DeclarationKind {
    DATA_CLASS, ENUM, VALUE_CLASS, SEALED, INTERFACE, EXCEPTION, DATA_OBJECT, ANNOTATION, TYPE_ALIAS,
    CLASS, OBJECT_WITH_FUNCTIONS, CONSTANT_OBJECT, SERIALIZER_OBJECT,
    COMPOSABLE, FUNCTION, COMPUTED_PROPERTY, CONSTANT;

    /** 모듈의 루트에 둘 수 있는 데이터 · 인터페이스인가. */
    val isRootData: Boolean get() = this in ROOT_DATA

    private companion object {
        val ROOT_DATA = setOf(DATA_CLASS, ENUM, VALUE_CLASS, SEALED, INTERFACE, EXCEPTION, DATA_OBJECT, TYPE_ALIAS)
    }
}

/**
 * 파일이 쓰는 것 하나.
 *
 * @property target 앱 선언이면 그 이름, 바깥이면 패키지를 포함한 이름(`android.graphics.Paint`, `org.koin.compose.KoinApplicationKt`).
 *   빌드가 만든 클래스(`BuildConfig` · `R`)도 바깥처럼 전체 이름으로 적는다
 * @property targetFile 앱 선언이 있는 파일의 경로. 바깥이면 `null`
 * @property exact 선언 자체를 가리키는가. 선언 안의 중첩 타입 · 동반 객체를 가리키면 `false`
 */
internal data class Reference(
    val target: String,
    val targetFile: String?,
    val source: ReferenceSource,
    val exact: Boolean,
)

/** 참조를 찾은 곳. */
internal enum class ReferenceSource {
    /** 컴파일된 클래스 — 타입이 추론되어 소스에 이름이 없는 사용도 보인다. */
    CLASS_FILE,

    /** 소스의 import 줄 — 컴파일하면 사라지는 사용(`const val` · 값 타입)이 보인다. */
    IMPORT,
}
