package com.starpiece.typen.sourcegate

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
 * - `BodyKey` 와 하위 클래스는 `equals` · `hashCode` 를 재정의하지 않고, 그것을 생성하는 `data` · `value` 클래스도 아니다.
 * - 키 생성자(`StrokeBodyKey(` · `MediaBodyKey(`)와 `BodyKey` 상속은 `BodyKey.kt` 밖에 없다 — 발급은 그 파일의 `BodyKey` companion · `BodyKeyInterner` 구현뿐.
 *   생성자가 `internal` 이어도 같은 Gradle 모듈 안에서는 막히지 않으므로 앱에 들어가는 모든 모듈의 main 소스를 본다.
 *   판정은 줄 원문이다 — 주석 속 생성 호출도 잡는다.
 */
class BodyKeySourceGateTest {

    private val sources = RepositorySources.repository

    private val keyFile: File by lazy { sources.mainKotlinIn(listOf(KEY_PACKAGE)).single { it.name == KEY_FILE_NAME } }

    private val keySource: String by lazy { keyFile.readText() }

    @Test
    fun bodyKeys_doNotOverrideEquality() {
        assertWithMessage("BodyKey.kt 에서 키 선언을 찾지 못했다(경로 확인)")
            .that(keySource).containsMatch("""sealed\s+class\s+BodyKey\b""")
        assertWithMessage("BodyKey.kt 에 equals / hashCode 재정의가 있다 — 키 비교는 인스턴스 정체성이어야 한다")
            .that(keySource).doesNotContainMatch("""fun\s+(equals|hashCode)\s*\(""")
        assertWithMessage("BodyKey.kt 에 data / value 클래스가 있다 — equals · hashCode 가 생성되어 키 비교가 값 비교가 된다")
            .that(keySource).doesNotContainMatch("""\b(data|value)\s+class\b""")
    }

    @Test
    fun bodyKeys_areConstructedOnlyInTheKeyFile() {
        val construction = Regex("""\b(StrokeBodyKey|MediaBodyKey)\s*\(|:\s*BodyKey\s*\(\s*\)""")
        val scanned = sources.mainKotlin().filter { it != keyFile }
        assertWithMessage("앱에 들어가는 모든 모듈의 main 소스에서 스캔한 .kt 파일 수")
            .that(scanned.size).isAtLeast(MIN_SCANNED_FILES)
        val offenders = scanned
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (construction.containsMatchIn(line)) "${sources.pathOf(file)}:${index + 1}: ${line.trim()}" else null
                }
            }

        assertWithMessage("본문 키를 BodyKey.kt 밖에서 만들거나 상속한다 — 발급은 BodyKey.kt 안에서만 한다")
            .that(offenders).isEmpty()
    }

    private companion object {
        /** 키 파일의 패키지(앱 패키지 아래 경로)와 이름. */
        const val KEY_PACKAGE = "core/document/body"
        const val KEY_FILE_NAME = "BodyKey.kt"

        /** 스캔한 생산 `.kt` 파일 수의 하한 — 실측 577(키 파일 제외)의 여유. 범위가 문서 모델(85)로 좁아지거나 통째로 비는 것을 막는다. */
        const val MIN_SCANNED_FILES = 400
    }
}
