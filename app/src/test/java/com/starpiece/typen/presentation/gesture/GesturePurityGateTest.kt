package com.starpiece.typen.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.sourcegate.kotlinCodeOnly
import org.junit.Test
import java.io.File

/**
 * 제스처 모듈 순수성 게이트 — 제스처 모듈의 세 패키지는 Android · Compose 프레임워크에 의존하지 않고, presentation 안의 동위
 * 의존은 입력 모드 하나뿐이다(gesture Spec INV-G10).
 *
 * 제스처 모듈은 `presentation/gesture`(엔진 · 진입 판정 · 종료 액션 표 · 펌프 종료 술어 · 손가락 판정 규칙),
 * `presentation/input`(입력 모드 · 모드 전환 정책), `domain/common/input`(포인터 종류 어휘) 세 패키지다. 어댑터
 * (`EditorInputLayer`)가 androidx · suspend · 효과를 전담하고 이 세 패키지는 Kotlin stdlib 과 domain 타입만으로 표현된다.
 *
 * 게이트는 세 디렉터리의 모든 `.kt` 를 읽어 다음을 단언한다.
 *
 * 1. `import android.` · `import androidx.` 가 없다
 * 2. 주석 · 문자열을 뺀 코드에 정규화 이름 `android.…` · `androidx.…` 사용이 없다(import 없는 FQN 사용 차단)
 * 3. 앱 안의 의존 — `presentation/gesture` 는 [GESTURE_ALLOWED] 만, `presentation/input` 은 [INPUT_ALLOWED] 만 import 하고,
 *    `domain/common/input` 은 앱의 다른 코드를 import 하지 않는다. 막을 것이 아니라 허용할 것을 적으므로, 렌더링 · 화면 코드가
 *    다른 모듈로 옮겨 가 이름이 바뀌어도 계속 막힌다
 * 4. 스캔 파일 수 하한(디렉터리별 1 이상, 합계 18) — 경로가 빗나가 아무것도 읽지 않고 통과하는 것을 막는다
 *
 * 정규식이 무력화되면 위 단언이 영구 GREEN 이 되므로, 마지막 테스트가 같은 정규식으로 양성 · 음성 견본을 대조한다. 게이트가
 * 읽는 소스(`src/main/java`)는 단위 테스트 태스크의 입력으로 배선돼 있어, 바이트코드를 바꾸지 않는 소스 변경에도 다시 돈다.
 *
 * pure JUnit(robolectric 불요). 경로는 Gradle Test 작업 디렉터리(모듈 루트) 기준 상대 경로 `src/main/java/...` 로 해석한다.
 */
class GesturePurityGateTest {

    private val root = "src/main/java/com/starpiece/typen"

    private val gestureDir = File("$root/presentation/gesture")
    private val inputDir = File("$root/presentation/input")
    private val pointerKindDir = File("$root/domain/common/input")

    private val frameworkImportRegex = Regex("""^import (android|androidx)\.""", RegexOption.MULTILINE)
    private val frameworkQualifiedNameRegex = Regex("""\b(android|androidx)\.[A-Za-z]""")

    private val appImportRegex = Regex("""^import com\.starpiece\.typen\.(\S+)""", RegexOption.MULTILINE)

    /** [source] 의 앱 안 import 가운데 [allowed](앱 패키지 아래 이름의 머리)에 들지 않는 것. */
    private fun disallowedImports(source: String, allowed: List<String>): List<String> =
        appImportRegex.findAll(source).map { it.groupValues[1] }.filterNot { name -> allowed.any(name::startsWith) }.toList()

