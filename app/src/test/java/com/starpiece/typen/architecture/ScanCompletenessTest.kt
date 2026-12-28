package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 빈 통과의 조짐을 일부러 만든 입력으로 하나씩 본다. 실제 저장소에서의 확인은 저장소의 구조 검사가 한다. */
class ScanCompletenessTest {

    private val layout = ModuleLayout(
        basePackage = "app",
        placements = listOf(Placement("old/", Place("alpha", layer = Layer.DOMAIN))),
        dependencies = mapOf("alpha" to emptySet(), "beta" to emptySet()),
        rootNames = emptySet(),
        entityModule = "alpha",
        entities = emptySet(),
        rootClasses = emptySet(),
        entryPoints = setOf("Main.kt"),
    )

    private fun file(path: String, hasClasses: Boolean = true, declaresCode: Boolean = true) =
        CodeFile(path, emptyList(), emptySet(), hasClasses, declaresCode)

    private val complete = listOf(file("Main.kt"), file("old/A.kt"), file("beta/B.kt"))

    @Test
    fun `모든 조건을 채우면 조짐이 없다`() {
        assertThat(ScanCompleteness(CodeModel(complete, emptySet()), layout).problems()).isEmpty()
    }

    @Test
    fun `읽은 파일이 없으면 조짐이다`() {
        assertThat(ScanCompleteness(CodeModel(emptyList(), emptySet()), layout).problems()).containsExactly("읽은 소스 파일이 없다")
    }

    @Test
    fun `배치되지 않은 파일은 조짐이다`() {
        val files = complete + file("gamma/C.kt") + file("Stray.kt") + file("beta/nested/D.kt")
        assertThat(ScanCompleteness(CodeModel(files, emptySet()), layout).problems()).containsExactly(
            "배치되지 않은 파일: gamma/C.kt",
            "배치되지 않은 파일: Stray.kt",
            "배치되지 않은 파일: beta/nested/D.kt",
        )
    }

    @Test
    fun `배치 줄의 모듈이 의존 표에 없으면 그 줄의 파일은 배치되지 않은 것이다`() {
        val stray = ModuleLayout(
            basePackage = "app",
            placements = listOf(Placement("old/", Place("gamma", layer = Layer.DOMAIN))),
            dependencies = layout.dependencies,
            rootNames = emptySet(),
            entityModule = "alpha",
            entities = emptySet(),
            rootClasses = emptySet(),
            entryPoints = setOf("Main.kt"),
        )
        assertThat(ScanCompleteness(CodeModel(complete, emptySet()), stray).problems())
            .containsExactly("배치되지 않은 파일: old/A.kt", "클래스가 없는 모듈: alpha")
    }

    @Test
    fun `하위 모듈을 가진 모듈 바로 아래의 층 폴더는 배치되지 않고 하위 모듈의 층 폴더와 루트는 배치된다`() {
        val withSubmodules = ModuleLayout(
            basePackage = "app",
            placements = emptyList(),
            dependencies = mapOf("doc" to emptySet(), "doc/model" to emptySet()),
            rootNames = emptySet(),
            entityModule = "doc",
            entities = emptySet(),
            rootClasses = emptySet(),
            entryPoints = emptySet(),
        )
        assertThat(withSubmodules.placeOf("doc/domain/Index.kt")).isNull()
        assertThat(withSubmodules.placeOf("doc/Session.kt")).isEqualTo(Place("doc", isRoot = true))
        assertThat(withSubmodules.placeOf("doc/model/domain/Rules.kt")).isEqualTo(Place("doc", "model", Layer.DOMAIN))
        assertThat(layout.placeOf("beta/domain/B.kt")).isEqualTo(Place("beta", layer = Layer.DOMAIN))
    }

    @Test
    fun `옮기지 않은 패키지의 줄도 하위 모듈을 가진 모듈의 층에는 배치하지 않는다`() {
        val withSubmodules = ModuleLayout(
            basePackage = "app",
            placements = listOf(
                Placement("old/parent/", Place("doc", layer = Layer.DOMAIN)),
                Placement("old/model/", Place("doc", "model", Layer.DOMAIN)),
            ),
            dependencies = mapOf("doc" to emptySet(), "doc/model" to emptySet()),
            rootNames = emptySet(),
            entityModule = "doc",
            entities = emptySet(),
            rootClasses = emptySet(),
            entryPoints = emptySet(),
        )
        assertThat(withSubmodules.placeOf("old/parent/Index.kt")).isNull()
        assertThat(withSubmodules.placeOf("old/model/Rules.kt")).isEqualTo(Place("doc", "model", Layer.DOMAIN))
    }

    @Test
    fun `선언이 있는데 클래스가 없는 소스는 조짐이고 선언 없는 소스는 아니다`() {
        val files = complete + file("beta/Lost.kt", hasClasses = false) + file("beta/Empty.kt", hasClasses = false, declaresCode = false)
        assertThat(ScanCompleteness(CodeModel(files, emptySet()), layout).problems()).containsExactly("클래스가 없는 소스: beta/Lost.kt")
    }

    @Test
    fun `클래스가 있는 파일이 없는 모듈은 조짐이다`() {
        val files = listOf(file("Main.kt"), file("old/A.kt"), file("beta/B.kt", hasClasses = false, declaresCode = false))
        assertThat(ScanCompleteness(CodeModel(files, emptySet()), layout).problems()).containsExactly("클래스가 없는 모듈: beta")
    }

    @Test
    fun `맞는 파일이 없는 배치 줄은 조짐이다`() {
        val files = listOf(file("Main.kt"), file("alpha/A.kt"), file("beta/B.kt"))
        assertThat(ScanCompleteness(CodeModel(files, emptySet()), layout).problems()).containsExactly("맞는 파일이 없는 배치: old/")
    }

    @Test
    fun `풀지 못한 참조는 조짐이다`() {
        assertThat(ScanCompleteness(CodeModel(complete, setOf("beta/B.kt -> app/Gone")), layout).problems())
            .containsExactly("풀지 못한 참조: beta/B.kt -> app/Gone")
    }
}
