package com.starpiece.typen.presentation.compose.screens.input

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * 편집 화면 입력 패키지(`presentation/compose/screens/input`)의 의존 방향 게이트 — 캔버스가 입력을 쓰고, 입력은 캔버스 조립과
 * 그리기 층을 모른다.
 *
 * 주석 · 문자열을 뺀 코드에서 다음을 찾는다. import 만 보면 정규화 이름으로 쓴 참조가 새어 나가므로 코드 전체를 본다.
 *
 * 1. 그리기 층 패키지 `presentation.compose.screens.layers`
 * 2. 캔버스 조립 `EditorCanvas` · `EditorContentLayers`
 *
 * 폴더의 파일 수 하한을 먼저 단언해, 경로가 빗나가 아무것도 읽지 않고 통과하는 것을 막는다. 정규식이 무력해지면 위 단언이 언제나
 * 통과하므로, 마지막 테스트가 같은 정규식으로 양성 · 음성 견본을 대조한다.
 *
 * pure JUnit. 경로는 Gradle Test 작업 디렉터리(모듈 루트) 기준이다.
 */
class InputPackageBoundaryGateTest {

    private val inputFiles: List<File> by lazy {
        File(INPUT_SOURCE_DIRECTORY).walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()
    }

    /** 주석과 문자열 · 문자 리터럴의 내용을 지운 코드. */
    private fun codeOnly(source: String): String = stripKotlinComments(source).replace(LITERAL, "\"\"")

    @Test
    fun `입력 패키지는 캔버스 조립과 그리기 층을 참조하지 않는다`() {
        assertWithMessage("$INPUT_SOURCE_DIRECTORY 의 .kt 파일 수").that(inputFiles.size).isAtLeast(MIN_INPUT_FILES)

        val offenders = inputFiles.flatMap { file ->
            CANVAS_SIDE_REFERENCE.findAll(codeOnly(file.readText())).map { "${file.name}: ${it.value}" }.toList()
        }
        assertWithMessage("입력 코드가 캔버스 쪽을 참조한다 — 의존은 캔버스 → 입력 한 방향이다").that(offenders).isEmpty()
    }

    @Test
    fun `의존 방향 정규식이 참조를 잡고 주석 · 문자열 · 비슷한 이름은 지나친다`() {
        val positives = listOf(
            "import com.starpiece.typen.presentation.compose.screens.layers.ShapeLayer",
            "val a = com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock",
            "import com.starpiece.typen.presentation.compose.screens.EditorCanvas",
            "EditorContentLayers(document)",
            // 리터럴 안의 주석 시작 문자 · 따옴표가 그 뒤의 코드를 가리지 않는다.
            "val mime = \"image/*\"\nEditorCanvas(document)\n/** 설명 */",
            "val quote = '\"'; EditorCanvas(\"a\")"
        )
        positives.forEach { assertWithMessage(it).that(CANVAS_SIDE_REFERENCE.containsMatchIn(codeOnly(it))).isTrue() }

        val negatives = listOf(
            "// [EditorCanvas] 가 부른다",
            "/** com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock */",
            "log(\"EditorCanvas\")",
            "import com.starpiece.typen.presentation.compose.screens.model.ElementHandleMetrics",
            "val editorCanvasSize = 1"
        )
        negatives.forEach { assertWithMessage(it).that(CANVAS_SIDE_REFERENCE.containsMatchIn(codeOnly(it))).isFalse() }
    }

    private companion object {
        const val INPUT_SOURCE_DIRECTORY = "src/main/java/com/starpiece/typen/presentation/compose/screens/input"
        const val MIN_INPUT_FILES = 4

        /** 문자 리터럴 · 삼중 따옴표 문자열 · 문자열. 앞에서부터 한 번에 읽어 문자 리터럴 속 따옴표를 문자열의 시작으로 보지 않는다. */
        val LITERAL = Regex("'(?:\\\\.|[^'\\\\\n])'|\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\n])*\"")

        val CANVAS_SIDE_REFERENCE =
            Regex("""\bpresentation\.compose\.screens\.layers\b|\bEditorCanvas\b|\bEditorContentLayers\b""")
    }
}
