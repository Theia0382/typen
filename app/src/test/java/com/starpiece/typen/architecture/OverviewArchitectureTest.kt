package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

/**
 * Overview §4.4 의 의존 표와 수가 배치표 · 예외 목록 · 루트로 갈 이름과 같은지 본다.
 *
 * 예외 목록에 줄을 더하는 것 자체는 검사가 막지 못한다. 그래서 규칙별 줄 수를 문서에 적고 목록과 다르면 실패하게 해, 목록이
 * 늘어난 것이 문서의 변경으로 드러나게 한다. 의존 표도 같다 — 배치표의 의존 표를 바꾸면 문서도 바꿔야 한다.
 */
class OverviewArchitectureTest {

    private val map by lazy {
        val path = checkNotNull(System.getProperty("typen.architecture.overview")) {
            "system property typen.architecture.overview 가 없다 — Gradle 의 :app:testDebugUnitTest 로 돌린다"
        }
        OverviewModuleMap(File(path).readText())
    }

    @Test
    fun `의존 표가 배치표의 의존 표와 같다`() {
        assertThat(map.dependencies()).isEqualTo(ProductCode.layout.dependencies)
    }

    @Test
    fun `규칙별 예외 수가 예외 목록의 줄 수와 같다`() {
        val actual = ArchitectureRules().all.associate { rule -> rule.id to ProductCode.exceptionLines(rule.id).count { it.isNotBlank() } }
        assertWithMessage("Overview §4.4 의 규칙별 예외 수 — 목록을 고쳤으면 문서의 수도 고친다").that(map.exceptionCounts()).isEqualTo(actual)
    }

    @Test
    fun `루트로 갈 이름의 수가 목록의 줄 수와 같다`() {
        assertThat(map.rootNameCount()).isEqualTo(ProductCode.rootNameLines.count { it.isNotBlank() })
    }

    @Test
    fun `손으로 적은 절에서 의존 표와 수를 읽고 꼴이 다르면 실패한다`() {
        val overview = """
            ## 4. 모듈 지도
            ### 4.4 목표 모듈과 구조 검사

            **의존 표** — 설명

            ```text
            a      → 없음
            b/c    → a, b/d
            ```

            | 규칙 | 지키는 것 | 예외 |
            |---|---|---:|
            | `rule-one` | 설명 | 3 |
            | `rule-two` | 설명 | 1,204 |

            | 목록 | 줄 |
            |---|---:|
            | `root-names` | 7 |

            ### 4.5 다음 절
            | 규칙 | 지키는 것 | 예외 |
        """.trimIndent()
        val parsed = OverviewModuleMap(overview)
        assertThat(parsed.dependencies()).isEqualTo(mapOf("a" to emptySet(), "b/c" to setOf("a", "b/d")))
        assertThat(parsed.exceptionCounts()).isEqualTo(mapOf("rule-one" to 3, "rule-two" to 1204))
        assertThat(parsed.rootNameCount()).isEqualTo(7)

        val missing = runCatching { OverviewModuleMap("## 4. 모듈 지도\n").dependencies() }.exceptionOrNull()
        assertThat(missing).isInstanceOf(IllegalStateException::class.java)
        val malformed = runCatching { OverviewModuleMap(overview.replace("a      → 없음", "a 없음")).dependencies() }.exceptionOrNull()
        assertThat(malformed).isInstanceOf(IllegalStateException::class.java)
    }
}
