package com.starpiece.typen.presentation.compose.screens.input

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.sourcegate.kotlinCodeOnly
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
 * 처리기(`*InputHandler.kt`)에는 넷을 더 본다.
 *
 * 1. 다른 처리기의 이름 — 처리기끼리 부르지 않는다. 두 책임에 걸친 액션은 [GestureActionRouter] 가 잇는다
 * 2. `EditorViewModel` — 필요한 것만 담은 인터페이스를 받는다
 * 3. 포인터 이벤트 타입과 `GestureSession` — 이벤트 수신 · 소비는 처리기의 일이 아니고, gesture 상태는 자기 몫만 받는다
 * 4. `GestureActionRouter` — 라우터를 받으면 다른 처리기를 돌아서 부를 수 있다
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

    @Test
    fun `입력 패키지는 캔버스 조립과 그리기 층을 참조하지 않는다`() {
        assertWithMessage("$INPUT_SOURCE_DIRECTORY 의 .kt 파일 수").that(inputFiles.size).isAtLeast(MIN_INPUT_FILES)

        val offenders = inputFiles.flatMap { file ->
            CANVAS_SIDE_REFERENCE.findAll(kotlinCodeOnly(file.readText())).map { "${file.name}: ${it.value}" }.toList()
        }
        assertWithMessage("입력 코드가 캔버스 쪽을 참조한다 — 의존은 캔버스 → 입력 한 방향이다").that(offenders).isEmpty()
    }

    @Test
    fun `처리기는 다른 처리기 · EditorViewModel · 포인터 이벤트를 참조하지 않는다`() {
        val handlers = inputFiles.filter { it.name.endsWith(HANDLER_FILE_SUFFIX) }
        assertWithMessage("처리기 파일").that(handlers.map { it.name }).containsAtLeastElementsIn(HANDLER_FILES)

        val offenders = handlers.flatMap { file ->
            handlerOffenses(file.nameWithoutExtension, kotlinCodeOnly(file.readText())).map { "${file.name}: $it" }
        }
        assertWithMessage("처리기가 받으면 안 되는 것을 참조한다").that(offenders).isEmpty()
    }

    @Test
    fun `처리기 검사가 금지된 참조를 잡고 자기 이름 · 허용된 타입은 지나친다`() {
        listOf(
            "class TextInputHandler(private val element: ElementInputHandler)",
            "class TextInputHandler(private val editing: EditorViewModel)",
            "fun tap(change: PointerInputChange)",
            "fun tap(event: PointerEvent)",
            "suspend fun AwaitPointerEventScope.run()",
            "fun tap(session: GestureSession)",
            "class TextInputHandler(private val router: GestureActionRouter)"
        ).forEach { assertWithMessage(it).that(handlerOffenses("TextInputHandler", it)).isNotEmpty() }

        listOf(
            "internal class TextInputHandler(private val editing: TextInteractionSession)",
            "import androidx.compose.ui.input.pointer.PointerType",
            "fun start(pos: PointPx, session: PlacementGestureSession)"
        ).forEach { assertWithMessage(it).that(handlerOffenses("TextInputHandler", it)).isEmpty() }
    }

    private fun handlerOffenses(handlerName: String, code: String): List<String> =
        HANDLER_NAME.findAll(code).map { it.value }.filter { it != handlerName }.toList() +
            HANDLER_FORBIDDEN_REFERENCE.findAll(code).map { it.value }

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
        positives.forEach { assertWithMessage(it).that(CANVAS_SIDE_REFERENCE.containsMatchIn(kotlinCodeOnly(it))).isTrue() }

        val negatives = listOf(
            "// [EditorCanvas] 가 부른다",
            "/** com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock */",
            "log(\"EditorCanvas\")",
            "import com.starpiece.typen.presentation.compose.screens.model.ElementHandleMetrics",
            "val editorCanvasSize = 1"
        )
        negatives.forEach { assertWithMessage(it).that(CANVAS_SIDE_REFERENCE.containsMatchIn(kotlinCodeOnly(it))).isFalse() }
    }

    private companion object {
        const val INPUT_SOURCE_DIRECTORY = "src/main/java/com/starpiece/typen/presentation/compose/screens/input"
        const val MIN_INPUT_FILES = 21
        const val HANDLER_FILE_SUFFIX = "InputHandler.kt"

        /** 없어지면 안 되는 처리기 — 이름이 바뀌어 검사 대상에서 조용히 빠지는 것을 막는다. */
        val HANDLER_FILES = listOf(
            "TextInputHandler.kt", "ElementInputHandler.kt", "LassoInputHandler.kt", "PlacementInputHandler.kt",
            "PenInputHandler.kt", "EraserInputHandler.kt", "ShapeInputHandler.kt"
        )

        val HANDLER_NAME = Regex("""\b\w+InputHandler\b""")
        val HANDLER_FORBIDDEN_REFERENCE =
            Regex("""\b(?:EditorViewModel|PointerEvent|PointerInputChange|AwaitPointerEventScope|GestureSession|GestureActionRouter)\b""")

        val CANVAS_SIDE_REFERENCE =
            Regex("""\bpresentation\.compose\.screens\.layers\b|\bEditorCanvas\b|\bEditorContentLayers\b""")
    }
}
