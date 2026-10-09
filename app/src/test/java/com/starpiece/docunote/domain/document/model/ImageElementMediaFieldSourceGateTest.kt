package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * [ImageElement.media] 의 운반 강제 소스 게이트.
 *
 * 이미지 element 는 원본 바이트를 [ImageElement.media] 로 가진다. 이 파라미터에 기본값이 있거나 `@Transient`
 * 로 직렬화에서 빠지면, 생성 지점이 바이트 운반을 빠뜨려도 컴파일되고 바이트 없는 element 가 저장에 도달한다 —
 * 그 저장은 media 항목 없이 쓰여 다시 열리지 않는 파일이 된다. 그래서 기본 생성자의 `media` 파라미터는 기본값
 * 없이 선언돼야 하고, 파일 어디에도 `@Transient` 가 없어야 하며, media 없이 element 를 만드는 보조 생성자가
 * 없어야 한다.
 *
 * 판정은 소스 구조로 한다 — 기본 생성자 파라미터 목록(`class ImageElement(` 부터 `) : PageElement` 까지)에서
 * `val media:` 로 시작하는 파라미터 선언을 찾아, 그 선언(다음 최상위 쉼표까지)에 `=` 가 없는지 본다.
 */
class ImageElementMediaFieldSourceGateTest {

    private val source: String by lazy {
        File("src/main/java/com/starpiece/docunote/domain/document/model/ImageElement.kt").readText()
    }

    private val constructorParameters: String by lazy {
        val start = source.indexOf("class ImageElement(")
        val end = source.indexOf(") : PageElement", start)
        assertWithMessage("ImageElement 기본 생성자 선언을 찾지 못했다").that(start >= 0 && end > start).isTrue()
        source.substring(start + "class ImageElement(".length, end)
    }

    @Test
    fun `media 파라미터는 기본값 없이 선언된다`() {
        val declaration = Regex("""(?:@\S+\s+)*val\s+media\s*:[^,]*""").find(constructorParameters)

        assertWithMessage("기본 생성자에 media 파라미터 선언이 없다").that(declaration).isNotNull()
        assertWithMessage("media 파라미터에 기본값이 있다: ${declaration!!.value}")
            .that(declaration.value.contains("=")).isFalse()
    }

    @Test
    fun `ImageElement 소스에 Transient 가 없다`() {
        // 사용 지점 지정자(`@field:`) · 패키지 한정(`@kotlinx.serialization.Transient`) 표기도 같은 어노테이션이다.
        val transient = Regex("""@(?:\w+:)?(?:[\w.]+\.)?Transient\b""").find(source)

        assertWithMessage("ImageElement.kt 에 @Transient 가 있다: ${transient?.value}").that(transient).isNull()
    }

    @Test
    fun `ImageElement 에 보조 생성자가 없다`() {
        // 보조 생성자는 media 없이(참조 키만으로) element 를 만드는 두 번째 생성 경로가 된다.
        val secondary = Regex("""\bconstructor\s*\(""").find(source)

        assertWithMessage("ImageElement.kt 에 보조 생성자가 있다: ${secondary?.value}").that(secondary).isNull()
    }
}
