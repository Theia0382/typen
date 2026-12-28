package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** 이 저장소에서 구조 검사가 빈 범위로 통과하지 않는지 본다 — 조건의 정의는 [ScanCompleteness]. */
class ArchitectureScanTest {

    private val code = ProductCode.model
    private val layout = ProductCode.layout

    @Test
    fun `빈 통과의 조짐이 없다`() {
        assertWithMessage("빈 통과의 조짐").that(ScanCompleteness(code, layout).problems()).isEmpty()
    }

    @Test
    fun `제품 모듈을 모두 읽는다`() {
        val modules = ProductCode.moduleDirs.map { it.name }
        assertThat(modules).containsAtLeast("app", "document", "rendering")
        assertThat(code.files.size).isAtLeast(MIN_PRODUCT_FILES)
    }

    @Test
    fun `배치표의 엔티티와 원본 클래스는 있는 선언이다`() {
        val missing = (layout.entities + layout.rootClasses).filter { code.declarationOf(it) == null }
        assertThat(missing).isEmpty()
    }

    /**
     * 제품 소스는 `src/main` 에만 있다. 구조 검사는 debug 로 컴파일한 클래스와 `src/main` 의 소스만 읽으므로, 다른 소스 폴더에
     * 제품 코드가 생기면 그 코드는 검사받지 않는다. `src/debug` 는 미리보기만 두는 자리라 받아들인다 — 앱에 들어가지 않는
     * 개발 도구라 구조 검사의 대상이 아니고, 미리보기만 담는지는 [PreviewOnlySource] 가 본다.
     */
    @Test
    fun `제품 소스 폴더는 main 이고 그 밖에는 테스트와 미리보기뿐이다`() {
        val folders = ProductCode.moduleDirs.flatMap { module ->
            module.resolve("src").listFiles().orEmpty()
                .filter { folder -> folder.isDirectory && folder.walkTopDown().any { it.isFile && it.extension == "kt" } }
                .map { "${module.name}/src/${it.name}" }
        }
        val unexpected = folders.filter { it.substringAfterLast('/') !in ALLOWED_SOURCE_SETS }
        assertThat(folders.filter { it.endsWith("/src/main") }).isNotEmpty()
        assertThat(unexpected).isEmpty()
    }

    @Test
    fun `디버그 소스에는 미리보기만 둔다`() {
        val check = PreviewOnlySource()
        assertThat(ProductCode.debugFiles.flatMap { check.problems(it) }).isEmpty()
    }

    private companion object {
        /** 제품 소스 파일 수의 하한 — 범위가 통째로 비는 것만 막는다(모듈이 빠진 것은 모듈마다 본다). */
        const val MIN_PRODUCT_FILES = 500

        val ALLOWED_SOURCE_SETS = setOf("main", "debug", "test", "testFixtures", "androidTest")
    }
}
