package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * `BaseTest` 가 이름으로 찾는 수식 엔진 클래스와 필드가 실제로 있는지 본다.
 *
 * `BaseTest` 는 Robolectric 테스트가 실제 엔진을 적재했는지를 클래스 이름으로 확인하고, 그 클래스가 없으면 엔진을 쓰지 않는
 * 모듈로 보고 건너뛴다. 그래서 클래스를 옮기거나 이름을 바꾸고 그 문자열을 고치지 않으면 확인이 모든 모듈에서 조용히 꺼진다.
 */
class BaseTestFormulaEngineNameSourceGateTest {

    private val sources = RepositorySources.repository

    @Test
    fun `BaseTest 가 찾는 엔진 클래스와 적재 기록 필드가 main 소스에 있다`() {
        val baseTest = stripKotlinComments(sources.file(BASE_TEST_PATH).readText())
        val engineClass = checkNotNull(ENGINE_CLASS_NAME.find(baseTest)) { "BaseTest 에서 엔진 클래스 이름을 찾지 못했다" }.groupValues[1]
        val loadedField = checkNotNull(LOADED_FIELD_NAME.find(baseTest)) { "BaseTest 에서 적재 기록 필드 이름을 찾지 못했다" }.groupValues[1]

        val packageName = engineClass.substringBeforeLast('.')
        val simpleName = engineClass.substringAfterLast('.')
        val declaring = sources.mainKotlin().map { stripKotlinComments(it.readText()) }.filter { code ->
            Regex("""(?m)^package ${Regex.escape(packageName)}\s*$""").containsMatchIn(code) &&
                Regex("""(?m)^(?:internal )?object $simpleName\b""").containsMatchIn(code)
        }

        assertWithMessage("$engineClass 를 선언한 main 파일").that(declaring).hasSize(1)
        assertThat(declaring.single()).containsMatch("""\bva[lr] $loadedField\b""")
    }

    private companion object {
        const val BASE_TEST_PATH = "core/testing/src/main/kotlin/com/starpiece/typen/core/testing/BaseTest.kt"
        val ENGINE_CLASS_NAME = Regex("""FORMULA_ENGINE_CLASS = "([\w.]+)"""")
        val LOADED_FIELD_NAME = Regex("""getDeclaredField\("(\w+)"\)""")
    }
}
