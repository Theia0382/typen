package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 플랫폼 로그 참조 위치 소스 게이트 — 앱의 로그가 모두 출력 지점 `AndroidLogger` 하나를 지나는가.
 *
 * 빌드별로 어느 수준을 내보낼지는 `AndroidLogger.kt` 의 출력 판정 한 곳이 정한다. 그 판정을 우회하는 길을 소스
 * 형태로 막는다:
 *
 * 1. `android.util.Log` 를 import(별칭 · 와일드카드 포함)하거나 완전한 이름으로 부르는 파일은 `AndroidLogger.kt` 하나다
 * 2. 표준 출력(`print` · `println` · `System.out` · `System.err` · `printStackTrace`)과 `java.util.logging` 을 쓰는 곳이
 *    없다 — Android 에서 둘은 빌드와 무관하게 logcat 으로 가므로 출력 판정을 우회한다
 * 3. `app` 의 domain · data · application 은 presentation 과, 거기서 나뉜 모듈([UPPER_PACKAGES])을 참조하지 않는다 — 세 계층은
 *    Android 구현 객체를 직접 부르지 않고 생성자로 받은 로깅 포트로만 로그를 남긴다. 그 모듈의 포트와 순수 산식은
 *    [ALLOWED_UPPER_TYPES] 에 이름으로 올린 것만 쓴다
 *
 * 판정 전에 주석을 걷는다([stripKotlinComments]) — KDoc 이 `android.util.Log` 를 이름으로 적어도 위반이 아니다.
 * 스캔 범위가 비어 공허하게 통과하지 않도록 파일 수 하한과, 허용 파일의 import 줄을 실제로 읽는지를 함께 단언한다.
 */
class PlatformLogConfinementSourceGateTest {

    private val sources: Map<String, String> by lazy {
        RepositorySources.repository.run { mainKotlin().associate { pathOf(it) to stripKotlinComments(it.readText()) } }
    }

    @Test
    fun `스캔 범위가 비어 있지 않다`() {
        assertWithMessage("main 스캔 파일 수").that(sources.size).isAtLeast(MIN_SCANNED_FILES)
    }

    @Test
    fun `android util Log 를 참조하는 파일은 출력 지점 하나다`() {
        val referencing = sources.filterValues { PLATFORM_LOG_REFERENCE.containsMatchIn(it) }.keys
        assertWithMessage("android.util.Log 를 import 하거나 완전한 이름으로 부르는 파일")
            .that(referencing)
            .containsExactly(ALLOWED_PATH)
    }

    @Test
    fun `표준 출력이나 java util logging 으로 출력 판정을 우회하는 곳이 없다`() {
        val violations = sources.flatMap { (path, code) ->
            BYPASS_OUTPUT.findAll(code).map { "$path: ${it.value}" }.toList()
        }
        assertWithMessage("print · println · System.out · System.err · printStackTrace · java.util.logging 사용")
            .that(violations).isEmpty()
    }

    @Test
    fun `domain · data · application 은 presentation 과 거기서 나뉜 모듈을 참조하지 않는다`() {
        val violations = sources.filterKeys { path -> LOWER_LAYERS.any { path.contains("/typen/$it/") } }
            .flatMap { (path, code) -> upperReferences(code).map { "$path: $it" } }
        assertWithMessage("하위 계층의 상위 계층 참조 — 로그는 생성자로 받은 로깅 포트로만 남긴다")
            .that(violations).isEmpty()
    }

