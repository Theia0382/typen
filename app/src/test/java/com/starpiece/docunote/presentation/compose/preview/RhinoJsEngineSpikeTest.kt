package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.mozilla.javascript.Context

/**
 * 순수 JUnit(비 Robolectric) 환경에서 Rhino 로 결정론 JS 산술을 실행할 수 있는지 실증한다.
 *
 * 디자인 프리뷰 채널의 기하 엔진은 표시 시점 산술을 ES5 서브셋 JS 로 표현하고, 그 산출물을
 * JVM 에서 재실행해 Kotlin 참조 기하와 대조하는 구조를 전제한다. 이 대조가 성립하려면 먼저
 * JVM 테스트 프로세스 안에서 Rhino 로 JS 산술을 인터프리트 모드로 실행할 수 있어야 한다 —
 * 이 클래스는 그 최소 실행 가능성만을 다루고, 엔진 산술 자체의 정확성이나 이식 동등성은
 * 다루지 않는다(별도 스위트의 몫).
 *
 * `Context.setOptimizationLevel(-1)` 로 인터프리트 모드를 강제한다 — 이 모드는 런타임
 * bytecode 생성을 우회하므로, 이후 Robolectric classloader 환경(별도 클래스)과의 상호작용
 * 여부를 좁게 확인할 수 있다.
 */
class RhinoJsEngineSpikeTest {

    /**
     * `org.mozilla.javascript.Context` 를 적재한 클래스가 mavenCentral 에서 resolve 된
     * 실 jar 로부터 왔음을 그 jar 의 `CodeSource` 위치와 실 byte 크기로 확인한다.
     *
     * 이 테스트가 컴파일·실행된다는 사실 자체가 의존성 resolve 성공의 1차 증거이고,
     * 여기서는 그 jar 실체(byte 계측)를 추가로 실측해 남긴다 — resolve 실패를 안전망 없이
     * 통과시키는 일이 없도록, jar 위치를 얻지 못하면 즉시 실패한다.
     */
    @Test
    fun `Rhino Context 클래스가 실 jar 에서 resolve 되어 byte 계측이 가능하다`() {
        val codeSource = Context::class.java.protectionDomain?.codeSource
        assertWithMessage("Context 클래스의 CodeSource 를 얻을 수 없다 — resolve 실패로 간주한다")
            .that(codeSource).isNotNull()

        val location = requireNotNull(codeSource).location
        assertWithMessage("Context 클래스의 코드 위치(jar) 를 얻을 수 없다").that(location).isNotNull()

        val jarFile = java.io.File(requireNotNull(location).toURI())
        assertWithMessage("resolve 된 Rhino jar 파일이 실재하지 않는다: $jarFile").that(jarFile.exists()).isTrue()

        val byteSize = jarFile.length()
        assertWithMessage("resolve 된 Rhino jar 의 크기가 0 이하다 — 빈 파일 resolve 는 성공으로 간주하지 않는다")
            .that(byteSize).isGreaterThan(0L)

        println("[RhinoJsEngineSpikeTest] resolve 된 jar=$jarFile byteSize=$byteSize")
    }

    /**
     * `Context.enter()` → 인터프리트 모드(`optimizationLevel = -1`) → ES5 산술 스크립트 평가 →
     * 반환값이 `java.lang.Double` 이고, 독립적으로 손계산한 IEEE754 기대값과 정확히(tolerance
     * 없이) 일치하는지 확인한다.
     *
     * 스크립트에 쓰인 `Math.floor|max|min` 은 결정론 서브셋의 허용 함수와 동일 계열이다 —
     * 이 스크립트가 이 서브셋의 최종 명세는 아니며, 여기서는 그런 함수를 포함한 산술이
     * Rhino 인터프리트 모드에서 실행 가능함만을 실증한다. `17.0/5.0 = 3.4` 자체는 double 로
     * 정확 표현되지 않지만(3.3999…), `floor` 결과 3.0 과 이후 tolerance 0 비교에 참여하는
     * 값들(3.0/6.0/3.5/4.0/5.5)은 전부 정확 표현되는 값이라 반올림 오차 없이 최종값 5.5 로
     * 수렴한다 — tolerance 0 대조가 정당한 이유다.
     */
    @Test
    fun `Context enter 인터프리트 모드로 ES5 산술을 평가하면 java lang Double 반환값이 기대 IEEE754 값과 정확히 일치한다`() {
        val script = "Math.floor(17.0 / 5.0) * 2.0 + Math.max(3.5, 1.2) - Math.min(10.0, 4.0);"
        val expected = 5.5 // 손계산: floor(3.4)=3.0, 3.0*2.0=6.0, max(3.5,1.2)=3.5, min(10.0,4.0)=4.0, 6.0+3.5-4.0=5.5

        val context = Context.enter()
        val result: Any
        try {
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            result = context.evaluateString(scope, script, "rhino-spike-s1g2", 1, null)
        } finally {
            Context.exit()
        }

        assertWithMessage("Rhino 평가 결과 타입이 java.lang.Double 이 아니다: ${result::class.java.name}")
            .that(result).isInstanceOf(java.lang.Double::class.java)
        assertThat(result as Double).isEqualTo(expected)
    }
}
