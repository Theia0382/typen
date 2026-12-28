package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Compose 안정성 목록(`config/compose-stability.conf`)의 모든 줄이 어느 모듈의 검사에 걸리는지 본다.
 *
 * 목록이 클래스와 맞는지는 그 클래스의 패키지가 저마다 `ComposeStabilityListTest` 로 본다. 패키지마다 자기 줄만 보므로,
 * 그 검사를 두지 않은 패키지나 없는 패키지의 이름은 아무도 확인하지 않은 채 "바뀌지 않는 값"으로 남는다. 다른 패키지는 목록에
 * 있다는 것만으로 그 클래스를 바뀌지 않는 값으로 보므로 잘못이 번진다.
 */
class ComposeStabilityListOwnerSourceGateTest {

    private val sources = RepositorySources.repository

    /** 목록을 자기 클래스와 대조하는 패키지 — 빌드 파일이 대조를 켠 모듈에 있는 대조 테스트들의 패키지. */
    private val checkedPackages: List<String> by lazy {
        val modules = sources.buildScripts().filterValues { "verifyComposeStabilityList()" in stripKotlinComments(it.readText()) }.keys
        sources.testKotlin()
            .filter { file -> file.name == CHECK_FILE && modules.any { sources.pathOf(file).startsWith("$it/src/test/") } }
            .map { file -> packageDeclarationOf(file.readText()) }
    }

    @Test
    fun `목록의 모든 이름은 그 목록을 검사하는 모듈의 것이다`() {
        val names = listedNames(sources.file(LIST_PATH).readText())
        assertWithMessage("목록에서 읽은 이름").that(names).isNotEmpty()
        assertWithMessage("목록을 검사하는 모듈의 패키지").that(checkedPackages).contains("com.starpiece.typen.core.document")

        assertWithMessage("아무 모듈도 검사하지 않는 이름").that(uncheckedNames(names, checkedPackages)).isEmpty()
    }

    @Test
    fun `대조 - 검사하지 않는 모듈의 이름과 접두만 같은 패키지의 이름을 가른다`() {
        val names = listedNames("// 설명\ncom.starpiece.typen.core.a.X // 꼬리\n\ncom.starpiece.typen.core.ab.Y\ncom.starpiece.typen.domain.Z\n")

        assertThat(uncheckedNames(names, listOf("com.starpiece.typen.core.a")))
            .containsExactly("com.starpiece.typen.core.ab.Y", "com.starpiece.typen.domain.Z")
        assertThat(packageDeclarationOf("// 설명\npackage com.starpiece.typen.core.layout\n\nclass A"))
            .isEqualTo("com.starpiece.typen.core.layout")
    }

    private companion object {
        const val LIST_PATH = "config/compose-stability.conf"
        const val CHECK_FILE = "ComposeStabilityListTest.kt"

        val PACKAGE_DECLARATION = Regex("""^package\s+([\w.]+)""", RegexOption.MULTILINE)

        fun packageDeclarationOf(text: String): String =
            checkNotNull(PACKAGE_DECLARATION.find(stripKotlinComments(text))) { "package 선언이 없다" }.groupValues[1]

        fun listedNames(text: String): List<String> =
            text.lines().map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() }

        fun uncheckedNames(names: List<String>, packages: List<String>): List<String> =
            names.filter { name -> packages.none { name.startsWith("$it.") } }
    }
}