    @Test
    fun `대조 - 같은 스캔이 허용 파일의 import 줄을 읽고 판정식은 import · 와일드카드 · 완전한 이름만 잡는다`() {
        assertWithMessage("허용 파일이 스캔에 들고 그 import 줄이 판정식에 걸린다")
            .that(sources[ALLOWED_PATH]?.let { PLATFORM_LOG_REFERENCE.containsMatchIn(it) })
            .isTrue()

        assertThat(PLATFORM_LOG_REFERENCE.containsMatchIn("import android.util.Log\n")).isTrue()
        assertThat(PLATFORM_LOG_REFERENCE.containsMatchIn("import android.util.Log as PlatformLog\n")).isTrue()
        assertThat(PLATFORM_LOG_REFERENCE.containsMatchIn("import android.util.*\n")).isTrue()
        assertThat(PLATFORM_LOG_REFERENCE.containsMatchIn("    android.util.Log.d(TAG, message)\n")).isTrue()
        assertThat(PLATFORM_LOG_REFERENCE.containsMatchIn("import android.util.LogPrinter\n")).isFalse()
        assertThat(PLATFORM_LOG_REFERENCE.containsMatchIn(stripKotlinComments("/** [android.util.Log] */ val x = 1"))).isFalse()

        assertThat(BYPASS_OUTPUT.containsMatchIn("println(\"x\")")).isTrue()
        assertThat(BYPASS_OUTPUT.containsMatchIn("print(\"x\")")).isTrue()
        assertThat(BYPASS_OUTPUT.containsMatchIn("kotlin.io.println(\"x\")")).isTrue()
        assertThat(BYPASS_OUTPUT.containsMatchIn("System.err.write(1)")).isTrue()
        assertThat(BYPASS_OUTPUT.containsMatchIn("e.printStackTrace()")).isTrue()
        assertThat(BYPASS_OUTPUT.containsMatchIn("import java.util.logging.Logger\n")).isTrue()
        assertThat(BYPASS_OUTPUT.containsMatchIn("val printlnCount = 1")).isFalse()
        assertThat(BYPASS_OUTPUT.containsMatchIn("writer.println(line)")).isFalse()

        assertThat(upperReferences("import com.starpiece.typen.presentation.input.InputMode\n"))
            .containsExactly("com.starpiece.typen.presentation.input.InputMode")
        assertThat(upperReferences("import com.starpiece.typen.platform.logging.android.AndroidLogger\n")).hasSize(1)
        assertThat(upperReferences("val x = com.starpiece.typen.core.rendering.PageGap.EMU\n")).hasSize(1)
        assertThat(upperReferences("import com.starpiece.typen.core.typography.PaintPool\n")).hasSize(1)
        assertThat(upperReferences("import com.starpiece.typen.core.formula.TypstFormulaTypesetter\n")).hasSize(1)
        assertThat(upperReferences("import com.starpiece.typen.core.ui.theme.TypenTheme\n")).hasSize(1)
        assertThat(upperReferences("import com.starpiece.typen.core.rendering.*\n")).containsExactly("com.starpiece.typen.core.rendering.*")
        assertThat(upperReferences("import com.starpiece.typen.presentation.*\n")).hasSize(1)
        assertThat(upperReferences("import com.starpiece.typen.core.rendering.image.ImageDownscale.MAX_DIMENSION\n")).isEmpty()
        assertThat(upperReferences("import com.starpiece.typen.core.rendering.image.ImageDownscaleExtra\n")).hasSize(1)
        assertThat(upperReferences("import com.starpiece.typen.core.ui.notice.UserNotice.ImportFailed\n")).isEmpty()
        assertThat(upperReferences("import com.starpiece.typen.core.ui.notice.ToastUserNotifier\n")).hasSize(1)
        assertThat(upperReferences("import com.starpiece.typen.platform.logging.api.Logger\n")).isEmpty()
        assertThat(upperReferences("import com.starpiece.typen.core.document.model.Document\n")).isEmpty()
    }

    private companion object {
        const val ALLOWED_PATH =
            "platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt"

        /** 스캔 파일 수 하한 — 범위가 통째로 비는 공허 통과만 막는다. */
        const val MIN_SCANNED_FILES = 400

        val LOWER_LAYERS = listOf("domain", "data", "application")

        /** `android.util.Log` import(별칭 포함) · `android.util` 와일드카드 import · 완전한 이름 참조. */
        val PLATFORM_LOG_REFERENCE = Regex("""(?m)^import\s+android\.util\.(?:Log\b|\*)|\bandroid\.util\.Log\b""")

        /** 표준 출력(`print` · `println` — 최상위 함수 이름 · 완전한 이름, `System.out` · `System.err`, `printStackTrace`)과 `java.util.logging`. */
        val BYPASS_OUTPUT =
            Regex("""(?<![\w.])(?:kotlin\.io\.)?print(?:ln)?\(|\bSystem\.(?:out|err)\b|\.printStackTrace\(|\bjava\.util\.logging\b""")

        /** presentation 과 거기서 나뉜 모듈의 패키지 — 하위 계층이 알면 안 되는 것. */
        val UPPER_PACKAGES = listOf(
            "presentation", "platform.logging.android", "core.rendering", "core.typography", "core.formula", "core.ui",
        )

        /** [UPPER_PACKAGES] 안에 있지만 하위 계층이 써도 되는 타입의 전체 이름 — 포트와 순수 산식. */
        val ALLOWED_UPPER_TYPES = setOf(
            "com.starpiece.typen.core.rendering.image.ImageDownscale",
            "com.starpiece.typen.core.rendering.image.ImageIntake",
            "com.starpiece.typen.core.ui.notice.ExportKind",
            "com.starpiece.typen.core.ui.notice.UserNotice",
            "com.starpiece.typen.core.ui.notice.UserNotifier",
        )

        val UPPER_REFERENCE =
            Regex("""\bcom\.starpiece\.typen\.(?:${UPPER_PACKAGES.joinToString("|") { Regex.escape(it) }})\.[\w.]*[\w*]""")

        /** [code] 가 참조하는 상위 계층의 이름(import 줄과 완전한 이름) 가운데 허용하지 않은 것. */
        fun upperReferences(code: String): List<String> = UPPER_REFERENCE.findAll(code).map { it.value }
            .filterNot { name -> ALLOWED_UPPER_TYPES.any { name == it || name.startsWith("$it.") } }.toList()
    }
}
