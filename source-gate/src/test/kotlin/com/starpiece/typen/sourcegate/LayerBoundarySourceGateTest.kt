package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 계층 경계 게이트 — 저장소 구현(data 계층과 저장 모듈)과 조립 루트(di 패키지)를 아무나 참조하지 않고, Composable 이 Koin
 * 전역 컨텍스트(`GlobalContext`)를 직접 부르지 않는지 소스 구조로 본다.
 *
 * - **저장소 구현 참조 0**: data 패키지와 `core.storage` 의 이름은 import 줄에도, 코드 안 완전한 이름으로도 나오지 않는다. 화면과
 *   application 은 domain 포트에만 의존한다. 구체(캐시 · 형식 정의 등)가 필요하면 domain 으로 옮기거나 소비 계층이 소유한다
 * - **di 참조 0**: di 패키지는 조립 루트라 나머지를 모두 알지만(그 방향만 허용), 나머지는 di 를 모른다 — 화면이 쓰는 런타임
 *   타입(편집 화면 의존 묶음 · 편집 scope qualifier)은 그 소비 계층에 둔다
 * - **`GlobalContext` 0**: 화면은 `koinViewModel` · `koinInject` 로 의존성을 받고, 편집 scope 생성처럼 Koin 자체가
 *   필요하면 Compose 문맥의 `getKoin()` 을 쓴다
 *
 * 범위는 앱에 들어가는 모든 모듈의 main 소스에서 저장소 구현과 조립 루트 자신([EXEMPT])을 뺀 나머지다. 볼 곳이 아니라 뺄 곳을
 * 적으므로 코드가 새 모듈로 옮겨 가도 저절로 범위에 남는다. 판정 전에 주석을 걷어낸다([stripKotlinComments]).
 */
class LayerBoundarySourceGateTest {

    private val sources: Map<String, String> by lazy {
        RepositorySources.repository.run {
            mainKotlin().filterNot { file -> EXEMPT.any { packagePathOf(file).startsWith(it) } }
                .associate { pathOf(it) to stripKotlinComments(it.readText()) }
        }
    }

    @Test
    fun `스캔 범위가 비어 있지 않고 앱의 화면과 application 이 든다`() {
        assertWithMessage("스캔 파일 수").that(sources.size).isAtLeast(MIN_SCANNED_FILES)
        for (layer in listOf("presentation", "application")) {
            assertWithMessage("$layer 의 파일").that(sources.keys.filter { "/typen/$layer/" in it }).isNotEmpty()
        }
    }

    @Test
    fun `뺀 자리는 모두 실제로 있다`() {
        val paths = RepositorySources.repository.run { mainKotlin().map(::packagePathOf) }
        for (prefix in EXEMPT) assertWithMessage("$prefix 아래의 파일").that(paths.filter { it.startsWith(prefix) }).isNotEmpty()
    }

    @Test
    fun `G7a - 저장소 구현과 조립 루트 밖에서는 저장소 구현을 참조하지 않는다`() {
        val violations = sources.flatMap { (path, code) ->
            DATA_REFERENCE.findAll(code).map { "$path: ${it.value.trim()}" }.toList()
        }
        assertWithMessage("저장소 구현 참조").that(violations).isEmpty()
    }

    @Test
    fun `G7a - 조립 루트 밖에서는 di 패키지를 참조하지 않는다`() {
        val violations = sources.flatMap { (path, code) ->
            DI_REFERENCE.findAll(code).map { "$path: ${it.value.trim()}" }.toList()
        }
        assertWithMessage("di 패키지 참조 — 조립 루트가 나머지를 아는 방향만 허용한다").that(violations).isEmpty()
    }

    @Test
    fun `대조 - 같은 스캔이 domain import 줄을 실제로 읽는다`() {
        val domainImports = sources.values.sumOf { code -> DOMAIN_IMPORT.findAll(code).count() }
        assertWithMessage("스캔한 소스의 domain import 줄 수 — 0 이면 스캐너가 import 줄을 읽지 못한 것이다")
            .that(domainImports).isAtLeast(1)
    }

    @Test
    fun `G7a - Composable 은 GlobalContext 를 직접 부르지 않는다`() {
        val violations = sources.filterValues { GLOBAL_CONTEXT.containsMatchIn(it) }.keys
        assertWithMessage("GlobalContext 사용 파일").that(violations).isEmpty()
    }

    @Test
    fun `대조 - 판정식은 data · di 패키지의 import 줄 · 코드 속 완전한 이름과 GlobalContext 를 잡고 주석 속 언급은 세지 않는다`() {
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.typen.data.library.Foo\n")).isTrue()
        assertThat(DATA_REFERENCE.containsMatchIn("val x = com.starpiece.typen.data.library.Foo()\n")).isTrue()
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.typen.core.storage.file.Foo\n")).isTrue()
        assertThat(DATA_REFERENCE.containsMatchIn("val x = com.starpiece.typen.core.storage.Foo()\n")).isTrue()
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.typen.core.document.Foo\n")).isFalse()
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.typen.domain.library.Foo\n")).isFalse()
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.typen.database.Foo\n")).isFalse()
        assertThat(DATA_REFERENCE.containsMatchIn(stripKotlinComments("// import com.starpiece.typen.data.X\n"))).isFalse()
        assertThat(DATA_REFERENCE.containsMatchIn(stripKotlinComments("/** [com.starpiece.typen.data.X] */ val y = 1"))).isFalse()
        assertThat(DI_REFERENCE.containsMatchIn("import com.starpiece.typen.di.EditorDependencies\n")).isTrue()
        assertThat(DI_REFERENCE.containsMatchIn("val q = com.starpiece.typen.di.EDITOR_SCOPE_QUALIFIER\n")).isTrue()
        assertThat(DI_REFERENCE.containsMatchIn("import com.starpiece.typen.digest.Foo\n")).isFalse()
        assertThat(DI_REFERENCE.containsMatchIn(stripKotlinComments("/** [com.starpiece.typen.di.EditorDependencies] */ val z = 1"))).isFalse()
        assertThat(GLOBAL_CONTEXT.containsMatchIn("val koin = GlobalContext.get()")).isTrue()
        assertThat(GLOBAL_CONTEXT.containsMatchIn(stripKotlinComments("/** [GlobalContext] */ val x = 1"))).isFalse()
    }

    private companion object {
        /** 저장소 구현과 조립 루트 — 앱 패키지 아래 경로의 머리. */
        val EXEMPT = listOf("core/storage/", "data/", "di/", "TypenApplication.kt")

        /** 스캔 파일 수 하한(실측 수의 여유 — 범위가 통째로 비는 공허 통과만 막는다). */
        const val MIN_SCANNED_FILES = 400

        /** 저장소 구현의 이름 — import 줄과 코드 속 완전한 이름 모두(주석은 판정 전에 걷는다). */
        val DATA_REFERENCE = Regex("""\bcom\.starpiece\.typen\.(?:data|core\.storage)\.""")
        /** di 패키지(조립 루트)의 이름 — import 줄과 코드 속 완전한 이름 모두. */
        val DI_REFERENCE = Regex("""\bcom\.starpiece\.typen\.di\.""")
        val DOMAIN_IMPORT = Regex("""(?m)^import com\.starpiece\.typen\.domain\.""")
        val GLOBAL_CONTEXT = Regex("""\bGlobalContext\b""")
    }
}
