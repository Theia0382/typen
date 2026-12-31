package com.starpiece.typen.domain

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

/**
 * domain 계층의 플랫폼 독립 게이트 — `app` 모듈의 `domain/` 소스가 Android 프레임워크 · AndroidX · 앱 빌드 산출물
 * (`BuildConfig` · 리소스 `R` · `Manifest`)에 기대지 않음을 소스 스캔으로 봉인한다.
 *
 * domain 은 순수 JVM 단위 테스트로 검증되고 Android 빌드 종류와 무관하게 같은 동작을 해야 한다. 빌드가
 * 생성하는 `BuildConfig` 를 참조하면 빌드 종류(디버그 · 릴리스)에 따라 domain 동작이 갈리고, `R` · `Manifest` 를
 * 참조하면 Android 리소스 빌드 없이는 domain 이 컴파일되지 않는다.
 *
 * # 구조 family (위반 판정)
 *
 * 1. `^import (android|androidx)\.` — 플랫폼 import
 * 2. 주석 줄(`*` · `//` 로 시작) 밖의 정규화된 참조 `\b(android|androidx)\.[a-z]` — import 없이
 *    `android.util.Log.d(…)` 처럼 쓴 참조. domain KDoc 에는 `android.graphics.PointF` 대체 타입 설명 같은
 *    문장이 있으므로 주석 줄은 뺀다
 * 3. `\bBuildConfig\b` — 주석 포함 어디든(이름만 남은 설명도 다시 의존을 부르는 흔적이라 함께 막는다)
 * 4. `\bcom\.starpiece\.typen\.(R|Manifest)\b` — 앱 패키지의 생성 리소스 · 권한 클래스. domain 은 하위
 *    패키지라 import 나 정규화된 이름 없이는 쓸 수 없으므로 이 형태만 보면 된다
 *
 * # 공허 통과 차단
 *
 * - 스캔한 domain `.kt` 파일 수의 하한(60)을 먼저 단언한다 — 경로가 틀려 0 개를 스캔하면 위반 0 이
 *   거짓 통과가 된다
 * - 같은 스캐너 · 정규식이 presentation 의 알려진 import(`UptimeClock.kt` 의
 *   `import android.os.SystemClock`)와 정규화된 참조 · `BuildConfig` · `R` · `Manifest` 샘플 문자열을 잡는지 대조한다
 *
 * 경로는 Gradle 테스트 작업 디렉터리(모듈 루트) 기준 `src/main/java/...` 다. 이 게이트는 빌드가 입력으로
 * 모르는 소스 원문을 읽으므로, 소스만 바꾼 뒤의 재판정은 테스트 태스크를 다시 실행시켜야 한다(`--rerun`).
 */
class DomainPlatformIndependenceGateTest {

    private val domainSourceDir = File("src/main/java/com/starpiece/typen/domain")

    @Test
    fun `domain source tree is scanned`() {
        assertWithMessage("domain .kt 파일 수가 하한 $MIN_DOMAIN_FILES 미만 — 스캔 경로를 확인한다")
            .that(domainKotlinFiles(domainSourceDir).size)
            .isAtLeast(MIN_DOMAIN_FILES)
    }

    @Test
    fun `domain sources reference no Android platform or build artifact`() {
        val violations = domainKotlinFiles(domainSourceDir).flatMap { violationsIn(it) }

        assertWithMessage("domain 의 Android · BuildConfig 참조").that(violations).isEmpty()
    }

    @Test
    fun `scanner detects known platform references outside domain`() {
        val uptimeClock = File("src/main/java/com/starpiece/typen/presentation/compose/screens/layers/UptimeClock.kt")

        assertThat(violationsIn(uptimeClock)).contains("UptimeClock.kt: import android.os.SystemClock")
        assertThat(lineViolation("        android.util.Log.d(TAG, message)")).isTrue()
        assertThat(lineViolation("        if (BuildConfig.DEBUG) {")).isTrue()
        assertThat(lineViolation("import com.starpiece.typen.R")).isTrue()
        assertThat(lineViolation("        val label = com.starpiece.typen.R.string.app_name")).isTrue()
        assertThat(lineViolation("import com.starpiece.typen.Manifest")).isTrue()
        assertThat(lineViolation("import com.starpiece.typen.RecentColorPolicy")).isFalse()
        assertThat(lineViolation(" * Android `android.graphics.PointF` 대체용 도메인 타입")).isFalse()
        assertThat(lineViolation("import com.starpiece.typen.document.model.domain.geometry.CoordinateSystem")).isFalse()
    }

    private fun domainKotlinFiles(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun violationsIn(file: File): List<String> =
        file.readLines()
            .filter { lineViolation(it) }
            .map { "${file.name}: ${it.trim()}" }

    private fun lineViolation(line: String): Boolean {
        val trimmed = line.trimStart()
        val isComment = trimmed.startsWith("*") || trimmed.startsWith("//") || trimmed.startsWith("/*")
        return PLATFORM_IMPORT.containsMatchIn(line) ||
            (!isComment && QUALIFIED_PLATFORM_REFERENCE.containsMatchIn(line)) ||
            BUILD_CONFIG.containsMatchIn(line) ||
            APP_GENERATED_CLASS.containsMatchIn(line)
    }

    private companion object {
        const val MIN_DOMAIN_FILES = 60
        val PLATFORM_IMPORT = Regex("""^import (android|androidx)\.""")
        val QUALIFIED_PLATFORM_REFERENCE = Regex("""\b(android|androidx)\.[a-z]""")
        val BUILD_CONFIG = Regex("""\bBuildConfig\b""")
        val APP_GENERATED_CLASS = Regex("""\bcom\.starpiece\.typen\.(R|Manifest)\b""")
    }
}
