package com.starpiece.docunote.presentation

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * presentation · application 계층의 경계 게이트 — 두 계층이 data 계층 구체를 import 하지 않고, Composable 이 Koin 전역
 * 컨텍스트(`GlobalContext`)를 직접 부르지 않는지 소스 구조로 본다.
 *
 * - **data import 0**: presentation · application 은 domain 포트에만 의존한다. data 의 구체(캐시 · 형식 정의 등)가 필요하면
 *   domain 으로 옮기거나 소비 계층이 소유한다
 * - **`GlobalContext` 0**: 화면은 `koinViewModel` · `koinInject` 로 의존성을 받는다. 예외는 Editor 진입 호스트 한 파일 —
 *   Editor 화면 조립 정리(DOCUNOTE-310)가 다룬다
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
    fun `G7a - presentation · application 은 data 계층을 import 하지 않는다`() {
        val violations = sources.flatMap { (path, code) ->
            DATA_IMPORT.findAll(code).map { "$path: ${it.value.trim()}" }.toList()
        }
        assertWithMessage("data 계층 import").that(violations).isEmpty()
    }

    @Test
    fun `G7a - Composable 은 GlobalContext 를 직접 부르지 않는다(Editor 진입 호스트 예외)`() {
        val violations = sources
            .filterKeys { !it.endsWith(GLOBAL_CONTEXT_ALLOWED) }
            .filterValues { GLOBAL_CONTEXT.containsMatchIn(it) }
            .keys
        assertWithMessage("GlobalContext 사용 파일").that(violations).isEmpty()
    }

    @Test
    fun `대조 - 판정식은 import 줄의 data 패키지와 GlobalContext 를 잡고 주석 속 언급은 세지 않는다`() {
        assertThat(DATA_IMPORT.containsMatchIn("import com.starpiece.docunote.data.library.Foo\n")).isTrue()
        assertThat(DATA_IMPORT.containsMatchIn("import com.starpiece.docunote.domain.library.Foo\n")).isFalse()
        assertThat(DATA_IMPORT.containsMatchIn(stripKotlinComments("// import com.starpiece.docunote.data.X\n"))).isFalse()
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

        const val GLOBAL_CONTEXT_ALLOWED = "presentation/compose/screens/editor/EditorScreenHost.kt"

        val DATA_IMPORT = Regex("""(?m)^\s*import\s+com\.starpiece\.docunote\.data\.""")
        val GLOBAL_CONTEXT = Regex("""\bGlobalContext\b""")
    }
}
