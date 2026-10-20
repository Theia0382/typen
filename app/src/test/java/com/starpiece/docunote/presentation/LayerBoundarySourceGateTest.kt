package com.starpiece.docunote.presentation

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * presentation · application 계층의 경계 게이트 — 두 계층이 data 계층 구체와 조립 루트(di 패키지)를 참조하지 않고,
 * Composable 이 Koin 전역 컨텍스트(`GlobalContext`)를 직접 부르지 않는지 소스 구조로 본다.
 *
 * - **data 참조 0**: presentation · application 은 domain 포트에만 의존한다. data 패키지 이름은 import 줄에도, 코드 안
 *   완전한 이름으로도 나오지 않는다. data 의 구체(캐시 · 형식 정의 등)가 필요하면 domain 으로 옮기거나 소비 계층이 소유한다
 * - **di 참조 0**: di 패키지는 조립 루트라 presentation 구현을 알지만(그 방향만 허용), presentation · application 은
 *   di 를 모른다 — 화면이 쓰는 런타임 타입(편집 화면 의존 묶음 · 편집 scope qualifier)은 그 소비 계층에 둔다
 * - **`GlobalContext` 0**: 화면은 `koinViewModel` · `koinInject` 로 의존성을 받고, 편집 scope 생성처럼 Koin 자체가
 *   필요하면 Compose 문맥의 `getKoin()` 을 쓴다
 *
 * 판정 전에 주석을 걷어낸다([stripKotlinComments]). 스캔 범위가 비어 공허하게 통과하지 않도록 파일 수 하한을 먼저 단언한다.
 */
class LayerBoundarySourceGateTest {

    private val sources: Map<String, String> by lazy {
        SCAN_ROOTS.flatMap { root ->
            File(root).walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .map { it.invariantSeparatorsPath to stripKotlinComments(it.readText()) }
                .toList()
        }.toMap()
    }

    @Test
    fun `스캔 범위가 비어 있지 않다`() {
        assertWithMessage("presentation · application 스캔 파일 수").that(sources.size).isAtLeast(MIN_SCANNED_FILES)
    }

    @Test
    fun `G7a - presentation · application 은 data 계층을 참조하지 않는다`() {
        val violations = sources.flatMap { (path, code) ->
            DATA_REFERENCE.findAll(code).map { "$path: ${it.value.trim()}" }.toList()
        }
        assertWithMessage("data 계층 참조").that(violations).isEmpty()
    }

    @Test
    fun `G7a - presentation · application 은 di 패키지를 참조하지 않는다`() {
        val violations = sources.flatMap { (path, code) ->
            DI_REFERENCE.findAll(code).map { "$path: ${it.value.trim()}" }.toList()
        }
        assertWithMessage("di 패키지 참조 — 조립 루트가 presentation 을 아는 방향만 허용한다").that(violations).isEmpty()
    }

    @Test
    fun `대조 - 같은 스캔이 presentation · application 의 domain import 줄을 실제로 읽는다`() {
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
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.docunote.data.library.Foo\n")).isTrue()
        assertThat(DATA_REFERENCE.containsMatchIn("val x = com.starpiece.docunote.data.library.Foo()\n")).isTrue()
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.docunote.domain.library.Foo\n")).isFalse()
        assertThat(DATA_REFERENCE.containsMatchIn("import com.starpiece.docunote.database.Foo\n")).isFalse()
        assertThat(DATA_REFERENCE.containsMatchIn(stripKotlinComments("// import com.starpiece.docunote.data.X\n"))).isFalse()
        assertThat(DATA_REFERENCE.containsMatchIn(stripKotlinComments("/** [com.starpiece.docunote.data.X] */ val y = 1"))).isFalse()
        assertThat(DI_REFERENCE.containsMatchIn("import com.starpiece.docunote.di.EditorDependencies\n")).isTrue()
        assertThat(DI_REFERENCE.containsMatchIn("val q = com.starpiece.docunote.di.EDITOR_SCOPE_QUALIFIER\n")).isTrue()
        assertThat(DI_REFERENCE.containsMatchIn("import com.starpiece.docunote.digest.Foo\n")).isFalse()
        assertThat(DI_REFERENCE.containsMatchIn(stripKotlinComments("/** [com.starpiece.docunote.di.EditorDependencies] */ val z = 1"))).isFalse()
        assertThat(GLOBAL_CONTEXT.containsMatchIn("val koin = GlobalContext.get()")).isTrue()
        assertThat(GLOBAL_CONTEXT.containsMatchIn(stripKotlinComments("/** [GlobalContext] */ val x = 1"))).isFalse()
    }

    private companion object {
        val SCAN_ROOTS = listOf(
            "src/main/java/com/starpiece/docunote/presentation",
            "src/main/java/com/starpiece/docunote/application",
        )

        /** 스캔 파일 수 하한(실측 수의 여유 — 범위가 통째로 비는 공허 통과만 막는다). */
        const val MIN_SCANNED_FILES = 200

        /** data 패키지의 이름 — import 줄과 코드 속 완전한 이름 모두(주석은 판정 전에 걷는다). */
        val DATA_REFERENCE = Regex("""\bcom\.starpiece\.docunote\.data\.""")
        /** di 패키지(조립 루트)의 이름 — import 줄과 코드 속 완전한 이름 모두. */
        val DI_REFERENCE = Regex("""\bcom\.starpiece\.docunote\.di\.""")
        val DOMAIN_IMPORT = Regex("""(?m)^import com\.starpiece\.docunote\.domain\.""")
        val GLOBAL_CONTEXT = Regex("""\bGlobalContext\b""")
    }
}
