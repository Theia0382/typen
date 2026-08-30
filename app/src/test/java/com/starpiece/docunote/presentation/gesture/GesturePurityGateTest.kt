package com.starpiece.docunote.presentation.gesture

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * `presentation/gesture` 패키지 순수성 게이트.
 *
 * 제스처 엔진과 그 추출물(`PumpDecision`/`TwoPhasePump` 등)은 `GestureEvent`/`GestureState`/
 * `GestureAction`/`GestureContext` 어휘 + domain 타입 + `presentation/input.InputMode` +
 * Kotlin stdlib 만으로 표현되어 androidx 비의존을 유지한다. 어댑터(`EditorInputLayer`)가
 * androidx·suspend·effect 잔류를 전담하고, 엔진 측은 플랫폼 무관(순수)이다.
 *
 * 본 테스트는 gesture 소스 디렉터리의 모든 `.kt` 를 파일 스캔하여 `^import androidx` 매치가
 * 0 임을 단언한다. 추출물이 androidx 를 끌어오면 즉시 RED 가 되어 순수성 회귀를 차단한다.
 *
 * pure JUnit(robolectric 불요, 신규 Gradle 의존 0). 경로는 Gradle Test 작업 디렉터리(모듈 루트)
 * 기준 상대 경로 `src/main/java/...` 로 해석한다.
 */
class GesturePurityGateTest {

    private val gestureSourceDir = File(
        "src/main/java/com/starpiece/docunote/presentation/gesture"
    )

    private val androidxImportRegex = Regex("^import androidx", RegexOption.MULTILINE)

    @Test
    fun `gesture source directory exists and contains kotlin files`() {
        assertThat(gestureSourceDir.isDirectory).isTrue()
        val ktFiles = gestureSourceDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertThat(ktFiles).isNotEmpty()
    }

    @Test
    fun `no gesture source kotlin file imports androidx`() {
        val offenders = gestureSourceDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { androidxImportRegex.containsMatchIn(it.readText()) }
            .map { it.path }
            .toList()

        assertThat(offenders).isEmpty()
    }

    /**
     * Positive control: `androidxImportRegex` 가 실제로 androidx import 를 매치하는 능력을
     * 보유함을 회귀 가드한다. 정규식이 dialect/typo/리팩토링으로 무력화되면(어떤 androidx
     * import 도 매치 못 하면) 위 순수성 테스트는 offenders 가 항상 비어 영구 GREEN 으로
     * 조용히 죽는다(false-negative). 본 테스트는 그 무력화를 즉시 RED 로 드러낸다.
     *
     * 과매치도 함께 가드한다: 비-androidx import 문자열은 매치하지 않아야 한다.
     * 프로덕션과 동일한 `androidxImportRegex` 인스턴스를 대상으로 검증해 SSoT 를 유지한다.
     */
    @Test
    fun `androidx import regex matches androidx imports and not others`() {
        val androidxImports = listOf(
            "import androidx.compose.runtime.Composable",
            "import androidx.compose.ui.input.pointer.PointerEvent",
            "import androidx.lifecycle.ViewModel"
        )
        androidxImports.forEach { line ->
            assertThat(androidxImportRegex.containsMatchIn(line)).isTrue()
        }

        val nonAndroidxImports = listOf(
            "import kotlin.math.sqrt",
            "import com.starpiece.docunote.domain.document.Document"
        )
        nonAndroidxImports.forEach { line ->
            assertThat(androidxImportRegex.containsMatchIn(line)).isFalse()
        }
    }
}
