package com.starpiece.typen.domain.document.body

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 본문 키의 정체성 규칙 소스 게이트.
 *
 * 저장소는 키를 약한 정체성 맵으로 쥐고 비트맵 캐시는 키 인스턴스로 hit 를 가른다 — 키가 값 비교를 하거나 발급 자리
 * 밖에서 만들어지면 "같은 키 = 같은 원본" 이 조용히 깨진다(다른 원본이 같은 키로 묶이거나, 한 원본이 다른 키로 갈라져
 * 고정이 풀린다). 이 성질은 실행 테스트로는 위반을 찾아내기 어려워 소스 텍스트로 잠근다.
 *
 * - [BodyKey] 와 하위 클래스는 `equals` · `hashCode` 를 재정의하지 않고, 그것을 생성하는 `data` · `value` 클래스도 아니다.
 * - 키 생성자(`StrokeBodyKey(` · `MediaBodyKey(`)와 [BodyKey] 상속은 `BodyKey.kt` 밖에 없다 — 발급은 [BodyKeys] 하나.
 *   생성자가 `internal` 이고 [BodyKey] 가 봉인 타입이라 다른 모듈은 컴파일되지 않으므로, 이 모듈의 소스만 본다.
 */
class BodyKeySourceGateTest {

    private val keySource: String by lazy { File(KEY_SOURCE_PATH).readText() }

    @Test
    fun bodyKeys_doNotOverrideEquality() {
        assertWithMessage("BodyKey.kt 에서 키 선언을 찾지 못했다(경로 · 작업 디렉터리 확인)")
            .that(keySource).containsMatch("""sealed\s+class\s+BodyKey\b""")
        assertWithMessage("BodyKey.kt 에 equals / hashCode 재정의가 있다 — 키 비교는 인스턴스 정체성이어야 한다")
            .that(keySource).doesNotContainMatch("""fun\s+(equals|hashCode)\s*\(""")
        assertWithMessage("BodyKey.kt 에 data / value 클래스가 있다 — equals · hashCode 가 생성되어 키 비교가 값 비교가 된다")
            .that(keySource).doesNotContainMatch("""\b(data|value)\s+class\b""")
    }

    @Test
    fun bodyKeys_areConstructedOnlyInTheKeyFile() {
        val construction = Regex("""\b(StrokeBodyKey|MediaBodyKey)\s*\(|:\s*BodyKey\s*\(\s*\)""")
        val scanned = File(MAIN_SOURCE_ROOT).walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.path.replace('\\', '/') != KEY_SOURCE_PATH }
            .toList()
        assertWithMessage("스캔 루트 $MAIN_SOURCE_ROOT 에서 .kt 파일을 찾지 못했다(경로 · 작업 디렉터리 확인)")
            .that(scanned.size).isAtLeast(MIN_SCANNED_FILES)
        val offenders = scanned
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (construction.containsMatchIn(line)) "${file.path}:${index + 1}: ${line.trim()}" else null
                }
            }

        assertWithMessage("본문 키를 BodyKey.kt 밖에서 만들거나 상속한다 — 발급은 BodyKeys 로만 한다")
            .that(offenders).isEmpty()
    }

    private companion object {
        private const val MAIN_SOURCE_ROOT = "src/main/kotlin"
        private const val KEY_SOURCE_PATH = "src/main/kotlin/com/starpiece/typen/domain/document/body/BodyKey.kt"

        /** 스캔한 생산 `.kt` 파일 수의 하한 — 루트가 빗나가 빈 스캔이 통과하는 것을 막는다. */
        private const val MIN_SCANNED_FILES = 60
    }
}
