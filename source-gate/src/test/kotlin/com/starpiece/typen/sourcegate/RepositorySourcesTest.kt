package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** [RepositorySources] 가 모듈을 빠뜨리지 않고, 빠뜨릴 상황이면 실패하는지 본다. */
class RepositorySourcesTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `모든 모듈의 소스가 범위에 들고 앱에 들어가지 않는 모듈의 main 은 빠진다`() {
        write("app/src/main/java/com/starpiece/typen/A.kt")
        write("app/src/test/java/ATest.kt")
        write("app/src/androidTest/java/ADeviceTest.kt")
        write("core/document/src/main/kotlin/com/starpiece/typen/core/document/D.kt")
        write("core/document/src/test/kotlin/DTest.kt")
        write("core/document/src/testFixtures/kotlin/DFixtures.kt")
        write("platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/L.kt")
        write("core/testing/src/main/kotlin/com/starpiece/typen/core/testing/T.kt")
        write("benchmark/src/main/java/B.kt")
        write("source-gate/src/test/kotlin/GateTest.kt")
        write("app/src/main/assets/note.txt")
        val sources = RepositorySources(
            folder.root,
            listOf("app", "benchmark", "core/document", "core/testing", "platform/logging/api", "source-gate"),
        )

        assertThat(sources.mainKotlin().map(sources::pathOf)).containsExactly(
            "app/src/main/java/com/starpiece/typen/A.kt",
            "core/document/src/main/kotlin/com/starpiece/typen/core/document/D.kt",
            "platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/L.kt",
        )
        assertThat(sources.testKotlin().map { it.name })
            .containsExactly("ATest.kt", "DTest.kt", "DFixtures.kt", "GateTest.kt", "T.kt")
        assertThat(sources.androidTestKotlin().map { it.name }).containsExactly("ADeviceTest.kt")
        assertThat(sources.allKotlin()).hasSize(10)
        assertThat(sources.mainKotlin().map(sources::packagePathOf))
            .containsExactly("A.kt", "core/document/D.kt", "platform/logging/api/L.kt")
    }

    @Test
    fun `소스가 없는 모듈이 하나라도 있으면 실패한다`() {
        write("app/src/main/java/A.kt")
        write("app/src/test/java/ATest.kt")
        folder.root.resolve("core/document/src/test").mkdirs()
        val sources = RepositorySources(folder.root, listOf("app", "core/document"))

        assertThat(assertThrows(IllegalStateException::class.java) { sources.mainKotlin() }).hasMessageThat()
            .contains("core/document")
        assertThat(assertThrows(IllegalStateException::class.java) { sources.testKotlin() }).hasMessageThat()
            .contains("core/document")
    }

    @Test
    fun `패키지로 고르면 어느 모듈에 있든 찾고 없는 패키지가 있으면 실패한다`() {
        write("app/src/main/java/com/starpiece/typen/presentation/export/E.kt")
        write("core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/I.kt")
        write("core/rendering/src/main/kotlin/com/starpiece/typen/core/renderingextra/X.kt")
        val sources = RepositorySources(folder.root, listOf("app", "core/rendering"))

        assertThat(sources.mainKotlinIn(listOf("presentation/export", "core/rendering")).map { it.name })
            .containsExactly("E.kt", "I.kt")
        assertThat(
            assertThrows(IllegalStateException::class.java) { sources.mainKotlinIn(listOf("presentation/export", "core/gone")) }
        ).hasMessageThat().contains("core/gone")
    }

    @Test
    fun `순수 Kotlin 모듈은 빌드 파일의 선언으로 가리고 주석 속 언급은 세지 않는다`() {
        write("core/layout/build.gradle.kts", "plugins {\n    id(\"typen.kotlin-module\")\n}\n")
        write("core/ui/build.gradle.kts", "// id(\"typen.kotlin-module\") 이 아니다\nplugins {\n    id(\"typen.android-library\")\n}\n")
        write("source-gate/build.gradle.kts", "plugins {\n    id(\"typen.kotlin-module\")\n}\n")

        assertThat(RepositorySources(folder.root, listOf("core/layout", "core/ui", "source-gate")).pureKotlinModules())
            .containsExactly("core/layout")
    }

    @Test
    fun `테스트 리소스는 모든 모듈의 test 와 테스트 도구 모듈의 main 에서 찾는다`() {
        write("app/src/test/resources/a/r.properties")
        write("app/src/main/resources/r.properties")
        write("core/testing/src/main/resources/r.properties")
        val sources = RepositorySources(folder.root, listOf("app", "core/testing"))

        assertThat(sources.testResources("r.properties").map(sources::pathOf))
            .containsExactly("app/src/test/resources/a/r.properties", "core/testing/src/main/resources/r.properties")
    }

    @Test
    fun `이 저장소의 순수 Kotlin 모듈에 문서 모듈이 들고 앱은 들지 않는다`() {
        assertThat(RepositorySources.repository.pureKotlinModules()).contains("core/document")
        assertThat(RepositorySources.repository.pureKotlinModules()).doesNotContain("app")
    }

    /** 빌드가 넘긴 실제 모듈 목록이 비거나 앱 모듈을 놓치지 않았는지 — 여기가 틀리면 모든 검사가 엉뚱한 곳을 본다. */
    @Test
    fun `이 저장소의 모듈 목록에 앱이 들고 이 검사 모듈의 소스가 보인다`() {
        val sources = RepositorySources.repository

        assertThat(sources.shippingModules).contains("app")
        assertThat(sources.shippingModules).containsNoneIn(RepositorySources.NOT_SHIPPED_MODULES)
        assertThat(sources.testKotlin().map(sources::pathOf)).containsAtLeast(
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RepositorySourcesTest.kt",
            "core/testing/src/main/kotlin/com/starpiece/typen/core/testing/BaseTest.kt",
        )
    }

    private fun write(path: String, text: String = "") {
        folder.root.resolve(path).apply { parentFile!!.mkdirs() }.writeText(text)
    }
}