    private fun ktFiles(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val allFiles: List<File> by lazy { ktFiles(gestureDir) + ktFiles(inputDir) + ktFiles(pointerKindDir) }

    @Test
    fun `gesture module directories exist and contain kotlin files`() {
        for (dir in listOf(gestureDir, inputDir, pointerKindDir)) {
            assertWithMessage("${dir.path} 디렉터리").that(dir.isDirectory).isTrue()
            assertWithMessage("${dir.path} 의 .kt 파일 수").that(ktFiles(dir)).isNotEmpty()
        }
        assertWithMessage("세 디렉터리 .kt 파일 합계").that(allFiles.size).isAtLeast(18)
    }

    @Test
    fun `no gesture module file imports android or androidx`() {
        val offenders = allFiles.filter { frameworkImportRegex.containsMatchIn(it.readText()) }.map { it.path }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun `no gesture module code uses an android or androidx qualified name`() {
        val offenders = allFiles.mapNotNull { file ->
            frameworkQualifiedNameRegex.find(kotlinCodeOnly(file.readText()))?.let { "${file.path}: ${it.value}" }
        }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun `gesture module imports only allowed app packages`() {
        val offenders = listOf(gestureDir to GESTURE_ALLOWED, inputDir to INPUT_ALLOWED, pointerKindDir to emptyList())
            .flatMap { (dir, allowed) ->
                ktFiles(dir).flatMap { file -> disallowedImports(file.readText(), allowed).map { "${file.path}: $it" } }
            }
        assertThat(offenders).isEmpty()
    }

    /**
     * 정규식 대조 — 프로덕션과 같은 정규식 인스턴스가 위반을 잡고(양성) 위반 아닌 것을 잡지 않는다(음성). 무력화되면 위 게이트가
     * 영구 GREEN 이 된다.
     */
    @Test
    fun `gate regexes match violations and not others`() {
        assertThat(frameworkImportRegex.containsMatchIn("import android.os.SystemClock")).isTrue()
        assertThat(frameworkImportRegex.containsMatchIn("import androidx.compose.runtime.Composable")).isTrue()
        assertThat(frameworkImportRegex.containsMatchIn("import com.starpiece.typen.domain.layout.model.PointPx")).isFalse()

        assertThat(frameworkQualifiedNameRegex.containsMatchIn(kotlinCodeOnly("""    android.util.Log.d(TAG, "x")"""))).isTrue()
        assertThat(frameworkQualifiedNameRegex.containsMatchIn(kotlinCodeOnly("    val id = android.R.string.ok"))).isTrue()
        assertThat(frameworkQualifiedNameRegex.containsMatchIn(kotlinCodeOnly("// androidx.compose 는 쓰지 않는다"))).isFalse()
        assertThat(frameworkQualifiedNameRegex.containsMatchIn(kotlinCodeOnly("/** androidx `PointerType` 에 의존하지 않도록 */"))).isFalse()
        assertThat(frameworkQualifiedNameRegex.containsMatchIn(kotlinCodeOnly("""val action = "android.intent""""))).isFalse()

        assertThat(disallowedImports("import com.starpiece.typen.presentation.rendering.PageLocalHit", GESTURE_ALLOWED))
            .containsExactly("presentation.rendering.PageLocalHit")
        assertThat(disallowedImports("import com.starpiece.typen.core.rendering.PageLocalHit", GESTURE_ALLOWED)).hasSize(1)
        assertThat(disallowedImports("import com.starpiece.typen.core.ui.theme.TypenTheme", GESTURE_ALLOWED)).hasSize(1)
        assertThat(disallowedImports("import com.starpiece.typen.presentation.input.InputMode", GESTURE_ALLOWED)).isEmpty()
        assertThat(disallowedImports("import com.starpiece.typen.presentation.input.InputMode", INPUT_ALLOWED)).hasSize(1)
        assertThat(disallowedImports("import com.starpiece.typen.domain.layout.model.PointPx", GESTURE_ALLOWED)).isEmpty()
    }

    private companion object {
        /** 제스처 엔진이 써도 되는 앱 패키지 — 문서 모델과 좌표, 포인터 종류, 선택 핸들의 끝, 입력 모드. */
        val GESTURE_ALLOWED = listOf(
            "core.document.",
            "domain.common.input.",
            "domain.editor.SelectionEdge",
            "domain.layout.model.",
            "presentation.gesture.",
            "presentation.input.",
        )

        /** 입력 모드가 써도 되는 앱 패키지. */
        val INPUT_ALLOWED = listOf("core.document.")
    }
}
