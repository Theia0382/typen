package com.starpiece.typen.domain.document

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.Page
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.Paragraph
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * Compose 안정성 목록(`config/compose-stability.conf`)이 이 모듈의 불변 값 클래스와 정확히 같은지 본다.
 *
 * Compose 컴파일러는 이 모듈의 클래스를 스스로 판정하지 못하고 목록에 적힌 것만 안정으로 본다. 빠진 클래스가 있으면 화면이
 * 필요 없이 다시 그려지고, 바뀔 수 있는 클래스가 적혀 있으면 값이 바뀌어도 화면이 갱신되지 않는다. 둘 다 컴파일은 된다.
 *
 * # 규칙
 *
 * 목록에 드는 것은 **상태가 있고 모든 필드가 바뀌지 않는 값인 공개 클래스**다. 바뀌지 않는 값은 `final` 이면서 기본형 ·
 * `String` · enum · 같은 조건을 만족하는 클래스인 것이다. 추상 클래스 · 인터페이스 · 예외 · `object` · `value class` 는 뺀다.
 * 컬렉션이나 인터페이스를 쥔 클래스는 들지 않는다 — 실제 값이 바뀌는지 타입으로 알 수 없다.
 *
 * 이 검사는 목록과 규칙의 일치만 본다. Compose 컴파일러가 실제로 안정으로 판정했는지는 컴파일러 보고서로 확인한다.
 */
class ComposeStabilityListTest {

    @Test
    fun `목록이 불변 값 클래스와 같다`() {
        assertWithMessage("config/compose-stability.conf 와 규칙이 고른 클래스가 다르다")
            .that(listedNames()).containsExactlyElementsIn(immutableValueClasses.map { it.canonicalName })
    }

    @Test
    fun `규칙이 불변 값과 그렇지 않은 것을 가른다`() {
        assertThat(immutableValueClasses).contains(PageSettings::class.java)
        assertThat(immutableValueClasses).containsNoneOf(Document::class.java, Page::class.java, Paragraph::class.java)
    }

    private val immutableValueClasses: Set<Class<*>> by lazy {
        val candidates = moduleClasses().filter(::isCandidate)
        // 서로를 필드로 쥔 클래스가 있으므로 모두 넣고 시작해, 조건을 어긴 것을 더 빠지지 않을 때까지 걷어 낸다
        var remaining = candidates.toSet()
        while (true) {
            val kept = remaining.filterTo(mutableSetOf()) { type ->
                stateOf(type).all { Modifier.isFinal(it.modifiers) && isImmutable(it.type, remaining) }
            }
            if (kept.size == remaining.size) break
            remaining = kept
        }
        remaining.filterTo(mutableSetOf()) { stateOf(it).isNotEmpty() }
    }

    private fun isImmutable(type: Class<*>, immutable: Set<Class<*>>): Boolean =
        type.isPrimitive || type == String::class.java || type.isEnum || type in BOXED_TYPES || type in immutable

    /** 인스턴스가 쥔 필드 전부 — 상위 클래스의 것도 든다. */
    private fun stateOf(type: Class<*>) = generateSequence(type) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }.filterNot { Modifier.isStatic(it.modifiers) }.toList()

    private fun isCandidate(type: Class<*>): Boolean =
        Modifier.isPublic(type.modifiers) && !Modifier.isAbstract(type.modifiers) && !type.isEnum && !type.isSynthetic &&
            type.canonicalName != null && !Throwable::class.java.isAssignableFrom(type) &&
            !type.isAnnotationPresent(JvmInline::class.java)

    /** 이 모듈의 컴파일된 main 클래스 전부. */
    private fun moduleClasses(): List<Class<*>> {
        val names = property("typen.composeStability.classes").split(File.pathSeparator).map(::File).flatMap { root ->
            root.walkTopDown().filter { it.extension == "class" }
                .map { it.relativeTo(root).invariantSeparatorsPath.removeSuffix(".class").replace('/', '.') }
        }
        assertWithMessage("컴파일된 클래스를 찾지 못했다").that(names).isNotEmpty()
        return names.map { Class.forName(it, false, javaClass.classLoader) }
    }

    private fun listedNames(): List<String> = File(property("typen.composeStability.list"))
        .readLines().map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() }

    private fun property(name: String): String =
        checkNotNull(System.getProperty(name)) { "system property $name 이 없다 — Gradle 의 :core:document:test 로 돌린다" }

    private companion object {
        val BOXED_TYPES = setOf(
            Boolean::class.javaObjectType, Byte::class.javaObjectType, Short::class.javaObjectType, Int::class.javaObjectType,
            Long::class.javaObjectType, Float::class.javaObjectType, Double::class.javaObjectType, Char::class.javaObjectType,
        )
    }
}
