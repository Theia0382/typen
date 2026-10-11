package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 획 · 이미지 element 의 원본 키 · LOD 운반 강제 소스 게이트.
 *
 * 획 · 이미지 element 는 원본 대신 원본 키(`body`)와 저용량 상세판(`lod`)을 가진다. 두 파라미터에 기본값이 있으면
 * 생성 지점이 원본 키나 LOD 를 빠뜨려도 컴파일된다 — 원본 키 없는 element 는 저장이 원본을 찾지 못하고, LOD 없는
 * element 는 원본이 메모리에 없을 때 그릴 것이 없다. 그래서 두 element 의 기본 생성자는 `body` · `lod` 를 기본값 없이
 * 선언해야 하고, 파일 어디에도 `@Transient`(직렬화에서 빼려면 기본값이 필요하다)와 보조 생성자(원본 키 · LOD 없이
 * 만드는 두 번째 생성 경로)가 없어야 한다.
 *
 * 판정은 소스 구조로 한다 — 기본 생성자 파라미터 목록(`class X(` 부터 `) : PageElement` 까지)에서 `val body:` ·
 * `val lod:` 파라미터 선언을 찾아, 그 선언(다음 최상위 쉼표까지)에 `=` 가 없는지 본다.
 */
class ElementBodyFieldSourceGateTest {

    private fun source(className: String): String =
        File("src/main/java/com/starpiece/docunote/domain/document/model/$className.kt").readText()

    private fun constructorParameters(className: String): String {
        val source = source(className)
        val start = source.indexOf("class $className(")
        val end = source.indexOf(") : PageElement", start)
        assertWithMessage("$className 기본 생성자 선언을 찾지 못했다").that(start >= 0 && end > start).isTrue()
        return source.substring(start + "class $className(".length, end)
    }

    private fun assertDeclaredWithoutDefault(className: String, parameter: String) {
        val declaration = Regex("""(?:@\S+\s+)*val\s+$parameter\s*:[^,]*""").find(constructorParameters(className))

        assertWithMessage("$className 기본 생성자에 $parameter 파라미터 선언이 없다").that(declaration).isNotNull()
        assertWithMessage("$className 의 $parameter 파라미터에 기본값이 있다: ${declaration!!.value}")
            .that(declaration.value.contains("=")).isFalse()
    }

    @Test
    fun `획과 이미지의 body 와 lod 파라미터는 기본값 없이 선언된다`() {
        for (className in ELEMENTS) {
            assertDeclaredWithoutDefault(className, "body")
            assertDeclaredWithoutDefault(className, "lod")
        }
    }

    @Test
    fun `획과 이미지 소스에 Transient 가 없다`() {
        // 사용 지점 지정자(`@field:`) · 패키지 한정(`@kotlinx.serialization.Transient`) 표기도 같은 어노테이션이다.
        for (className in ELEMENTS) {
            val transient = Regex("""@(?:\w+:)?(?:[\w.]+\.)?Transient\b""").find(source(className))
            assertWithMessage("$className.kt 에 @Transient 가 있다: ${transient?.value}").that(transient).isNull()
        }
    }

    @Test
    fun `획과 이미지에 보조 생성자가 없다`() {
        for (className in ELEMENTS) {
            val secondary = Regex("""\bconstructor\s*\(""").find(source(className))
            assertWithMessage("$className.kt 에 보조 생성자가 있다: ${secondary?.value}").that(secondary).isNull()
        }
    }

    private companion object {
        val ELEMENTS = listOf("StrokeElement", "ImageElement")
    }
}
